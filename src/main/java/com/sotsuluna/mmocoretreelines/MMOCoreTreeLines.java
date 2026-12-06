package com.sotsuluna.mmocoretreelines;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MMOCoreTreeLines extends JavaPlugin implements Listener {

    private NamespacedKey lineKey;
    private final Map<UUID, ItemStack[]> savedInventories = new HashMap<>();

    // Top slot -> Bottom inventory slot (PlayerInventory 9..35)
    private static final Map<Integer, Integer> CONTROL_SLOTS = Map.of(
            48, 12, // Left
            49, 13, // Up
            50, 14, // Down
            51, 15, // Right
            9,  21, // Sword (tree icon)
            45, 23  // Cauldron (reallocation)
    );

    @Override
    public void onEnable() {
        lineKey = new NamespacedKey(this, "tree_line");
        Bukkit.getPluginManager().registerEvents(this, this);
        getLogger().info("MMOCoreTreeLines enabled.");
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        Inventory top = event.getInventory();
        if (!isSkillTreeGui(top)) return;

        // Save player inventory once
        if (!savedInventories.containsKey(player.getUniqueId())) {
            PlayerInventory pinv = player.getInventory();
            ItemStack[] contents = new ItemStack[36];
            for (int i = 0; i < 36; i++) {
                ItemStack it = pinv.getItem(i);
                contents[i] = it != null ? it.clone() : null;
                pinv.setItem(i, null);
            }
            savedInventories.put(player.getUniqueId(), contents);
        }

        Bukkit.getScheduler().runTask(this, () -> {
            moveControlsToBottom(player, top);
            updateTreeLines(top);
        });
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        ItemStack[] saved = savedInventories.remove(player.getUniqueId());
        if (saved != null) {
            PlayerInventory pinv = player.getInventory();
            for (int i = 0; i < 36; i++) {
                pinv.setItem(i, saved[i]);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        InventoryView view = event.getView();
        Inventory top = view.getTopInventory();
        if (!isSkillTreeGui(top)) return;

        if (event.getClickedInventory() == view.getBottomInventory()) {
            event.setCancelled(true);
            int clickedBottom = event.getSlot();
            for (Map.Entry<Integer, Integer> entry : CONTROL_SLOTS.entrySet()) {
                if (entry.getValue() == clickedBottom) {
                    int topSlot = entry.getKey();
                    InventoryClickEvent forwarded = new InventoryClickEvent(
                            view, InventoryType.SlotType.CONTAINER, topSlot, event.getClick(), event.getAction()
                    );
                    Bukkit.getPluginManager().callEvent(forwarded);
                    Bukkit.getScheduler().runTask(this, () -> {
                        moveControlsToBottom(player, top);
                        updateTreeLines(top);
                    });
                    return;
                }
            }
            return;
        }

        if (event.getCurrentItem() != null && isLineItem(event.getCurrentItem())) {
            event.setCancelled(true);
            return;
        }

        Bukkit.getScheduler().runTask(this, () -> {
            moveControlsToBottom(player, top);
            updateTreeLines(top);
        });
    }

    private void moveControlsToBottom(Player player, Inventory top) {
        PlayerInventory pinv = player.getInventory();
        for (Map.Entry<Integer, Integer> entry : CONTROL_SLOTS.entrySet()) {
            ItemStack item = top.getItem(entry.getKey());
            if (item != null && !item.getType().isAir()) {
                pinv.setItem(entry.getValue(), item.clone());
                top.setItem(entry.getKey(), null);
            }
        }
    }

    private boolean isSkillTreeGui(Inventory inv) {
        if (inv.getSize() != 54) return false;
        ItemStack realloc = inv.getItem(45);
        return (realloc != null && realloc.getType() == Material.CAULDRON)
                || savedInventories.values().stream().anyMatch(v -> true) && inv.getHolder() != null && inv.getHolder().getClass().getName().contains("mmocore");
    }

    private boolean isUnlockedNode(ItemStack item) {
        if (item == null) return false;
        Material t = item.getType();
        return t == Material.WHITE_CONCRETE || t == Material.GREEN_CONCRETE;
    }

    private void updateTreeLines(Inventory inv) {
        for (int slot = 0; slot < 45; slot++) {
            ItemStack item = inv.getItem(slot);
            if (isLineItem(item)) {
                inv.setItem(slot, null);
            }
        }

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

        for (int r = 0; r < 5; r++) {
            for (int c = 1; c < 9; c++) {
                if (hasNode[r][c]) continue;

                boolean u = (r > 0 && hasNode[r - 1][c]);
                boolean d = (r < 4 && hasNode[r + 1][c]);
                boolean l = (c > 1 && hasNode[r][c - 1]);
                boolean rgt = (c < 8 && hasNode[r][c + 1]);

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
        if (u && d && l && r) return 10;
        if (u && d && l) return 6;
        if (u && d && r) return 7;
        if (u && l && r) return 8;
        if (d && l && r) return 9;
        if (l && r) return 0;
        if (u && d) return 1;
        if (u && l) return 2;
        if (u && r) return 3;
        if (d && l) return 4;
        if (d && r) return 5;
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
