package com.tradeplugin.gui;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;

/** Menü ortak yardımcıları. */
public final class Menus {

    public static final int SIZE = 54;

    private static NamespacedKey buttonKey;

    private Menus() {
    }

    public static void init(NamespacedKey key) {
        buttonKey = key;
    }

    /**
     * Bu envanter bizim menülerimizden biriyse sahibini, değilse null döner.
     * Dünyadaki sandık vb. için getHolder() ÇAĞRILMAZ: o çağrı her tıklamada
     * bloğun tam kopyasını çıkarır ve kalabalık sunucuda gereksiz yük bindirir.
     */
    public static InventoryHolder holderOf(Inventory inv) {
        if (inv == null || inv.getSize() != SIZE || inv.getLocation() != null) return null;
        InventoryHolder h = inv.getHolder();
        return h instanceof TradeGUI || h instanceof TradeLogGUI || h instanceof TradeLogGUI.DetailView ? h : null;
    }

    public static boolean isAir(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getAmount() <= 0;
    }

    /** Menü butonu; gizli etiket sayesinde oyuncu itemiyle karışmaz. */
    public static ItemStack button(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(Arrays.asList(lore));
            meta.getPersistentDataContainer().set(buttonKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }
}
