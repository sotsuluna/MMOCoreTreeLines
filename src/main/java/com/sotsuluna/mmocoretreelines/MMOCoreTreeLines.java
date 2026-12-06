package com.sotsuluna.mmocoretreelines;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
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
        this.lineKey = new NamespacedKey(this, "tree_line");
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("MMOCoreTreeLines enabled.");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!isSkillTreeInventory(event.getInventory())) return;
        Bukkit.getScheduler().runTaskLater(this, () -> refreshLines(player, event.getInventory()), 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        if (!isSkillTreeInventory(top)) return;
        Bukkit.getScheduler().runTaskLater(this, () -> refreshLines(player, top), 1L);
    }

    private boolean isSkillTreeInventory(Inventory inv) {
        if (inv.getSize() != 54 || inv.getHolder() == null) return false;
        String holderName = inv.getHolder().getClass().getName();
        return holderName.contains("SkillTree") || holderName.contains("mmocore");
    }

    private void refreshLines(Player player, Inventory inv) {
        if (player.getOpenInventory().getTopInventory() != inv) return;

        // Clear previous line items in canvas (rows 0..4, slots 0..44)
        for (int slot = 0; slot < 45; slot++) {
            ItemStack item = inv.getItem(slot);
            if (isLineItem(item)) {
                inv.setItem(slot, null);
            }
        }

        // Detect node slots (rows 0..4, cols 1..8 to avoid sidebar col 0)
        boolean[][] hasNode = new boolean[5][9];
        for (int r = 0; r < 5; r++) {
            for (int c = 1; c < 9; c++) {
                ItemStack item = inv.getItem(r * 9 + c);
                if (item != null && !item.getType().isAir() && !isLineItem(item)) {
                    hasNode[r][c] = true;
                }
            }
        }

        // Place horizontal and vertical connectors in empty slots between nodes
        for (int r = 0; r < 5; r++) {
            for (int c = 1; c < 9; c++) {
                if (hasNode[r][c]) continue;
                boolean horiz = (c - 1 >= 1 && c + 1 < 9 && hasNode[r][c - 1] && hasNode[r][c + 1])
                        || (c == 8 && hasNode[r][7] && (hasNode[r][5] || hasNode[r][3] || hasNode[r][1]))
                        || (c == 1 && hasNode[r][2] && (hasNode[r][4] || hasNode[r][6] || hasNode[r][8]));
                boolean vert = (r - 1 >= 0 && r + 1 < 5 && hasNode[r - 1][c] && hasNode[r + 1][c]);
                if (horiz || vert) {
                    inv.setItem(r * 9 + c, createLineItem(horiz ? 1001 : 1002));
                }
            }
        }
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
