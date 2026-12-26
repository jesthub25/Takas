package com.tradeplugin.listeners;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.gui.Menus;
import com.tradeplugin.gui.TradeGUI;
import com.tradeplugin.gui.TradeLogGUI;
import com.tradeplugin.managers.TradeManager;
import com.tradeplugin.models.TradeSession;
import com.tradeplugin.util.Msg;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** Takas ve takas geçmişi menülerinin tıklama / sürükleme / kapanma olayları. */
public final class TradeGUIListener implements Listener {

    private final TradePlugin plugin;
    private final TradeManager trades;

    public TradeGUIListener(TradePlugin plugin) {
        this.plugin = plugin;
        this.trades = plugin.getTradeManager();
    }

    // ── Tıklama ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        InventoryHolder holder = Menus.holderOf(event.getInventory());
        if (holder == null) return;

        int slot = event.getRawSlot();
        if (holder instanceof TradeLogGUI) {
            event.setCancelled(true);
            ((TradeLogGUI) holder).click(slot);
        } else if (holder instanceof TradeLogGUI.DetailView) {
            event.setCancelled(true);
            ((TradeLogGUI.DetailView) holder).click(slot);
        } else {
            onTradeClick(event, (TradeGUI) holder, slot);
        }
    }

    private void onTradeClick(InventoryClickEvent event, TradeGUI gui, int slot) {
        TradeSession session = gui.getSession();
        InventoryAction action = event.getAction();

        // Çift tıklamayla toplama karşı tarafın itemlerini imlece çekebilir -> yasak
        if (!session.isActive() || !gui.getViewer().equals(event.getWhoClicked())
                || action == InventoryAction.COLLECT_TO_CURSOR || action == InventoryAction.UNKNOWN) {
            event.setCancelled(true);
            return;
        }

        if (slot >= Menus.SIZE) {
            // Oyuncunun kendi envanteri: normal tıklama serbest, shift+tık bizim kontrolümüzde
            if (event.isShiftClick()) shiftIntoOffer(event, gui);
            return;
        }
        if (slot < 0) return; // menü dışı (elindekini yere atma)

        if (slot == TradeGUI.CANCEL_SLOT) {
            event.setCancelled(true);
            plugin.sync(() -> trades.cancelTrade(session, Msg.get("trade-cancelled", "&cTakas iptal edildi.")));
            return;
        }
        if (slot == TradeGUI.ACCEPT_SLOT) {
            event.setCancelled(true);
            trades.toggleAccept(gui);
            return;
        }
        if (session.isCountingDown() || !TradeGUI.isOfferSlot(slot)) {
            event.setCancelled(true);
            return;
        }
        // Kendi bölgesi: item, olay bittikten sonra yer değiştirir; sonucu bir sonraki tick'te oku
        plugin.sync(() -> trades.offerChanged(gui));
    }

    private void shiftIntoOffer(InventoryClickEvent event, TradeGUI gui) {
        // Başka bir eklenti (bağlı item, kilitli slot...) bu tıklamayı yasakladıysa dokunma
        if (event.isCancelled()) return;
        event.setCancelled(true);
        if (gui.getSession().isCountingDown()) return;

        ItemStack clicked = event.getCurrentItem();
        if (Menus.isAir(clicked)) return;
        int left = gui.addToOffer(clicked);
        if (left == clicked.getAmount()) {
            Msg.send(gui.getViewer(), "offer-full", "&cTakas bölgen dolu!");
            return;
        }
        if (left <= 0) {
            event.setCurrentItem(null);
        } else {
            ItemStack rest = clicked.clone();
            rest.setAmount(left);
            event.setCurrentItem(rest);
        }
        trades.offerChanged(gui);
    }

    // ── Sürükleme ───────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        InventoryHolder holder = Menus.holderOf(event.getInventory());
        if (holder == null) return;

        TradeGUI gui = holder instanceof TradeGUI ? (TradeGUI) holder : null;
        boolean touchesMenu = false;
        for (int slot : event.getRawSlots()) {
            if (slot >= Menus.SIZE) continue;
            touchesMenu = true;
            if (gui == null || !gui.getSession().isActive() || gui.getSession().isCountingDown()
                    || !TradeGUI.isOfferSlot(slot)) {
                event.setCancelled(true);
                return;
            }
        }
        if (touchesMenu) plugin.sync(() -> trades.offerChanged(gui));
    }

    // ── Kapanma ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        InventoryHolder holder = Menus.holderOf(event.getInventory());
        if (holder == null) return;
        Player player = (Player) event.getPlayer();
        if (holder instanceof TradeGUI) {
            TradeGUI gui = (TradeGUI) holder;
            if (!gui.getViewer().equals(player)) return;
            trades.cancelTrade(gui.getSession(),
                    Msg.get("trade-cancelled-close", "&cTakas iptal edildi: &e{player} &cmenüyü kapattı.",
                            "player", player.getName()), player, !player.isDead());
        } else {
            TradeLogGUI.closed(player);
        }
    }
}
