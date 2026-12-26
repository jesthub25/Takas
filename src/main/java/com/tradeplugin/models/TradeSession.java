package com.tradeplugin.models;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Aktif bir takas oturumu. Yalnızca ana thread'den kullanılır.
 * Tutulan itemler menüdeki itemlerin KOPYASIDIR (karşı tarafa gösterilen ve onaylanan hâl).
 */
public final class TradeSession {

    public enum State { WAITING, COUNTING_DOWN, COMPLETED, CANCELLED }

    /** Her oyuncunun item koyabileceği slot sayısı (3x3). */
    public static final int OFFER_SLOT_COUNT = 9;

    private final UUID player1UUID;
    private final UUID player2UUID;
    private final String player1Name;
    private final String player2Name;

    private ItemStack[] offer1 = new ItemStack[OFFER_SLOT_COUNT];
    private ItemStack[] offer2 = new ItemStack[OFFER_SLOT_COUNT];
    private boolean accepted1;
    private boolean accepted2;

    private State state = State.WAITING;
    private int countdownTaskId = -1;

    public TradeSession(Player player1, Player player2) {
        this.player1UUID = player1.getUniqueId();
        this.player2UUID = player2.getUniqueId();
        this.player1Name = player1.getName();
        this.player2Name = player2.getName();
    }

    public UUID getPlayer1UUID() { return player1UUID; }
    public UUID getPlayer2UUID() { return player2UUID; }
    public String getPlayer1Name() { return player1Name; }
    public String getPlayer2Name() { return player2Name; }
    public State getState() { return state; }
    public void setState(State s) { this.state = s; }
    public int getCountdownTaskId() { return countdownTaskId; }
    public void setCountdownTaskId(int id) { this.countdownTaskId = id; }

    public boolean isActive() { return state == State.WAITING || state == State.COUNTING_DOWN; }
    public boolean isCountingDown() { return state == State.COUNTING_DOWN; }

    public UUID getPartner(UUID uuid) {
        return uuid.equals(player1UUID) ? player2UUID : player1UUID;
    }

    public String getPartnerName(UUID uuid) {
        return uuid.equals(player1UUID) ? player2Name : player1Name;
    }

    public ItemStack[] getOfferedItems(UUID uuid) {
        return uuid.equals(player1UUID) ? offer1 : offer2;
    }

    public void setOfferedItems(UUID uuid, ItemStack[] items) {
        if (uuid.equals(player1UUID)) offer1 = items;
        else offer2 = items;
    }

    /** İki taraf da hiçbir şey koymadı mı? */
    public boolean isEmpty() {
        for (int i = 0; i < OFFER_SLOT_COUNT; i++) {
            if (offer1[i] != null || offer2[i] != null) return false;
        }
        return true;
    }

    public boolean isAccepted(UUID uuid) {
        return uuid.equals(player1UUID) ? accepted1 : accepted2;
    }

    public void setAccepted(UUID uuid, boolean value) {
        if (uuid.equals(player1UUID)) accepted1 = value;
        else accepted2 = value;
    }

    public boolean bothAccepted() { return accepted1 && accepted2; }
    public boolean anyAccepted() { return accepted1 || accepted2; }

    public void resetBothAccepted() {
        accepted1 = false;
        accepted2 = false;
    }
}
