package com.tradeplugin;

import com.tradeplugin.commands.TradeCommand;
import com.tradeplugin.commands.TradeLogCommand;
import com.tradeplugin.commands.TradeReplyCommand;
import com.tradeplugin.gui.Menus;
import com.tradeplugin.gui.TradeLogGUI;
import com.tradeplugin.listeners.PlayerListener;
import com.tradeplugin.listeners.TradeGUIListener;
import com.tradeplugin.managers.DatabaseManager;
import com.tradeplugin.managers.TradeManager;
import com.tradeplugin.util.Msg;
import com.tradeplugin.util.Settings;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/** TradePlugin — Paper / Purpur / Spigot 1.16.5 – 1.21.x */
public final class TradePlugin extends JavaPlugin {

    private Settings settings;
    private DatabaseManager databaseManager;
    private TradeManager tradeManager;

    @Override
    public void onEnable() {
        if (!loadSettings()) {
            // Bozuk config: dosyaya dokunmadan varsayılanlarla devam et
            Msg.load(getConfig());
            settings = new Settings(getConfig());
        }
        Menus.init(new NamespacedKey(this, "menu_button"));

        databaseManager = new DatabaseManager(this);
        if (!databaseManager.open()) {
            getLogger().severe("Takas geçmişi veritabanı açılamadığı için eklenti kapatılıyor.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        databaseManager.purgeOlderThan(settings.logKeepDays);

        tradeManager = new TradeManager(this);
        register("trade", new TradeCommand(this));
        register("tradereply", new TradeReplyCommand(this));
        register("tradelog", new TradeLogCommand(this));
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);
        getServer().getPluginManager().registerEvents(new TradeGUIListener(this), this);
    }

    @Override
    public void onDisable() {
        if (tradeManager != null) tradeManager.shutdown();
        TradeLogGUI.closeAll();
        if (databaseManager != null) databaseManager.close();
    }

    private void register(String name, TabExecutor executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) throw new IllegalStateException("plugin.yml içinde komut yok: " + name);
        cmd.setExecutor(executor);
        cmd.setTabCompleter(executor);
    }

    /**
     * config.yml'yi okur, eksik ayarları varsayılanlarıyla dosyaya ekler.
     *
     * @return dosya bozuksa false (eski ayarlar ve dosya olduğu gibi kalır)
     */
    public boolean loadSettings() {
        saveDefaultConfig();
        YamlConfiguration onDisk = new YamlConfiguration();
        try {
            onDisk.load(new File(getDataFolder(), "config.yml"));
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("config.yml okunamadı, yazım hatası var: " + e.getMessage());
            return false;
        }
        reloadConfig();

        Configuration defaults = getConfig().getDefaults();
        if (defaults != null) {
            boolean missing = false;
            for (String key : defaults.getKeys(true)) {
                if (!defaults.isConfigurationSection(key) && !onDisk.isSet(key)) missing = true;
            }
            if (missing) {
                getConfig().options().copyDefaults(true);
                saveConfig();
                getLogger().info("config.yml'ye yeni ayarlar eklendi.");
            }
        }
        Msg.load(getConfig());
        settings = new Settings(getConfig());
        return true;
    }

    /** İşi ana thread'e bir sonraki tick için bırakır; eklenti kapanıyorsa yok sayar. */
    public void sync(Runnable job) {
        if (!isEnabled()) return;
        try {
            getServer().getScheduler().runTask(this, job);
        } catch (IllegalPluginAccessException ignored) {
            // Tam bu sırada kapandı
        }
    }

    public Settings getSettings() { return settings; }
    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public TradeManager getTradeManager() { return tradeManager; }
}
