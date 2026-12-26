package com.tradeplugin.listeners;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.gui.TradeGUI;
import com.tradeplugin.gui.TradeLogGUI;
import com.tradeplugin.managers.TradeManager;
import com.tradeplugin.util.Msg;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Oyuncu ölünce veya çıkınca takası güvenle bitirir. */
public final class PlayerListener implements Listener {

    private final TradeManager trades;

    public PlayerListener(TradePlugin plugin) {
        this.trades = plugin.getTradeManager();
    }

    /**
     * Sunucu ölümde önce düşecek itemleri belirler, sonra menüyü kapatır, en son envanteri siler.
     * Itemler kapanışta envantere konursa silinirdi; bu yüzden takas burada, menü kapanmadan biter.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        TradeGUI gui = trades.getGUI(p.getUniqueId());
        if (gui == null) return;
        // Paper'da ölüm iptal edilebilir
        if (event instanceof Cancellable && ((Cancellable) event).isCancelled()) return;
        trades.cancelTrade(gui.getSession(),
                Msg.get("trade-cancelled-death", "&c{player} öldü, takas iptal edildi.", "player", p.getName()),
                p, event.getKeepInventory());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        TradeGUI gui = trades.getGUI(p.getUniqueId());
        if (gui != null) {
            trades.cancelTrade(gui.getSession(),
                    Msg.get("trade-cancelled-quit", "&c{player} sunucudan ayrıldı, takas iptal edildi.",
                            "player", p.getName()), p, true);
        }
        trades.forgetPlayer(p.getUniqueId());
        TradeLogGUI.closed(p);
    }
}
