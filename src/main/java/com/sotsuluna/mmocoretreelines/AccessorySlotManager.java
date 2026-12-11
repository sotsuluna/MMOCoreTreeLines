package com.sotsuluna.mmocoretreelines;

import io.lumine.mythic.lib.api.item.NBTItem;
import io.lumine.mythic.lib.api.player.EquipmentSlot;
import io.lumine.mythic.lib.api.player.MMOPlayerData;
import io.lumine.mythic.lib.api.stat.StatInstance;
import io.lumine.mythic.lib.api.stat.StatMap;
import io.lumine.mythic.lib.api.stat.modifier.StatModifier;
import io.lumine.mythic.lib.player.modifier.ModifierSource;
import io.lumine.mythic.lib.player.modifier.ModifierType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.Indyuce.mmocore.MMOCore;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Manages Wynncraft-style accessory & backpack slots in the top row of the
 * player's inventory (slots 9..17):
 * - 9..12:  RING
 * - 13..14: BRACELET
 * - 15:     NECKLACE
 * - 16..17: BACKPACK
 */
public final class AccessorySlotManager implements Listener {

    public static final int SLOT_MIN = 9;
    public static final int SLOT_MAX = 17;
    public static final String MODIFIER_PREFIX = "acc_slot_";
    public static final String GUIDE_PDC_KEY = "mmo_acc_guide";

    public enum SlotType {
        RING("指輪", "§7[指輪枠]", "rpg_hud:acc_guide_ring", 4101),
        BRACELET("腕輪", "§7[腕輪枠]", "rpg_hud:acc_guide_bracelet", 4102),
        NECKLACE("ネックレス", "§7[ネックレス枠]", "rpg_hud:acc_guide_necklace", 4103),
        BACKPACK("バックパック", "§7[バックパック枠]", "rpg_hud:acc_guide_backpack", 4104);

        public final String jpName;
        public final String displayName;
        public final String iaId;
        public final int customModelData;

        SlotType(String jpName, String displayName, String iaId, int customModelData) {
            this.jpName = jpName;
            this.displayName = displayName;
            this.iaId = iaId;
            this.customModelData = customModelData;
        }
    }

    private static final SlotType[] SLOT_MAP = {
            SlotType.RING,      // 9
            SlotType.RING,      // 10
            SlotType.RING,      // 11
            SlotType.RING,      // 12
            SlotType.BRACELET,  // 13
            SlotType.BRACELET,  // 14
            SlotType.NECKLACE,  // 15
            SlotType.BACKPACK,  // 16
            SlotType.BACKPACK   // 17
    };

    private static final Set<String> APPLICABLE_STATS = Set.of(
            "MAX_HEALTH",
            "HEALTH_REGENERATION",
            "MAX_ABSORPTION",
            "MAX_MANA",
            "MANA_REGENERATION",
            "MAX_STAMINA",
            "STAMINA_REGENERATION",
            "ATTACK_DAMAGE",
            "ATTACK_SPEED",
            "CRITICAL_STRIKE_CHANCE",
            "CRITICAL_STRIKE_POWER",
            "SKILL_CRITICAL_STRIKE_CHANCE",
            "SKILL_CRITICAL_STRIKE_POWER",
            "WEAPON_DAMAGE",
            "SKILL_DAMAGE",
            "MAGIC_DAMAGE",
            "PHYSICAL_DAMAGE",
            "PROJECTILE_DAMAGE",
            "PVE_DAMAGE",
            "PVP_DAMAGE",
            "UNDEAD_DAMAGE",
            "LIFESTEAL",
            "SPELL_VAMPIRISM",
            "DEFENSE",
            "ARMOR",
            "ARMOR_TOUGHNESS",
            "KNOCKBACK_RESISTANCE",
            "EXPLOSION_KNOCKBACK_RESISTANCE",
            "DAMAGE_REDUCTION",
            "PHYSICAL_DAMAGE_REDUCTION",
            "MAGIC_DAMAGE_REDUCTION",
            "PROJECTILE_DAMAGE_REDUCTION",
            "FIRE_DAMAGE_REDUCTION",
            "FALL_DAMAGE_REDUCTION",
            "PVE_DAMAGE_REDUCTION",
            "PVP_DAMAGE_REDUCTION",
            "BLOCK_POWER",
            "BLOCK_RATING",
            "BLOCK_COOLDOWN_REDUCTION",
            "DODGE_RATING",
            "DODGE_COOLDOWN_REDUCTION",
            "PARRY_RATING",
            "PARRY_COOLDOWN_REDUCTION",
            "COOLDOWN_REDUCTION",
            "MOVEMENT_SPEED",
            "JUMP_STRENGTH",
            "SAFE_FALL_DISTANCE",
            "STEP_HEIGHT",
            "SNEAKING_SPEED",
            "WATER_MOVEMENT_EFFICIENCY",
            "MOVEMENT_EFFICIENCY",
            "BLOCK_BREAK_SPEED",
            "MINING_EFFICIENCY",
            "SUBMERGED_MINING_SPEED",
            "BLOCK_INTERACTION_RANGE",
            "ENTITY_INTERACTION_RANGE",
            "OXYGEN_BONUS",
            "ADDITIONAL_EXPERIENCE",
            "ADDITIONAL_EXPERIENCE_ALCHEMY",
            "ADDITIONAL_EXPERIENCE_ENCHANTING",
            "ADDITIONAL_EXPERIENCE_FARMING",
            "ADDITIONAL_EXPERIENCE_FISHING",
            "ADDITIONAL_EXPERIENCE_MINING",
            "ADDITIONAL_EXPERIENCE_SMELTING",
            "ADDITIONAL_EXPERIENCE_SMITHING",
            "ADDITIONAL_EXPERIENCE_WOODCUTTING"
    );

