package com.tradeplugin.managers;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.models.TradeRecord;
import com.tradeplugin.models.TradeSession;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * SQLite takas geçmişi.
 *
 * Açılış dışında bağlantıya yalnızca tek bir DB thread'i dokunur: ana thread hiç beklemez,
 * kilit gerekmez. Sürücü sunucunun kendi jar'ından gelir (relocate edilirse native kısmı bozulur).
 */
public final class DatabaseManager {

    /** Bir sayfa takas kaydı. */
    public static final class Page {
        public final List<TradeRecord> records;
        public final int index;
        public final int pageCount;
        public final int total;

        Page(List<TradeRecord> records, int index, int pageCount, int total) {
            this.records = records;
            this.index = index;
            this.pageCount = pageCount;
            this.total = total;
        }
    }

    private static final String FILTER = " WHERE LOWER(player1_name)=LOWER(?) OR LOWER(player2_name)=LOWER(?)";

    private final TradePlugin plugin;
    private final String url;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TradePlugin-DB");
        t.setDaemon(true);
        return t;
    });
    private Connection connection;

    public DatabaseManager(TradePlugin plugin) {
        this.plugin = plugin;
        this.url = "jdbc:sqlite:" + new File(plugin.getDataFolder(), "trades.db").getAbsolutePath();
    }

    // ── Açılış / kapanış ────────────────────────────────────────────────

    /** @return başarılıysa true */
    public boolean open() {
        try {
            Class.forName("org.sqlite.JDBC");
            connect();
            return true;
        } catch (ClassNotFoundException e) {
            plugin.getLogger().severe("SQLite sürücüsü sunucuda bulunamadı (org.sqlite.JDBC).");
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Veritabanı açılamadı:", e);
        }
        return false;
    }

    private void connect() throws SQLException {
        connection = DriverManager.getConnection(url);
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA busy_timeout=5000");
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("PRAGMA synchronous=NORMAL");
            st.execute("CREATE TABLE IF NOT EXISTS trades ("
                    + "id            INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + "player1_uuid  TEXT    NOT NULL,"
                    + "player1_name  TEXT    NOT NULL,"
                    + "player2_uuid  TEXT    NOT NULL,"
                    + "player2_name  TEXT    NOT NULL,"
                    + "player1_items BLOB,"
                    + "player2_items BLOB,"
                    + "timestamp     INTEGER NOT NULL)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_p1_name   ON trades(LOWER(player1_name))");
            st.execute("CREATE INDEX IF NOT EXISTS idx_p2_name   ON trades(LOWER(player2_name))");
            st.execute("CREATE INDEX IF NOT EXISTS idx_timestamp ON trades(timestamp)");
        }
    }

    private Connection connection() throws SQLException {
        if (connection == null || connection.isClosed()) connect();
        return connection;
    }

    /** İşi DB thread'ine verir. @return eklenti kapanıyorsa false */
    public boolean async(Runnable job) {
        try {
            executor.execute(() -> {
                try {
                    job.run();
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.SEVERE, "Veritabanı işlemi başarısız:", t);
                }
            });
            return true;
        } catch (RejectedExecutionException e) {
            return false;
        }
    }

    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Veritabanı 10 saniyede kapanmadı, zorla kapatılıyor.");
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        try {
            if (connection != null) connection.close();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, "Veritabanı kapatılamadı:", e);
        }
    }

    // ── Yazma ───────────────────────────────────────────────────────────

    /** Tamamlanan takası kaydeder. Diziler artık değiştirilmeyen kopyalar olmalıdır. */
    public void saveTrade(TradeSession s, ItemStack[] items1, ItemStack[] items2) {
        final long now = System.currentTimeMillis();
        boolean queued = async(() -> {
            byte[] blob1 = serialize(items1);
            byte[] blob2 = serialize(items2);
            try (PreparedStatement ps = connection().prepareStatement("INSERT INTO trades "
                    + "(player1_uuid,player1_name,player2_uuid,player2_name,player1_items,player2_items,timestamp) "
                    + "VALUES (?,?,?,?,?,?,?)")) {
                ps.setString(1, s.getPlayer1UUID().toString());
                ps.setString(2, s.getPlayer1Name());
                ps.setString(3, s.getPlayer2UUID().toString());
                ps.setString(4, s.getPlayer2Name());
                ps.setBytes(5, blob1);
                ps.setBytes(6, blob2);
                ps.setLong(7, now);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Takas kaydedilemedi: "
                        + s.getPlayer1Name() + " <-> " + s.getPlayer2Name(), e);
            }
        });
        if (!queued) plugin.getLogger().warning("Eklenti kapanıyor, takas geçmişe yazılamadı.");
    }

    /** Belirtilen günden eski kayıtları siler (0 = hiç silme). */
    public void purgeOlderThan(int days) {
        if (days <= 0) return;
        async(() -> {
            try (PreparedStatement ps = connection().prepareStatement("DELETE FROM trades WHERE timestamp < ?")) {
                ps.setLong(1, System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days));
                int n = ps.executeUpdate();
                if (n > 0) plugin.getLogger().info(days + " günden eski " + n + " takas kaydı silindi.");
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING, "Eski kayıtlar silinemedi:", e);
            }
        });
    }

    // ── Okuma (yalnızca async() içinden çağrılır) ───────────────────────

    public Page loadPage(String playerName, int wantedPage, int pageSize) throws SQLException {
        String where = playerName == null ? "" : FILTER;
        int total = 0;
        try (PreparedStatement ps = connection().prepareStatement("SELECT COUNT(*) FROM trades" + where)) {
            if (playerName != null) {
                ps.setString(1, playerName);
                ps.setString(2, playerName);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) total = rs.getInt(1);
            }
        }
        int pages = Math.max(1, (total + pageSize - 1) / pageSize);
        int page = Math.max(0, Math.min(wantedPage, pages - 1));

        List<TradeRecord> list = new ArrayList<>();
        try (PreparedStatement ps = connection().prepareStatement(
                "SELECT id,player1_name,player2_name,timestamp FROM trades" + where
                        + " ORDER BY timestamp DESC, id DESC LIMIT ? OFFSET ?")) {
            int i = 1;
            if (playerName != null) {
                ps.setString(i++, playerName);
                ps.setString(i++, playerName);
            }
            ps.setInt(i++, pageSize);
            ps.setInt(i, page * pageSize);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(record(rs, null, null));
            }
        }
        return new Page(list, page, pages, total);
    }

    /** @return itemleriyle birlikte kayıt, yoksa null */
    public TradeRecord loadDetail(int id) throws SQLException {
        try (PreparedStatement ps = connection().prepareStatement(
                "SELECT id,player1_name,player2_name,timestamp,player1_items,player2_items FROM trades WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return record(rs, deserialize(rs.getBytes(5)), deserialize(rs.getBytes(6)));
            }
        }
    }

    private static TradeRecord record(ResultSet rs, List<ItemStack> i1, List<ItemStack> i2) throws SQLException {
        return new TradeRecord(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getLong(4), i1, i2);
    }

    // ── Item <-> byte[] (biçim önceki sürümlerle aynı) ──────────────────

    private byte[] serialize(ItemStack[] items) {
        int count = 0;
        for (ItemStack it : items) if (it != null) count++;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (BukkitObjectOutputStream out = new BukkitObjectOutputStream(bytes)) {
            out.writeInt(count);
            for (int i = 0; i < items.length; i++) {
                if (items[i] == null) continue;
                out.writeInt(i);
                out.writeObject(items[i]);
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Takas itemleri geçmişe yazılamadı:", e);
            return new byte[0];
        }
        return bytes.toByteArray();
    }

    private List<ItemStack> deserialize(byte[] data) {
        List<ItemStack> items = new ArrayList<>();
        if (data == null || data.length == 0) return items;
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(data))) {
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                in.readInt(); // slot
                Object o = in.readObject();
                if (o instanceof ItemStack) items.add((ItemStack) o);
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Takas itemleri okunamadı:", e);
        }
        return items;
    }
}
