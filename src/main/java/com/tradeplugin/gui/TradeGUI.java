package com.tradeplugin.gui;

import com.tradeplugin.TradePlugin;
import com.tradeplugin.models.TradeSession;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * 54 slotluk takas menüsü. Dolgu camı YOK — boş slotlar gerçekten boş.
 *
 * Satır 0  : [_][Sen][_][_][_][_][_][Karşı][_]
 * Satır 1-3: Sol 3x3 = senin itemlerin | Sağ 3x3 = karşı tarafın itemleri
 * Satır 5  : [İptal][_][_][Onay][Bilgi][Durum][_][_][_]
 *
 * Menü InventoryHolder ile tanınır; InventoryView hiç kullanılmaz (1.21'de class -> interface oldu).
 */
public final class TradeGUI implements InventoryHolder {

    public static final int[] LEFT_ITEM_SLOTS = {9, 10, 11, 18, 19, 20, 27, 28, 29};
    public static final int[] RIGHT_ITEM_SLOTS = {15, 16, 17, 24, 25, 26, 33, 34, 35};

    private static final int MY_INFO_SLOT = 1;
    private static final int PARTNER_INFO_SLOT = 7;
    public static final int CANCEL_SLOT = 45;
    public static final int ACCEPT_SLOT = 48;
    private static final int COUNTDOWN_SLOT = 49;
    private static final int STATUS_SLOT = 50;

    private final TradePlugin plugin;
    private final TradeSession session;
    private final Player viewer;
    private final UUID viewerId;
    private final Inventory inventory;

    public TradeGUI(TradePlugin plugin, TradeSession session, Player viewer) {
        this.plugin = plugin;
        this.session = session;
        this.viewer = viewer;
        this.viewerId = viewer.getUniqueId();

        String partner = session.getPartnerName(viewerId);
        this.inventory = Bukkit.createInventory(this, Menus.SIZE,
                ChatColor.DARK_GRAY + "» " + ChatColor.GOLD + "Takas"
                        + ChatColor.DARK_GRAY + " | " + ChatColor.YELLOW + partner
                        + ChatColor.DARK_GRAY + " «");

        inventory.setItem(MY_INFO_SLOT, Menus.button(Material.OAK_SIGN,
                ChatColor.GOLD + "✦ " + viewer.getName() + " ✦",
                ChatColor.YELLOW + "Senin bölgen (sol 3x3)",
                ChatColor.GRAY + "Vermek istediğin itemleri buraya koy"));
        inventory.setItem(PARTNER_INFO_SLOT, Menus.button(Material.OAK_SIGN,
                ChatColor.AQUA + "✦ " + partner + " ✦",
                ChatColor.YELLOW + "Karşı tarafın bölgesi (sağ 3x3)",
                ChatColor.GRAY + "Bu bölgeye dokunamazsın"));
        inventory.setItem(CANCEL_SLOT, Menus.button(Material.BARRIER,
                ChatColor.RED + "✘ Takası İptal Et",
                ChatColor.GRAY + "Menüyü kapatır, itemlerin geri verilir"));
        updateButtons();
    }

    /** @return menü gerçekten açıldıysa true (başka eklenti engelleyebilir) */
    public boolean open() {
        return viewer.openInventory(inventory) != null && isViewing();
    }

    public boolean isViewing() {
        return inventory.getViewers().contains(viewer);
    }

    // ── Görünüm ─────────────────────────────────────────────────────────

    /** Onay / bilgi / durum butonlarını oturumun durumuna göre yeniler. */
    public void updateButtons() {
        String partner = session.getPartnerName(viewerId);
        int cdSec = plugin.getSettings().countdownSeconds;

        if (session.isCountingDown()) {
            inventory.setItem(ACCEPT_SLOT, Menus.button(Material.YELLOW_WOOL,
                    ChatColor.YELLOW + "⏳ Geri sayım sürüyor",
                    ChatColor.GRAY + "Durdurmak için tıkla"));
        } else {
            inventory.setItem(ACCEPT_SLOT, session.isAccepted(viewerId)
                    ? Menus.button(Material.YELLOW_WOOL,
                            ChatColor.YELLOW + "⏳ Onayladın, bekleniyor...",
                            ChatColor.GRAY + "Onayı geri almak için tıkla")
                    : Menus.button(Material.LIME_WOOL,
                            ChatColor.GREEN + "✔ Kabul Et",
                            ChatColor.GRAY + "Takası onaylamak için tıkla",
                            ChatColor.YELLOW + "İki taraf onaylayınca " + cdSec + " saniye sayılır"));
            inventory.setItem(COUNTDOWN_SLOT, Menus.button(Material.PAPER,
                    ChatColor.AQUA + "ℹ Takas Bilgisi",
                    ChatColor.GRAY + "İki taraf da onaylarsa sayım başlar",
                    ChatColor.GRAY + "Item değişirse onaylar sıfırlanır",
                    ChatColor.YELLOW + "Menüyü kapatmak = iptal"));
        }

        inventory.setItem(STATUS_SLOT, session.isAccepted(session.getPartner(viewerId))
                ? Menus.button(Material.GREEN_WOOL,
                        ChatColor.GREEN + "✔ " + partner + " onayladı",
                        ChatColor.GRAY + "Karşı taraf hazır")
                : Menus.button(Material.RED_WOOL,
                        ChatColor.RED + "✘ " + partner + " bekliyor",
                        ChatColor.GRAY + "Henüz onaylamadı"));
    }

    public void showCountdown(int seconds) {
        ItemStack clock = Menus.button(Material.CLOCK,
                ChatColor.GOLD + "⏱ " + seconds + " saniye",
                ChatColor.YELLOW + "Takas tamamlanıyor...",
                ChatColor.GRAY + "Durdurmak için onay butonuna tıkla");
        clock.setAmount(Math.max(1, seconds));
        inventory.setItem(COUNTDOWN_SLOT, clock);
    }

    /** Karşı tarafın teklifini sağ bölgede gösterir (yalnızca değişen slotlar yazılır). */
    public void showPartnerItems() {
        ItemStack[] theirs = session.getOfferedItems(session.getPartner(viewerId));
        for (int i = 0; i < RIGHT_ITEM_SLOTS.length; i++) {
            ItemStack now = inventory.getItem(RIGHT_ITEM_SLOTS[i]);
            if (Objects.equals(Menus.isAir(now) ? null : now, theirs[i])) continue;
            inventory.setItem(RIGHT_ITEM_SLOTS[i], theirs[i] == null ? null : theirs[i].clone());
        }
    }

    // ── Itemler ─────────────────────────────────────────────────────────

    /**
     * Sol bölgeyi okuyup oturuma kopyalar.
     *
     * @return teklif gerçekten değiştiyse true
     */
    public boolean syncOffer() {
        ItemStack[] items = new ItemStack[LEFT_ITEM_SLOTS.length];
        for (int i = 0; i < items.length; i++) {
            ItemStack raw = inventory.getItem(LEFT_ITEM_SLOTS[i]);
            if (!Menus.isAir(raw)) items[i] = raw.clone();
        }
        if (Arrays.equals(session.getOfferedItems(viewerId), items)) return false;
        session.setOfferedItems(viewerId, items);
        return true;
    }

    /**
     * Sol bölgedeki GERÇEK itemleri alır ve menüyü boşaltır.
     * Itemler menüden yalnızca bir kez çıkabildiği için kopyalanamaz.
     */
    public ItemStack[] takeOffer() {
        ItemStack[] items = new ItemStack[LEFT_ITEM_SLOTS.length];
        for (int i = 0; i < items.length; i++) {
            ItemStack raw = inventory.getItem(LEFT_ITEM_SLOTS[i]);
            if (!Menus.isAir(raw)) items[i] = raw.clone();
        }
        inventory.clear();
        return items;
    }

    /**
     * Itemi sol bölgeye ekler: önce aynı türden yarım yığınlar, sonra boş slotlar.
     *
     * @return sığmayan miktar
     */
    public int addToOffer(ItemStack source) {
        int left = source.getAmount();
        int max = Math.max(1, source.getMaxStackSize());
        for (int slot : LEFT_ITEM_SLOTS) {
            if (left <= 0) return 0;
            ItemStack in = inventory.getItem(slot);
            if (Menus.isAir(in) || !in.isSimilar(source) || in.getAmount() >= max) continue;
            int move = Math.min(left, max - in.getAmount());
            ItemStack merged = in.clone();
            merged.setAmount(in.getAmount() + move);
            inventory.setItem(slot, merged);
            left -= move;
        }
        for (int slot : LEFT_ITEM_SLOTS) {
            if (left <= 0) return 0;
            if (!Menus.isAir(inventory.getItem(slot))) continue;
            ItemStack put = source.clone();
            put.setAmount(left);
            inventory.setItem(slot, put);
            left = 0;
        }
        return left;
    }

    public static boolean isOfferSlot(int slot) {
        for (int s : LEFT_ITEM_SLOTS) if (s == slot) return true;
        return false;
    }

    @Override
    public Inventory getInventory() { return inventory; }
    public TradeSession getSession() { return session; }
    public Player getViewer() { return viewer; }
}
