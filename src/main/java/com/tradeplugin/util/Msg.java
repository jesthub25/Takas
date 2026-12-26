package com.tradeplugin.util;

import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.Map;

/**
 * config.yml -> messages.* mesaj yardımcısı.
 * Renklendirilmiş metinler bellekte tutulur, /trade reload ile yenilenir.
 * Yer tutucular: {player}, {distance}, {seconds} — (anahtar, değer) çiftleri olarak verilir.
 */
public final class Msg {

    private static final Map<String, String> CACHE = new HashMap<>();
    private static FileConfiguration config;

    private Msg() {
    }

    public static void load(FileConfiguration cfg) {
        config = cfg;
        CACHE.clear();
    }

    public static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }

    /** Prefix'siz, renkli mesaj. */
    public static String raw(String key, String def, String... kv) {
        String s = CACHE.get(key);
        if (s == null) {
            String text = config == null ? def : config.getString("messages." + key, def);
            s = color(text == null ? def : text);
            CACHE.put(key, s);
        }
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
        }
        return s;
    }

    /** Prefix'li, renkli mesaj. */
    public static String get(String key, String def, String... kv) {
        return raw("prefix", "&8[&6Takas&8] ") + raw(key, def, kv);
    }

    public static void send(CommandSender to, String key, String def, String... kv) {
        if (to != null) to.sendMessage(get(key, def, kv));
    }
}
