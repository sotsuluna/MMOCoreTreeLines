package com.sotsuluna.mmocoretreelines;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public class MMOCoreTreeLines extends JavaPlugin implements Listener {

    private NamespacedKey lineKey;

    @Override
    public void onEnable() {
        lineKey = new NamespacedKey(this, "tree_line");
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("MMOCoreTreeLines enabled.");
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        Inventory inv = event.getInventory();
        if (isSkillTreeGui(inv)) {
            Bukkit.getScheduler().runTask(this, () -> updateTreeLines(inv));
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory inv = event.getInventory();
        if (isSkillTreeGui(inv)) {
            if (event.getCurrentItem() != null && isLineItem(event.getCurrentItem())) {
                event.setCancelled(true);
                return;
            }
            Bukkit.getScheduler().runTask(this, () -> updateTreeLines(inv));
        }
    }

    private boolean isSkillTreeGui(Inventory inv) {
        if (inv.getSize() != 54) return false;
        ItemStack realloc = inv.getItem(45);
        return realloc != null && realloc.getType() == Material.CAULDRON;
    }

    private boolean isUnlockedNode(ItemStack item) {
        if (item == null) return false;
        Material t = item.getType();
        return t == Material.WHITE_CONCRETE || t == Material.GREEN_CONCRETE;
    }

    private void updateTreeLines(Inventory inv) {
        // Clear old line items
        for (int slot = 0; slot < 45; slot++) {
            ItemStack item = inv.getItem(slot);
            if (isLineItem(item)) {
                inv.setItem(slot, null);
            }
        }

        // Detect node slots (rows 0..4, cols 1..8)
        boolean[][] hasNode = new boolean[5][9];
        boolean[][] litNode = new boolean[5][9];
        for (int r = 0; r < 5; r++) {
            for (int c = 1; c < 9; c++) {
                ItemStack item = inv.getItem(r * 9 + c);
                if (item != null && !item.getType().isAir() && !isLineItem(item)) {
                    hasNode[r][c] = true;
                    litNode[r][c] = isUnlockedNode(item);
                }
            }
        }

        // Place connectors in empty slots
        for (int r = 0; r < 5; r++) {
            for (int c = 1; c < 9; c++) {
                if (hasNode[r][c]) continue;

                boolean u = (r > 0 && hasNode[r - 1][c]);
                boolean d = (r < 4 && hasNode[r + 1][c]);
                boolean l = (c > 1 && hasNode[r][c - 1]);
                boolean rgt = (c < 8 && hasNode[r][c + 1]);

                // Extend off-screen at edges when tree continues
                if (c == 8 && l && (hasNode[r][5] || hasNode[r][3] || hasNode[r][1])) rgt = true;
                if (c == 1 && rgt && (hasNode[r][4] || hasNode[r][6] || hasNode[r][8])) l = true;
                if (r == 4 && u && (hasNode[2][c] || hasNode[0][c])) d = true;
                if (r == 0 && d && (hasNode[2][c] || hasNode[4][c])) u = true;

                int count = (u ? 1 : 0) + (d ? 1 : 0) + (l ? 1 : 0) + (rgt ? 1 : 0);
                if (count < 2) continue;

                int shapeIdx = getShapeIndex(u, d, l, rgt);
                if (shapeIdx < 0) continue;

                boolean lit = (u && r > 0 && litNode[r - 1][c])
                        || (d && r < 4 && litNode[r + 1][c])
                        || (l && c > 1 && litNode[r][c - 1])
                        || (rgt && c < 8 && litNode[r][c + 1]);

                int cmd = (lit ? 2001 : 1001) + shapeIdx;
                inv.setItem(r * 9 + c, createLineItem(cmd));
            }
        }
    }

    private int getShapeIndex(boolean u, boolean d, boolean l, boolean r) {
        if (u && d && l && r) return 10; // cross
        if (u && d && l) return 6;       // tul
        if (u && d && r) return 7;       // tur
        if (u && l && r) return 8;       // tdl
        if (d && l && r) return 9;       // tdr
        if (l && r) return 0;            // h
        if (u && d) return 1;            // v
        if (u && l) return 2;            // ul
        if (u && r) return 3;            // ur
        if (d && l) return 4;            // dl
        if (d && r) return 5;            // dr
        return -1;
    }

    private boolean isLineItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(lineKey, PersistentDataType.BYTE);
    }

    private ItemStack createLineItem(int customModelData) {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.empty());
        meta.setCustomModelData(customModelData);
        meta.setHideTooltip(true);
        meta.getPersistentDataContainer().set(lineKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }
}
