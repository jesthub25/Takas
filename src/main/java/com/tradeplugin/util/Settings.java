package com.tradeplugin.util;

import org.bukkit.configuration.file.FileConfiguration;

/** config.yml sayısal/mantıksal ayarları: bir kez okunur, sınırları kontrol edilir. */
public final class Settings {

    public final double maxDistance;
    public final boolean allowCrossWorld;
    public final int countdownSeconds;
    public final int requestTimeoutSeconds;
    public final int requestCooldownSeconds;
    public final boolean requireInventorySpace;
    public final int logKeepDays;

    public Settings(FileConfiguration c) {
        maxDistance = Math.max(0D, c.getDouble("trade.max-distance", 15D));
        allowCrossWorld = c.getBoolean("trade.allow-cross-world", false);
        countdownSeconds = clamp(c.getInt("trade.countdown-seconds", 5), 1, 60);
        requestTimeoutSeconds = clamp(c.getInt("trade.request-timeout-seconds", 30), 5, 600);
        requestCooldownSeconds = clamp(c.getInt("trade.request-cooldown-seconds", 3), 0, 600);
        requireInventorySpace = c.getBoolean("trade.require-inventory-space", true);
        logKeepDays = Math.max(0, c.getInt("log.keep-days", 0));
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
