package com.tradeplugin.managers;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.gui.Menus;
import com.tradeplugin.gui.TradeGUI;
import com.tradeplugin.models.TradeSession;
import com.tradeplugin.util.Msg;
import com.tradeplugin.util.Settings;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Takas istekleri, aktif takaslar ve istek açma/kapama. Yalnızca ana thread'den kullanılır.
 *
 * Item güvenliği: teklif itemleri tek yerden, menüden boşaltılarak (takeOffer) çıkar ve
 * oturum önce kapatılır; bu yüzden aynı item iki kez verilemez.
 */
public final class TradeManager {

    private static final class Request {
        final UUID sender;
        final int taskId;

        Request(UUID sender, int taskId) {
            this.sender = sender;
            this.taskId = taskId;
        }
    }

    private final TradePlugin plugin;
    private final NamespacedKey toggleKey;

    /** Oyuncu -> açık takas menüsü (oturum menünün içindedir) */
    private final Map<UUID, TradeGUI> guis = new HashMap<>();
    /** Alıcı -> bekleyen istek */
    private final Map<UUID, Request> requests = new HashMap<>();
    /** Gönderen -> yeni istek atabileceği zaman (nanoTime) */
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public TradeManager(TradePlugin plugin) {
        this.plugin = plugin;
        this.toggleKey = new NamespacedKey(plugin, "requests_off");
    }

    // ── Kontroller ──────────────────────────────────────────────────────

    /** Oyuncu şu an takas menüsü açabilecek durumda mı? */
    public boolean canTrade(Player p) {
        return p.isOnline() && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR;
    }

    /** @return sorun yoksa null, varsa hazır (prefix'li) mesaj */
    public String checkRange(Player a, Player b) {
        Settings s = plugin.getSettings();
        if (!a.getWorld().equals(b.getWorld())) {
            return s.allowCrossWorld ? null : Msg.get("different-world", "&cOyuncu farklı bir dünyada.");
        }
        double max = s.maxDistance;
        if (max > 0 && a.getLocation().distanceSquared(b.getLocation()) > max * max) {
            return Msg.get("too-far", "&cOyuncu çok uzakta! Maksimum mesafe: &e{distance} &cblok.",
                    "distance", String.valueOf((int) max));
        }
        return null;
    }

    // ── İstekler ────────────────────────────────────────────────────────

    /** @return yeni istek için kalan saniye, 0 = hazır */
    public int getCooldown(Player sender) {
        Long until = cooldowns.get(sender.getUniqueId());
        if (until == null) return 0;
        long left = until - System.nanoTime();
        if (left <= 0) {
            cooldowns.remove(sender.getUniqueId());
            return 0;
        }
        return (int) (left / 1_000_000_000L) + 1;
    }

