package com.tradeplugin.commands;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.managers.TradeManager;
import com.tradeplugin.util.Msg;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /trade &lt;oyuncu&gt; | /trade toggle | /trade reload */
public final class TradeCommand implements TabExecutor {

    private static final String LINE = Msg.color("&8&m                                        ");

    private final TradePlugin plugin;
    private final TradeManager trades;

    public TradeCommand(TradePlugin plugin) {
        this.plugin = plugin;
        this.trades = plugin.getTradeManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reload(sender);
            return true;
        }
        if (!(sender instanceof Player)) {
            Msg.send(sender, "only-players", "&cBu komutu sadece oyuncular kullanabilir.");
            return true;
        }
        Player player = (Player) sender;
        if (args.length == 1 && args[0].equalsIgnoreCase("toggle")) {
            toggle(player);
        } else if (!player.hasPermission("tradeplugin.trade")) {
            Msg.send(player, "no-permission", "&cBu komutu kullanma izniniz yok.");
        } else if (args.length != 1) {
            Msg.send(player, "usage-trade", "&eKullanım: &f/trade <oyuncu> &7| &f/trade toggle");
        } else {
            request(player, args[0]);
        }
        return true;
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission("tradeplugin.admin")) {
            Msg.send(sender, "no-permission", "&cBu komutu kullanma izniniz yok.");
        } else if (plugin.loadSettings()) {
            Msg.send(sender, "reloaded", "&aConfig yeniden yüklendi.");
        } else {
            Msg.send(sender, "reload-failed", "&cconfig.yml hatalı, eski ayarlar korundu. Ayrıntı konsolda.");
        }
    }

    private void toggle(Player player) {
        if (!player.hasPermission("tradeplugin.toggle")) {
            Msg.send(player, "no-permission", "&cBu komutu kullanma izniniz yok.");
        } else if (trades.toggleRequests(player)) {
            Msg.send(player, "toggle-enabled", "&aTakas istekleri &l✔ AÇIK&a.");
        } else {
            Msg.send(player, "toggle-disabled", "&cTakas istekleri &l✘ KAPALI&c.");
        }
    }

    private void request(Player player, String name) {
        Player target = plugin.getServer().getPlayerExact(name);
        if (target == null || !player.canSee(target)) {
            Msg.send(player, "player-not-found", "&cOyuncu bulunamadı: &e{player}", "player", name);
            return;
        }
        if (target.equals(player)) {
            Msg.send(player, "self-trade", "&cKendine takas isteği gönderemezsin.");
            return;
        }
        // Karşı taraf zaten bana istek attıysa: bu komut kabul sayılır
        if (target.getUniqueId().equals(trades.getRequestSender(player))) {
            trades.acceptRequest(player, target);
            return;
        }
        if (!trades.canTrade(player)) {
            Msg.send(player, "cannot-trade", "&cŞu an takas yapılamıyor.");
            return;
        }
        String rangeError = trades.checkRange(player, target);
        if (rangeError != null) {
            player.sendMessage(rangeError);
            return;
        }
        if (trades.isToggledOff(target)) {
            Msg.send(player, "player-disabled", "&c{player} takas isteklerini kapatmış.", "player", target.getName());
            return;
        }
        if (trades.isInTrade(player)) {
            Msg.send(player, "already-trading-self", "&cZaten bir takas yapıyorsun.");
            return;
        }
        if (trades.isInTrade(target)) {
            Msg.send(player, "already-trading-other", "&c{player} şu an başka biriyle takas yapıyor.",
                    "player", target.getName());
            return;
        }
        if (trades.getRequestSender(target) != null) {
            Msg.send(player, "already-pending", "&cBu oyuncuya zaten bekleyen bir istek var.");
            return;
        }
        int wait = trades.getCooldown(player);
        if (wait > 0) {
            Msg.send(player, "request-cooldown", "&cYeni istek için &e{seconds} &csaniye bekle.",
                    "seconds", String.valueOf(wait));
            return;
        }

        trades.sendRequest(player, target);
        Msg.send(player, "request-sent", "&a{player} &eadlı oyuncuya takas isteği gönderildi.",
                "player", target.getName());
        sendButtons(target, player.getName());
    }

    private void sendButtons(Player target, String senderName) {
        target.sendMessage(LINE);
        target.sendMessage(Msg.raw("request-header", "  &6{player} &esana takas isteği gönderdi!", "player", senderName));
        target.sendMessage("");
        try {
            target.spigot().sendMessage(new TextComponent("        "),
                    button(Msg.raw("request-accept-button", "&a&l[ ✔ Kabul Et ]"),
                            Msg.raw("request-accept-hover", "&aTakas isteğini kabul et"), "/tradereply accept"),
                    new TextComponent("    "),
                    button(Msg.raw("request-deny-button", "&c&l[ ✘ Reddet ]"),
                            Msg.raw("request-deny-hover", "&cTakas isteğini reddet"), "/tradereply deny"));
        } catch (LinkageError e) {
            // Tıklanabilir mesaj API'si değişmiş bir sunucu: istek yine de yanıtlanabilsin
            target.sendMessage(Msg.color("  &a/tradereply accept  &7|  &c/tradereply deny"));
        }
        target.sendMessage("");
        target.sendMessage(LINE);
    }

    @SuppressWarnings("deprecation") // yeni HoverEvent kurucusu 1.16'nın ilk sürümlerinde yok
    private static BaseComponent button(String text, String hover, String cmd) {
        TextComponent c = new TextComponent(TextComponent.fromLegacyText(text));
        c.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd));
        c.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, TextComponent.fromLegacyText(hover)));
        return c;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length != 1) return list;
        String in = args[0].toLowerCase(Locale.ROOT);
        if ("toggle".startsWith(in) && sender.hasPermission("tradeplugin.toggle")) list.add("toggle");
        if ("reload".startsWith(in) && sender.hasPermission("tradeplugin.admin")) list.add("reload");
        addPlayers(list, sender, in, false);
        return list;
    }

    /** Göndericinin görebildiği çevrimiçi oyuncuları ekler (vanish sızdırmaz). */
    static void addPlayers(List<String> out, CommandSender sender, String prefix, boolean includeSelf) {
        Player self = sender instanceof Player ? (Player) sender : null;
        for (Player p : sender.getServer().getOnlinePlayers()) {
            if (self != null && (p.equals(self) ? !includeSelf : !self.canSee(p))) continue;
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(p.getName());
        }
    }
}
