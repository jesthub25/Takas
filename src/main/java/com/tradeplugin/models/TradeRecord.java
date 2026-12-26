package com.tradeplugin.models;

import org.bukkit.inventory.ItemStack;

import java.util.Collections;
import java.util.List;

/** Veritabanındaki bir takas kaydı (değiştirilemez). Listelerde itemler boştur, detayda doludur. */
public final class TradeRecord {

    private final int id;
    private final String player1Name;
    private final String player2Name;
    private final long timestamp;
    private final List<ItemStack> player1Items;
    private final List<ItemStack> player2Items;

    public TradeRecord(int id, String player1Name, String player2Name, long timestamp,
                       List<ItemStack> player1Items, List<ItemStack> player2Items) {
        this.id = id;
        this.player1Name = player1Name;
        this.player2Name = player2Name;
        this.timestamp = timestamp;
        this.player1Items = player1Items != null ? player1Items : Collections.<ItemStack>emptyList();
        this.player2Items = player2Items != null ? player2Items : Collections.<ItemStack>emptyList();
    }

    public int getId() { return id; }
    public String getPlayer1Name() { return player1Name; }
    public String getPlayer2Name() { return player2Name; }
    public long getTimestamp() { return timestamp; }
    public List<ItemStack> getPlayer1Items() { return player1Items; }
    public List<ItemStack> getPlayer2Items() { return player2Items; }
}