    public void sendRequest(Player sender, Player target) {
        final UUID senderId = sender.getUniqueId();
        final UUID targetId = target.getUniqueId();
        Settings s = plugin.getSettings();

        clearRequest(targetId);
        int taskId = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Request r = requests.get(targetId);
            if (r == null || !r.sender.equals(senderId)) return;
            requests.remove(targetId);
            Msg.send(Bukkit.getPlayer(senderId), "request-expired-sender", "&cTakas isteği zaman aşımına uğradı.");
            Msg.send(Bukkit.getPlayer(targetId), "request-expired-target", "&cTakas isteğinin süresi doldu.");
        }, s.requestTimeoutSeconds * 20L).getTaskId();
        requests.put(targetId, new Request(senderId, taskId));

        if (s.requestCooldownSeconds > 0) {
            cooldowns.put(senderId, System.nanoTime() + s.requestCooldownSeconds * 1_000_000_000L);
        }
    }

    /** @return bu oyuncuya istek atmış kişi, yoksa null */
    public UUID getRequestSender(Player target) {
        Request r = requests.get(target.getUniqueId());
        return r == null ? null : r.sender;
    }

    public void clearRequest(UUID targetId) {
        Request r = requests.remove(targetId);
        if (r != null) Bukkit.getScheduler().cancelTask(r.taskId);
    }

    /** Çıkan oyuncunun aldığı ve gönderdiği tüm istekleri siler. */
    public void forgetPlayer(UUID id) {
        clearRequest(id);
        for (Map.Entry<UUID, Request> e : new ArrayList<>(requests.entrySet())) {
            if (e.getValue().sender.equals(id)) clearRequest(e.getKey());
        }
        cooldowns.remove(id);
    }

    /** Bekleyen isteği kabul eder (/tradereply accept veya karşılıklı /trade). */
    public void acceptRequest(Player target, Player requester) {
        clearRequest(target.getUniqueId());

        if (isInTrade(target) || isInTrade(requester)) {
            Msg.send(target, "someone-trading", "&cTaraflardan biri zaten başka bir takas yapıyor.");
            return;
        }
        if (!canTrade(target) || !canTrade(requester)) {
            Msg.send(target, "cannot-trade", "&cŞu an takas yapılamıyor.");
            Msg.send(requester, "cannot-trade", "&cŞu an takas yapılamıyor.");
            return;
        }
        if (checkRange(target, requester) != null) {
            Msg.send(target, "moved-away", "&cOyuncu uzaklaştı, takas başlatılamadı.");
            Msg.send(requester, "moved-away", "&cOyuncu uzaklaştı, takas başlatılamadı.");
            return;
        }

        Msg.send(target, "request-accepted-target", "&aTakas isteği kabul edildi!");
        Msg.send(requester, "request-accepted-sender", "&a{player} takas isteğini kabul etti!",
                "player", target.getName());
        startTrade(requester, target);
    }

    // ── Oturumlar ───────────────────────────────────────────────────────

    public boolean isInTrade(Player player) { return guis.containsKey(player.getUniqueId()); }
    public TradeGUI getGUI(UUID uuid) { return guis.get(uuid); }

    private void startTrade(Player p1, Player p2) {
        // Bu oyuncuların beklettiği diğer istekler artık geçersiz
        clearRequest(p1.getUniqueId());
        clearRequest(p2.getUniqueId());

        TradeSession session = new TradeSession(p1, p2);
        TradeGUI g1 = new TradeGUI(plugin, session, p1);
        TradeGUI g2 = new TradeGUI(plugin, session, p2);
        guis.put(p1.getUniqueId(), g1);
        guis.put(p2.getUniqueId(), g2);

        // Başka bir eklenti menünün açılmasını engellerse oyuncular "takasta" takılı kalmasın
        if (!g1.open() || !session.isActive() || !g2.open()) {
            cancelTrade(session, Msg.get("trade-open-failed", "&cTakas menüsü açılamadı."));
        }
    }

    public void sendBoth(TradeSession session, String msg) {
        TradeGUI g1 = guis.get(session.getPlayer1UUID());
        TradeGUI g2 = guis.get(session.getPlayer2UUID());
        if (g1 != null) g1.getViewer().sendMessage(msg);
        if (g2 != null) g2.getViewer().sendMessage(msg);
    }

    /** Sol bölge değişmiş olabilir: oku, gerekiyorsa onayları sıfırla, karşı tarafa göster. */
    public void offerChanged(TradeGUI gui) {
        TradeSession session = gui.getSession();
        if (!session.isActive() || !gui.syncOffer()) return;
        TradeGUI partner = guis.get(session.getPartner(gui.getViewer().getUniqueId()));
        if (partner != null) partner.showPartnerItems();
        if (session.anyAccepted()) {
            resetAcceptance(session, Msg.get("items-changed", "&eİtemler değişti, onaylar sıfırlandı."));
        }
    }

    /** Onay butonu: onayla / onayı geri al / geri sayımı durdur. */
    public void toggleAccept(TradeGUI gui) {
        TradeSession session = gui.getSession();
        Player player = gui.getViewer();
        UUID id = player.getUniqueId();

        if (session.isCountingDown()) {
            resetAcceptance(session, Msg.get("countdown-cancelled", "&eGeri sayım durduruldu, onaylar sıfırlandı."));
            return;
        }
        if (session.isAccepted(id)) {
            session.setAccepted(id, false);
            Msg.send(player, "unaccepted-self", "&eOnayın geri alındı.");
            updateButtons(session);
            return;
        }

        // Aynı tick'te item değiştirip onaylama: karşı tarafın eski teklife verdiği onay düşer
        offerChanged(gui);

        if (session.isEmpty()) {
            Msg.send(player, "offer-empty", "&cTakas için en az bir item konmalı.");
            return;
        }
        session.setAccepted(id, true);
        if (session.bothAccepted()) {
            if (checkSpace(session)) startCountdown(session);
        } else {
            Msg.send(player, "accepted-self", "&aTakas onaylandı, karşı taraf bekleniyor...");
            updateButtons(session);
        }
    }

    private void updateButtons(TradeSession session) {
        TradeGUI g1 = guis.get(session.getPlayer1UUID());
        TradeGUI g2 = guis.get(session.getPlayer2UUID());
        if (g1 != null) g1.updateButtons();
        if (g2 != null) g2.updateButtons();
    }

    private void showCountdown(TradeSession session, int seconds) {
        TradeGUI g1 = guis.get(session.getPlayer1UUID());
        TradeGUI g2 = guis.get(session.getPlayer2UUID());
        if (g1 != null) g1.showCountdown(seconds);
        if (g2 != null) g2.showCountdown(seconds);
    }

    private void startCountdown(final TradeSession session) {
        final int total = plugin.getSettings().countdownSeconds;
        session.setState(TradeSession.State.COUNTING_DOWN);
        updateButtons(session);
        showCountdown(session, total);
        sendBoth(session, Msg.get("countdown-start", "&eTakas &6{seconds} &esaniye içinde tamamlanacak!",
                "seconds", String.valueOf(total)));

        final int[] left = {total};
        session.setCountdownTaskId(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!session.isCountingDown()) return;
            if (--left[0] > 0) showCountdown(session, left[0]);
            else completeTrade(session);
        }, 20L, 20L).getTaskId());
    }

    private void stopCountdown(TradeSession session) {
        int id = session.getCountdownTaskId();
        if (id != -1) {
            Bukkit.getScheduler().cancelTask(id);
            session.setCountdownTaskId(-1);
        }
    }

    private void resetAcceptance(TradeSession session, String message) {
        stopCountdown(session);
        session.setState(TradeSession.State.WAITING);
        session.resetBothAccepted();
        updateButtons(session);
        sendBoth(session, message);
    }

    // ── Bitiş ───────────────────────────────────────────────────────────

    /** Menüleri kapatılmış sayar: oturum pasif, haritalardan silinmiş, geri sayım durmuş. */
    private void end(TradeSession session, TradeSession.State state) {
        stopCountdown(session);
        session.setState(state);
        guis.remove(session.getPlayer1UUID());
        guis.remove(session.getPlayer2UUID());
    }

    private void completeTrade(TradeSession session) {
        TradeGUI g1 = guis.get(session.getPlayer1UUID());
        TradeGUI g2 = guis.get(session.getPlayer2UUID());
        if (g1 == null || g2 == null || !canTrade(g1.getViewer()) || !canTrade(g2.getViewer())) {
            cancelTrade(session, Msg.get("cannot-trade", "&cŞu an takas yapılamıyor."));
            return;
        }
        // Onaylanan teklif ile menüdeki gerçek itemler birebir aynı olmalı
        if (g1.syncOffer() | g2.syncOffer()) {
            g1.showPartnerItems();
            g2.showPartnerItems();
            resetAcceptance(session, Msg.get("items-changed", "&eİtemler değişti, onaylar sıfırlandı."));
            return;
        }
        if (!checkSpace(session)) return;

        end(session, TradeSession.State.COMPLETED);
        final ItemStack[] from1 = g1.takeOffer();
        final ItemStack[] from2 = g2.takeOffer();
        close(g1);
        close(g2);
        give(g1.getViewer(), from2);
        give(g2.getViewer(), from1);

        String done = Msg.get("trade-completed", "&aTakas başarıyla tamamlandı!");
        g1.getViewer().sendMessage(done);
        g2.getViewer().sendMessage(done);

        plugin.getDatabaseManager().saveTrade(session, from1, from2);
    }

    /** Takası iptal eder, itemleri sahiplerine geri verir. */
    public void cancelTrade(TradeSession session, String message) {
        cancelTrade(session, message, null, true);
    }

    /**
     * @param leaving     menüsü zaten kapanmakta olan oyuncu (closeInventory çağrılmaz), yoksa null
     * @param toInventory leaving oyuncusunun itemleri envantere mi (true), yere mi (false: ölüm)
     */
    public void cancelTrade(TradeSession session, String message, Player leaving, boolean toInventory) {
        if (!session.isActive()) return;
        TradeGUI g1 = guis.get(session.getPlayer1UUID());
        TradeGUI g2 = guis.get(session.getPlayer2UUID());
        end(session, TradeSession.State.CANCELLED);
        giveBack(g1, leaving, toInventory);
        giveBack(g2, leaving, toInventory);
        if (g1 != null) g1.getViewer().sendMessage(message);
        if (g2 != null) g2.getViewer().sendMessage(message);
    }

    private void giveBack(TradeGUI gui, Player leaving, boolean toInventory) {
        if (gui == null) return;
        Player p = gui.getViewer();
        ItemStack[] items = gui.takeOffer();
        if (p.equals(leaving)) {
            ItemStack cursor = takeCursor(p);
            if (toInventory) {
                // keepInventory ile ölen oyuncu burada "ölü"dür ama envanteri korunur
                addToInventory(p, items);
                addToInventory(p, cursor);
            } else {
                drop(p, items);
                drop(p, cursor);
            }
            return;
        }
        close(gui);
        give(p, items);
    }

    /** Menüyü kapatır; imleçteki itemi önce envantere koyar (1.16'da kapanınca yere düşüyordu). */
    private void close(TradeGUI gui) {
        if (!gui.isViewing()) return;
        Player p = gui.getViewer();
        ItemStack cursor = takeCursor(p);
        p.closeInventory();
        give(p, cursor);
    }

    private static ItemStack takeCursor(Player p) {
        ItemStack cursor = p.getItemOnCursor();
        if (Menus.isAir(cursor)) return null;
        cursor = cursor.clone();
        p.setItemOnCursor(null);
        return cursor;
    }

    /** Itemleri verir; oyuncu ölüyse envanteri silinebileceği için yere bırakır. */
    private static void give(Player p, ItemStack... items) {
        if (p.isDead()) drop(p, items);
        else addToInventory(p, items);
    }

    /** Envantere ekler; sığmayan ayağının dibine düşer. */
    private static void addToInventory(Player p, ItemStack... items) {
        for (ItemStack item : items) {
            if (item == null) continue;
            for (ItemStack rest : p.getInventory().addItem(item.clone()).values()) drop(p, rest);
        }
    }

    private static void drop(Player p, ItemStack... items) {
        for (ItemStack item : items) {
            if (item != null) p.getWorld().dropItemNaturally(p.getLocation(), item.clone());
        }
    }

    // ── Envanter yeri ───────────────────────────────────────────────────

    /** İki taraf da alacağı itemleri sığdırabiliyor mu? Sığmıyorsa onayları sıfırlar. */
    private boolean checkSpace(TradeSession session) {
        if (!plugin.getSettings().requireInventorySpace) return true;
        TradeGUI g1 = guis.get(session.getPlayer1UUID());
        TradeGUI g2 = guis.get(session.getPlayer2UUID());
        Player full = null;
        if (!fits(g1.getViewer(), session.getOfferedItems(session.getPlayer2UUID()))) full = g1.getViewer();
        else if (!fits(g2.getViewer(), session.getOfferedItems(session.getPlayer1UUID()))) full = g2.getViewer();
        if (full == null) return true;
        resetAcceptance(session, Msg.get("no-space", "&c{player} envanterinde yeterli yer yok, onaylar sıfırlandı.",
                "player", full.getName()));
        return false;
    }

    private static boolean fits(Player p, ItemStack[] incoming) {
        List<ItemStack> add = new ArrayList<>();
        for (ItemStack i : incoming) if (i != null) add.add(i.clone());
        ItemStack cursor = p.getItemOnCursor();
        if (!Menus.isAir(cursor)) add.add(cursor.clone());
        if (add.isEmpty()) return true;

        ItemStack[] storage = p.getInventory().getStorageContents();
        Inventory copy = Bukkit.createInventory(null, 36);
        for (int i = 0; i < storage.length && i < 36; i++) {
            if (!Menus.isAir(storage[i])) copy.setItem(i, storage[i].clone());
        }
        return copy.addItem(add.toArray(new ItemStack[0])).isEmpty();
    }

    /** Eklenti kapanırken: takasları iptal et, itemleri iade et, istekleri sil. */
    public void shutdown() {
        String msg = Msg.get("trade-cancelled-shutdown", "&cSunucu/eklenti kapatıldı, takas iptal edildi.");
        for (TradeGUI gui : new HashSet<>(guis.values())) {
            cancelTrade(gui.getSession(), msg);
        }
        guis.clear();
        for (UUID id : new ArrayList<>(requests.keySet())) clearRequest(id);
        cooldowns.clear();
    }

    // ── İstek açma/kapama (oyuncu verisinde saklanır, yeniden başlatınca kalır) ──

    public boolean isToggledOff(Player player) {
        return player.getPersistentDataContainer().has(toggleKey, PersistentDataType.BYTE);
    }

    /** @return true = istekler artık açık */
    public boolean toggleRequests(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (data.has(toggleKey, PersistentDataType.BYTE)) {
            data.remove(toggleKey);
            return true;
        }
        data.set(toggleKey, PersistentDataType.BYTE, (byte) 1);
        clearRequest(player.getUniqueId());
        return false;
    }
}