    private final JavaPlugin plugin;
    private final NamespacedKey guideKey;

    public AccessorySlotManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.guideKey = new NamespacedKey(plugin, GUIDE_PDC_KEY);
    }

    public static boolean isAccessorySlot(int slot) {
        return slot >= SLOT_MIN && slot <= SLOT_MAX;
    }

    public static SlotType getSlotType(int slot) {
        if (!isAccessorySlot(slot)) return null;
        return SLOT_MAP[slot - SLOT_MIN];
    }

    public boolean isManagedGameMode(Player player) {
        GameMode gm = player.getGameMode();
        return gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE;
    }

    public boolean isGuideItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(guideKey, PersistentDataType.STRING);
    }

    private boolean isMatchingGuideItem(ItemStack item, SlotType expected) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        String stored = item.getItemMeta().getPersistentDataContainer().get(guideKey, PersistentDataType.STRING);
        return expected.name().equals(stored);
    }

    public String getMmoItemType(ItemStack item) {
        if (item == null || item.getType().isAir() || isGuideItem(item)) {
            return null;
        }
        NBTItem nbt = NBTItem.get(item);
        if (!nbt.hasType()) {
            return null;
        }
        String type = nbt.getType();
        return type != null && !type.isEmpty() ? type.trim().toUpperCase(Locale.ROOT) : null;
    }

    public boolean isValidForSlot(ItemStack item, SlotType expected) {
        if (expected == null) return false;
        String type = getMmoItemType(item);
        return expected.name().equals(type);
    }

    /**
     * Builds the transparent guide placeholder item for an empty accessory slot.
     */
    public ItemStack createGuideItem(SlotType type) {
        ItemStack item = null;
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("ItemsAdder")) {
                Class<?> csClass = Class.forName("dev.lone.itemsadder.api.CustomStack");
                Method getInstance = csClass.getMethod("getInstance", String.class);
                Object cs = getInstance.invoke(null, type.iaId);
                if (cs != null) {
                    ItemStack iaItem = (ItemStack) csClass.getMethod("getItemStack").invoke(cs);
                    if (iaItem != null && !iaItem.getType().isAir()) {
                        item = iaItem.clone();
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        if (item == null) {
            item = new ItemStack(Material.PAPER);
            ItemMeta fallbackMeta = item.getItemMeta();
            if (fallbackMeta != null) {
                fallbackMeta.setCustomModelData(type.customModelData);
                item.setItemMeta(fallbackMeta);
            }
        }

        item.setAmount(1);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(type.displayName).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("§8対応タイプ: §7" + type.jpName + " (" + type.name() + ")")
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("§8装備アイテムを持ってクリックで装着")
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.setMaxStackSize(1);
            meta.addItemFlags(ItemFlag.values());
            meta.getPersistentDataContainer().set(guideKey, PersistentDataType.STRING, type.name());
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * Ensures slots 9..17 contain either valid accessories or guide items (in SURVIVAL/ADVENTURE),
     * strips any stray guide items from other slots/cursor, and recalculates accessory stats.
     */
    public void refreshPlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        ensureGuideItems(player);
        recalculateStats(player);
    }

    public void ensureGuideItems(Player player) {
        if (player == null || !player.isOnline()) return;
        PlayerInventory inv = player.getInventory();

        // Remove any stray guide items outside slots 9..17
        for (int i = 0; i < inv.getSize(); i++) {
            if (isAccessorySlot(i)) continue;
            ItemStack item = inv.getItem(i);
            if (isGuideItem(item)) {
                inv.setItem(i, null);
            }
        }
        ItemStack cursor = player.getItemOnCursor();
        if (isGuideItem(cursor)) {
            player.setItemOnCursor(null);
        }

        if (!isManagedGameMode(player)) {
            return;
        }

        boolean relocatedAny = false;
        for (int slot = SLOT_MIN; slot <= SLOT_MAX; slot++) {
            SlotType expected = getSlotType(slot);
            ItemStack current = inv.getItem(slot);

            if (isMatchingGuideItem(current, expected)) {
                continue;
            }
            if (isValidForSlot(current, expected)) {
                if (current.getAmount() > 1) {
                    ItemStack excess = current.clone();
                    excess.setAmount(current.getAmount() - 1);
                    current.setAmount(1);
                    inv.setItem(slot, current);
                    relocateOutOfAccessorySlot(player, inv, excess);
                }
                continue;
            }

            if (current != null && !current.getType().isAir() && !isGuideItem(current)) {
                relocateOutOfAccessorySlot(player, inv, current);
                relocatedAny = true;
            }
            inv.setItem(slot, createGuideItem(expected));
        }
        if (relocatedAny) {
            player.sendMessage(Component.text("§e[装備枠] インベントリ上段（アクセサリー枠）以外のスロットへアイテムを移動しました。"));
        }
    }

    private void relocateOutOfAccessorySlot(Player player, PlayerInventory inv, ItemStack item) {
        int free = findFreeMainSlot(inv);
        if (free != -1) {
            inv.setItem(free, item);
        } else {
            Location loc = player.getLocation();
            player.getWorld().dropItemNaturally(loc, item);
        }
    }

    private int findFreeMainSlot(PlayerInventory inv) {
        for (int i = 18; i <= 35; i++) {
            ItemStack s = inv.getItem(i);
            if (s == null || s.getType().isAir()) return i;
        }
        for (int i = 0; i <= 8; i++) {
            ItemStack s = inv.getItem(i);
            if (s == null || s.getType().isAir()) return i;
        }
        return -1;
    }

    /**
     * Reads MMOItems stats from slots 9..17 via MythicLib NBTItem and registers
     * StatModifiers keyed acc_slot_9..acc_slot_17.
     */
    public void recalculateStats(Player player) {
        if (player == null || !player.isOnline()) return;
        MMOPlayerData mmoData = MMOPlayerData.getOrNull(player);
        if (mmoData == null) return;

        StatMap statMap = mmoData.getStatMap();
        Set<String> registeredMmocoreStats = getRegisteredMmocoreStats();
        PlayerInventory inv = player.getInventory();

        statMap.bufferUpdates(() -> {
            for (StatInstance inst : statMap.getInstances()) {
                inst.removeIf(key -> key.startsWith(MODIFIER_PREFIX));
            }

            for (int slot = SLOT_MIN; slot <= SLOT_MAX; slot++) {
                SlotType expected = getSlotType(slot);
                ItemStack item = inv.getItem(slot);
                if (!isValidForSlot(item, expected)) {
                    continue;
                }

                NBTItem nbt = NBTItem.get(item);
                String modKey = MODIFIER_PREFIX + slot;
                Set<String> seenStats = new HashSet<>();

                for (String tag : nbt.getTags()) {
                    if (!tag.startsWith("MMOITEMS_")) continue;
                    String statId = tag.substring("MMOITEMS_".length()).toUpperCase(Locale.ROOT);
                    if (!seenStats.add(statId)) continue;
                    if (!APPLICABLE_STATS.contains(statId) && !registeredMmocoreStats.contains(statId)) {
                        continue;
                    }

                    double value = nbt.getStat(statId);
                    if (Double.isNaN(value) || Double.isInfinite(value) || Math.abs(value) <= 1e-9) {
                        continue;
                    }

                    StatModifier mod = new StatModifier(
                            modKey,
                            statId,
                            value,
                            ModifierType.FLAT,
                            EquipmentSlot.ACCESSORY,
                            ModifierSource.ACCESSORY
                    );
                    statMap.getInstance(statId).registerModifier(mod);
                }
            }
        });
    }

    private Set<String> getRegisteredMmocoreStats() {
        try {
            return MMOCore.plugin.statManager.getRegistered();
        } catch (Throwable ignored) {
            return Set.of();
        }
    }

    private void scheduleRefresh(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> refreshPlayer(player));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (!isManagedGameMode(player)) {
            if (isGuideItem(event.getCurrentItem()) || isGuideItem(event.getCursor())) {
                event.setCancelled(true);
                scheduleRefresh(player);
            } else if (event.getClickedInventory() instanceof PlayerInventory && isAccessorySlot(event.getSlot())) {
                scheduleRefresh(player);
            }
            return;
        }

        Inventory clickedInv = event.getClickedInventory();
        ClickType click = event.getClick();
        PlayerInventory pInv = player.getInventory();

        // Direct click on one of slots 9..17
        if (clickedInv instanceof PlayerInventory && isAccessorySlot(event.getSlot())) {
            event.setCancelled(true);
            handleAccessorySlotClick(player, pInv, event.getSlot(), event, click);
            return;
        }

        // Block taking/moving stray guide items anywhere
        if (isGuideItem(event.getCurrentItem()) || isGuideItem(event.getCursor())) {
            event.setCancelled(true);
            scheduleRefresh(player);
            return;
        }

        // Prevent double-click from pulling equipped accessories out of slots 9..17
        if (click == ClickType.DOUBLE_CLICK) {
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir()) {
                for (int s = SLOT_MIN; s <= SLOT_MAX; s++) {
                    ItemStack eq = pInv.getItem(s);
                    if (eq != null && !isGuideItem(eq) && eq.isSimilar(cursor)) {
                        event.setCancelled(true);
                        return;
                    }
                }
            }
        }

        // Shift-clicking an accessory from main inventory/hotbar in player's own inventory view auto-equips it
        if ((click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT)
                && clickedInv instanceof PlayerInventory
                && event.getView().getTopInventory().getType() == InventoryType.CRAFTING) {
            ItemStack clicked = event.getCurrentItem();
            String itemType = getMmoItemType(clicked);
            if (itemType != null) {
                int targetSlot = findEmptyMatchingAccessorySlot(pInv, itemType);
                if (targetSlot != -1) {
                    event.setCancelled(true);
                    ItemStack equipped = clicked.clone();
                    equipped.setAmount(1);
                    pInv.setItem(targetSlot, equipped);
                    if (clicked.getAmount() > 1) {
                        clicked.setAmount(clicked.getAmount() - 1);
                        pInv.setItem(event.getSlot(), clicked);
                    } else {
                        pInv.setItem(event.getSlot(), null);
                    }
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.7f, 1.15f);
                    recalculateStats(player);
                    return;
                }
            }
        }

        scheduleRefresh(player);
    }

    private void handleAccessorySlotClick(
            Player player,
            PlayerInventory inv,
            int slot,
            InventoryClickEvent event,
            ClickType click
    ) {
        SlotType expected = getSlotType(slot);
        if (expected == null) return;

        ItemStack current = inv.getItem(slot);
        boolean hasEquipped = !isGuideItem(current) && isValidForSlot(current, expected);

        if (click == ClickType.NUMBER_KEY) {
            int hotbar = event.getHotbarButton();
            if (hotbar < 0 || hotbar > 8) return;
            ItemStack hotbarItem = inv.getItem(hotbar);
            swapWithTargetSlot(player, inv, slot, expected, current, hasEquipped, hotbarItem,
                    replacement -> inv.setItem(hotbar, replacement));
            return;
        }

        if (click == ClickType.SWAP_OFFHAND) {
            ItemStack offhand = inv.getItemInOffHand();
            swapWithTargetSlot(player, inv, slot, expected, current, hasEquipped, offhand,
                    inv::setItemInOffHand);
            return;
        }

        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            if (!hasEquipped) return;
            int free = findFreeMainSlot(inv);
            if (free == -1) {
                player.sendMessage(Component.text("§cインベントリに空きがありません。"));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
                return;
            }
            inv.setItem(free, current);
            inv.setItem(slot, createGuideItem(expected));
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 0.95f);
            recalculateStats(player);
            return;
        }

        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            if (!hasEquipped) return;
            inv.setItem(slot, createGuideItem(expected));
            Item dropped = player.getWorld().dropItem(player.getEyeLocation(), current);
            dropped.setVelocity(player.getLocation().getDirection().multiply(0.28));
            dropped.setPickupDelay(40);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.6f, 0.9f);
            recalculateStats(player);
            return;
        }

        if (click != ClickType.LEFT && click != ClickType.RIGHT) {
            return;
        }

        ItemStack cursor = event.getCursor();
        if (cursor == null || cursor.getType().isAir()) {
            if (!hasEquipped) return;
            player.setItemOnCursor(current);
            inv.setItem(slot, createGuideItem(expected));
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 0.95f);
            recalculateStats(player);
            return;
        }

        if (!isValidForSlot(cursor, expected)) {
            notifyInvalidType(player, expected);
            return;
        }

        if (cursor.getAmount() == 1) {
            inv.setItem(slot, cursor);
            player.setItemOnCursor(hasEquipped ? current : null);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.7f, 1.15f);
            recalculateStats(player);
        } else if (!hasEquipped) {
            ItemStack one = cursor.clone();
            one.setAmount(1);
            inv.setItem(slot, one);
            cursor.setAmount(cursor.getAmount() - 1);
            player.setItemOnCursor(cursor);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.7f, 1.15f);
            recalculateStats(player);
        } else {
            player.sendMessage(Component.text("§c重ねた状態のアイテムとは入れ替えできません。"));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
        }
    }

    private void swapWithTargetSlot(
            Player player,
            PlayerInventory inv,
            int accSlot,
            SlotType expected,
            ItemStack currentAcc,
            boolean hasEquipped,
            ItemStack otherItem,
            java.util.function.Consumer<ItemStack> setOther
    ) {
        if (otherItem == null || otherItem.getType().isAir()) {
            if (!hasEquipped) return;
            setOther.accept(currentAcc);
            inv.setItem(accSlot, createGuideItem(expected));
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 0.95f);
            recalculateStats(player);
            return;
        }

        if (!isValidForSlot(otherItem, expected)) {
            notifyInvalidType(player, expected);
            return;
        }

        if (otherItem.getAmount() == 1) {
            inv.setItem(accSlot, otherItem);
            setOther.accept(hasEquipped ? currentAcc : null);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.7f, 1.15f);
            recalculateStats(player);
        } else if (!hasEquipped) {
            ItemStack one = otherItem.clone();
            one.setAmount(1);
            inv.setItem(accSlot, one);
            ItemStack rem = otherItem.clone();
            rem.setAmount(otherItem.getAmount() - 1);
            setOther.accept(rem);
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.7f, 1.15f);
            recalculateStats(player);
        } else {
            player.sendMessage(Component.text("§c重ねた状態のアイテムとは入れ替えできません。"));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
        }
    }

    private int findEmptyMatchingAccessorySlot(PlayerInventory inv, String itemType) {
        for (int slot = SLOT_MIN; slot <= SLOT_MAX; slot++) {
            SlotType expected = getSlotType(slot);
            if (expected != null && expected.name().equals(itemType) && isGuideItem(inv.getItem(slot))) {
                return slot;
            }
        }
        return -1;
    }

    private void notifyInvalidType(Player player, SlotType expected) {
        player.sendMessage(Component.text("§cこの枠には「" + expected.jpName + " (" + expected.name() + ")」のみ装備できます。"));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (isGuideItem(event.getOldCursor())) {
            event.setCancelled(true);
            scheduleRefresh(player);
            return;
        }
        if (!isManagedGameMode(player)) {
            return;
        }
        for (int rawSlot : event.getRawSlots()) {
            Inventory targetInv = event.getView().getInventory(rawSlot);
            if (targetInv instanceof PlayerInventory) {
                int converted = event.getView().convertSlot(rawSlot);
                if (isAccessorySlot(converted)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
        scheduleRefresh(player);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            scheduleRefresh(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        ItemStack dropped = event.getItemDrop().getItemStack();
        if (isGuideItem(dropped)) {
            event.setCancelled(true);
            scheduleRefresh(event.getPlayer());
        } else {
            scheduleRefresh(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerSwapHandItems(PlayerSwapHandItemsEvent event) {
        if (isGuideItem(event.getMainHandItem()) || isGuideItem(event.getOffHandItem())) {
            event.setCancelled(true);
            scheduleRefresh(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isGuideItem);
        Player player = event.getEntity();
        if (!event.getKeepInventory()) {
            // Clear stats immediately on non-keepInventory death
            Bukkit.getScheduler().runTask(plugin, () -> recalculateStats(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        scheduleRefresh(event.getPlayer());
    }
}
