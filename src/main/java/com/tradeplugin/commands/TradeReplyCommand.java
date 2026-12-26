package com.tradeplugin.commands;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.managers.TradeManager;
import com.tradeplugin.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /tradereply accept|deny (sohbetteki butonlar otomatik çağırır) */
public final class TradeReplyCommand implements TabExecutor {

    private final TradePlugin plugin;
    private final TradeManager trades;

    public TradeReplyCommand(TradePlugin plugin) {
        this.plugin = plugin;
        this.trades = plugin.getTradeManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            Msg.send(sender, "only-players", "&cBu komutu sadece oyuncular kullanabilir.");
            return true;
        }
        Player player = (Player) sender;
        boolean accept = args.length == 1 && args[0].equalsIgnoreCase("accept");
        boolean deny = args.length == 1 && args[0].equalsIgnoreCase("deny");
        if (!accept && !deny) {
            Msg.send(player, "usage-reply", "&eKullanım: &f/tradereply accept|deny");
            return true;
        }

        UUID senderId = trades.getRequestSender(player);
        if (senderId == null) {
            Msg.send(player, "no-pending", "&cSana gönderilmiş bekleyen takas isteği yok.");
            return true;
        }
        Player requester = plugin.getServer().getPlayer(senderId);
        if (requester == null) {
            trades.clearRequest(player.getUniqueId());
            Msg.send(player, "requester-offline", "&cTakas isteği gönderen oyuncu artık çevrimdışı.");
            return true;
        }

        if (accept) {
            trades.acceptRequest(player, requester);
        } else {
            trades.clearRequest(player.getUniqueId());
            Msg.send(player, "request-denied-target", "&cTakas isteği reddedildi.");
            Msg.send(requester, "request-denied-sender", "&c{player} takas isteğini reddetti.",
                    "player", player.getName());
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length != 1) return list;
        String in = args[0].toLowerCase(Locale.ROOT);
        if ("accept".startsWith(in)) list.add("accept");
        if ("deny".startsWith(in)) list.add("deny");
        return list;
    }
}
