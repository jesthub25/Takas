package com.tradeplugin.gui;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.managers.DatabaseManager;
import com.tradeplugin.models.TradeRecord;
import com.tradeplugin.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;

/**
 * Sayfalı takas geçmişi + detay menüsü. Dolgu camı YOK.
 * Sorgular DB thread'inde, menü işlemleri ana thread'de yapılır.
 */
public final class TradeLogGUI implements InventoryHolder {

    private static final int PAGE_SIZE = 45;
    private static final int PREV_SLOT = 45;
    private static final int INFO_SLOT = 49;
    private static final int NEXT_SLOT = 53;
    private static final int BACK_SLOT = 49;

    /** Geçmiş/detay menüsü açık oyuncular (eklenti kapanırken menüleri kapatmak için). */
    private static final Set<Player> VIEWERS = new HashSet<>();

    private final TradePlugin plugin;
    private final Player viewer;
    private final String filter;

    private DatabaseManager.Page page;
    private Inventory inventory;
    /** Sorgu sürerken yeni tıklamalar yok sayılır. */
    private boolean loading;

    public TradeLogGUI(TradePlugin plugin, Player viewer, String filter) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.filter = filter;
    }

    // ── Liste ───────────────────────────────────────────────────────────

    /** Sayfayı yükleyip açar. Ana thread. */
    public void load(final int index) {
        if (loading) return;
        loading = true;
        final Inventory current = inventory;
        boolean queued = plugin.getDatabaseManager().async(() -> {
            DatabaseManager.Page p = null;
            try {
                p = plugin.getDatabaseManager().loadPage(filter, index, PAGE_SIZE);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Takas geçmişi okunamadı:", e);
            }
            final DatabaseManager.Page result = p;
            plugin.sync(() -> {
                loading = false;
                // Beklerken oyuncu çıktıysa veya menüyü kapattıysa tekrar açma
                if (!viewer.isOnline() || (current != null && !current.getViewers().contains(viewer))) return;
                if (result == null) {
                    Msg.send(viewer, "log-error", "&cTakas geçmişi okunamadı, konsola bakın.");
                    return;
                }
                page = result;
                build();
                show();
            });
        });
        if (!queued) loading = false;
    }

    private void show() {
        viewer.openInventory(inventory);
        VIEWERS.add(viewer);
    }

    private void build() {
        inventory = Bukkit.createInventory(this, Menus.SIZE,
                ChatColor.DARK_GRAY + "» " + ChatColor.GOLD
                        + (filter != null ? filter + " Takasları" : "Takas Geçmişi")
                        + ChatColor.GRAY + " (" + (page.index + 1) + "/" + page.pageCount + ")"
                        + ChatColor.DARK_GRAY + " «");

        SimpleDateFormat date = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss");
        List<TradeRecord> list = page.records;
        for (int i = 0; i < list.size() && i < PAGE_SIZE; i++) {
            TradeRecord r = list.get(i);
            inventory.setItem(i, Menus.button(Material.BOOK,
                    ChatColor.GOLD + r.getPlayer1Name() + ChatColor.GRAY + " ⟷ " + ChatColor.AQUA + r.getPlayer2Name(),
                    ChatColor.YELLOW + "Tarih: " + ChatColor.WHITE + date.format(new Date(r.getTimestamp())),
                    ChatColor.YELLOW + "ID: " + ChatColor.GRAY + "#" + r.getId(),
                    ChatColor.GREEN + "▶ Detay için tıkla"));
        }

        if (page.index > 0) {
            inventory.setItem(PREV_SLOT, Menus.button(Material.ARROW,
                    ChatColor.YELLOW + "◀ Önceki Sayfa",
                    ChatColor.GRAY + "Sayfa " + page.index + " / " + page.pageCount));
        }
        inventory.setItem(INFO_SLOT, Menus.button(Material.PAPER,
                ChatColor.GOLD + "Takas Geçmişi",
                ChatColor.GRAY + "Sayfa: " + ChatColor.WHITE + (page.index + 1) + ChatColor.GRAY + " / " + page.pageCount,
                ChatColor.GRAY + "Toplam: " + ChatColor.WHITE + page.total + " takas",
                filter != null ? ChatColor.YELLOW + "Filtre: " + filter : ChatColor.GRAY + "Tüm oyuncular"));
        if (page.index < page.pageCount - 1) {
            inventory.setItem(NEXT_SLOT, Menus.button(Material.ARROW,
                    ChatColor.YELLOW + "Sonraki Sayfa ▶",
                    ChatColor.GRAY + "Sayfa " + (page.index + 2) + " / " + page.pageCount));
        }
    }

    public void click(int slot) {
        if (loading || page == null) return;
        if (slot == PREV_SLOT && page.index > 0) load(page.index - 1);
        else if (slot == NEXT_SLOT && page.index < page.pageCount - 1) load(page.index + 1);
        else if (slot >= 0 && slot < page.records.size() && slot < PAGE_SIZE) openDetail(page.records.get(slot).getId());
    }

    // ── Detay ───────────────────────────────────────────────────────────

    private void openDetail(final int tradeId) {
        loading = true;
        final Inventory current = inventory;
        boolean queued = plugin.getDatabaseManager().async(() -> {
            TradeRecord r = null;
            try {
                r = plugin.getDatabaseManager().loadDetail(tradeId);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Takas detayı okunamadı:", e);
            }
            final TradeRecord record = r;
            plugin.sync(() -> {
                loading = false;
                if (!viewer.isOnline() || !current.getViewers().contains(viewer)) return;
                if (record == null) {
                    Msg.send(viewer, "log-not-found", "&cBu takas kaydı bulunamadı.");
                    return;
                }
                viewer.openInventory(new DetailView(this, record).getInventory());
                VIEWERS.add(viewer);
            });
        });
        if (!queued) loading = false;
    }

    /** Tek takasın itemlerini gösteren menü. */
    public static final class DetailView implements InventoryHolder {
        private final TradeLogGUI parent;
        private final Inventory inventory;

        DetailView(TradeLogGUI parent, TradeRecord r) {
            this.parent = parent;
            this.inventory = Bukkit.createInventory(this, Menus.SIZE,
                    ChatColor.DARK_GRAY + "» " + ChatColor.GOLD + "Takas #" + r.getId()
                            + ChatColor.DARK_GRAY + " Detayı «");

            inventory.setItem(1, Menus.button(Material.PLAYER_HEAD,
                    ChatColor.GREEN + r.getPlayer1Name() + ChatColor.GRAY + " verdi:",
                    ChatColor.GRAY + "Soldaki itemler bu oyuncudan çıktı"));
            inventory.setItem(4, Menus.button(Material.PAPER,
                    ChatColor.GOLD + "Takas #" + r.getId(),
                    ChatColor.YELLOW + "Tarih: " + ChatColor.WHITE
                            + new SimpleDateFormat("dd.MM.yyyy HH:mm:ss").format(new Date(r.getTimestamp())),
                    ChatColor.GREEN + r.getPlayer1Name() + ChatColor.GRAY + " ⟷ " + ChatColor.AQUA + r.getPlayer2Name()));
            inventory.setItem(7, Menus.button(Material.PLAYER_HEAD,
                    ChatColor.AQUA + r.getPlayer2Name() + ChatColor.GRAY + " verdi:",
                    ChatColor.GRAY + "Sağdaki itemler bu oyuncudan çıktı"));
            fill(TradeGUI.LEFT_ITEM_SLOTS, r.getPlayer1Items());
            fill(TradeGUI.RIGHT_ITEM_SLOTS, r.getPlayer2Items());
            inventory.setItem(BACK_SLOT, Menus.button(Material.ARROW,
                    ChatColor.YELLOW + "◀ Geri Dön",
                    ChatColor.GRAY + "Takas listesine geri dön"));
        }

        private void fill(int[] slots, List<ItemStack> items) {
            for (int i = 0; i < slots.length && i < items.size(); i++) inventory.setItem(slots[i], items.get(i));
        }

        public void click(int slot) {
            if (slot != BACK_SLOT) return;
            // Tıklama olayı bitmeden menü değiştirilmez
            parent.plugin.sync(() -> {
                if (inventory.getViewers().contains(parent.viewer)) parent.show();
            });
        }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    // ── Kapanış ─────────────────────────────────────────────────────────

    public static void closed(Player p) { VIEWERS.remove(p); }

    public static void closeAll() {
        for (Player p : new HashSet<>(VIEWERS)) p.closeInventory();
        VIEWERS.clear();
    }

    @Override
    public Inventory getInventory() { return inventory; }
}
