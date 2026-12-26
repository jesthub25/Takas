package com.tradeplugin.commands;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.gui.TradeLogGUI;
import com.tradeplugin.util.Msg;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /tradelog [oyuncu] */
public final class TradeLogCommand implements TabExecutor {

    private final TradePlugin plugin;

    public TradeLogCommand(TradePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            Msg.send(sender, "only-players", "&cBu komutu sadece oyuncular kullanabilir.");
            return true;
        }
        Player player = (Player) sender;
        if (!player.hasPermission("tradeplugin.tradelog")) {
            Msg.send(player, "no-permission", "&cBu komutu kullanma izniniz yok.");
            return true;
        }
        if (args.length > 1 || (args.length == 1 && args[0].length() > 32)) {
            Msg.send(player, "usage-log", "&eKullanım: &f/tradelog [oyuncu]");
            return true;
        }
        Msg.send(player, "log-loading", "&eTakas geçmişi yükleniyor...");
        new TradeLogGUI(plugin, player, args.length == 1 ? args[0] : null).load(0);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 1) TradeCommand.addPlayers(list, sender, args[0].toLowerCase(Locale.ROOT), true);
        return list;
    }
}
