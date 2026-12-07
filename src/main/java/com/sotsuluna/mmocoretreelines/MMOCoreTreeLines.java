package com.sotsuluna.mmocoretreelines;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MMOCoreTreeLines extends JavaPlugin implements Listener {

    private NamespacedKey lineKey;
    private final Map<UUID, ItemStack[]> savedInventories = new HashMap<>();

    private static final String[] SHAPES = {
            "h", "v", "ul", "ur", "dl", "dr", "tul", "tur", "tdl", "tdr", "cross"
    };

    private static final Map<String, String[]> STARTER_WEAPONS = Map.of(
            "GLADIATOR", new String[]{"SWORD", "STARTER_GLADIATOR_SWORD"},
            "MARAUDER", new String[]{"GREATAXE", "STARTER_MARAUDER_AXE"},
            "PUGILIST", new String[]{"GAUNTLET", "STARTER_PUGILIST_FIST"},
            "LANCER", new String[]{"SPEAR", "STARTER_LANCER_SPEAR"},
            "ARCHER", new String[]{"BOW", "STARTER_ARCHER_BOW"},
            "THAUMATURGE", new String[]{"STAFF", "STARTER_THAUMATURGE_STAFF"},
            "ARCANIST", new String[]{"TOME", "STARTER_ARCANIST_TOME"},
            "CONJURER", new String[]{"WAND", "STARTER_CONJURER_WAND"}
    );

    private static final Pattern NUMBER_PATTERN = Pattern.compile("(\\d+)");

    @Override
    public void onEnable() {
        lineKey = new NamespacedKey(this, "tree_line");
        Bukkit.getPluginManager().registerEvents(this, this);
        registerClassChangeListener();
        getLogger().info("MMOCoreTreeLines enabled.");
    }

    @SuppressWarnings("unchecked")
    private void registerClassChangeListener() {
        try {
            Class<? extends Event> eventClass = (Class<? extends Event>) Class.forName(
                    "net.Indyuce.mmocore.api.event.PlayerChangeClassEvent");
            Bukkit.getPluginManager().registerEvent(
                    eventClass, this, EventPriority.MONITOR,
                    (listener, event) -> handleClassChange(event), this, true);
        } catch (Exception e) {
            getLogger().warning("Could not hook PlayerChangeClassEvent: " + e.getMessage());
        }
    }

    private void handleClassChange(Event event) {
        try {
            Object newClass = event.getClass().getMethod("getNewClass").invoke(event);
            if (newClass == null) return;
            String classId = ((String) newClass.getClass().getMethod("getId").invoke(newClass)).toUpperCase();
            String[] weapon = STARTER_WEAPONS.get(classId);
            if (weapon == null) return;

            Object playerData = event.getClass().getMethod("getData").invoke(event);
            Player player = (Player) playerData.getClass().getMethod("getPlayer").invoke(playerData);
            if (player == null) return;

            NamespacedKey givenKey = new NamespacedKey(this, "starter_" + classId.toLowerCase());
            if (player.getPersistentDataContainer().has(givenKey, PersistentDataType.BYTE)) {
                return;
            }
            player.getPersistentDataContainer().set(givenKey, PersistentDataType.BYTE, (byte) 1);

            Bukkit.getScheduler().runTask(this, () -> {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        "mi give " + weapon[0] + " " + weapon[1] + " " + player.getName());
                player.sendMessage(Component.text("§a初期装備を受け取りました！"));
            });
        } catch (Exception e) {
            getLogger().warning("Failed to grant starter weapon: " + e.getMessage());
        }
    }

    @Override
    public void onDisable() {
        for (UUID uuid : List.copyOf(savedInventories.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) restoreInventory(p);
        }
        savedInventories.clear();
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        Inventory top = event.getInventory();
        if (isSkillTreeGui(top)) {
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
            Bukkit.getScheduler().runTask(this, () -> refreshGui(top));
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            restoreInventory(player);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        restoreInventory(event.getPlayer());
    }

    private void restoreInventory(Player player) {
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
        Inventory top = event.getView().getTopInventory();
        if (!isSkillTreeGui(top)) return;

        if (event.getCurrentItem() != null && isLineItem(event.getCurrentItem())) {
            event.setCancelled(true);
            return;
        }

        Bukkit.getScheduler().runTask(this, () -> refreshGui(top));
    }

    private void refreshGui(Inventory inv) {
        updateStackAmounts(inv);
        updateTreeLines(inv);
    }

    private void updateStackAmounts(Inventory inv) {
        for (int slot : new int[]{45, 47}) {
            ItemStack item = inv.getItem(slot);
            if (item != null && !item.getType().isAir()) {
                int pts = extractLastNumberFromLore(item);
                item.setAmount(Math.max(1, Math.min(64, pts)));
            }
        }
    }

    private int extractLastNumberFromLore(ItemStack item) {
        if (!item.hasItemMeta()) return 1;
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = meta.lore();
        if (lore == null || lore.isEmpty()) return 1;
        String lastLine = PlainTextComponentSerializer.plainText().serialize(lore.get(lore.size() - 1));
        Matcher m = NUMBER_PATTERN.matcher(lastLine);
        int sum = 0;
        boolean found = false;
        while (m.find()) {
            found = true;
            sum += Integer.parseInt(m.group(1));
        }
        return found ? sum : 1;
    }

    private boolean isSkillTreeGui(Inventory inv) {
        if (inv.getSize() != 54) return false;
        ItemStack realloc = inv.getItem(47);
        return realloc != null && realloc.getType() == Material.CAULDRON;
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

        // Detect node slots across all 9 columns (0..8) and 5 rows (0..4)
        boolean[][] hasNode = new boolean[5][9];
        boolean[][] litNode = new boolean[5][9];
        for (int r = 0; r < 5; r++) {
            for (int c = 0; c < 9; c++) {
                ItemStack item = inv.getItem(r * 9 + c);
                if (item != null && !item.getType().isAir() && !isLineItem(item)) {
                    hasNode[r][c] = true;
                    litNode[r][c] = isUnlockedNode(item);
                }
            }
        }

        for (int r = 0; r < 5; r++) {
            for (int c = 0; c < 9; c++) {
                if (hasNode[r][c]) continue;

                boolean u = (r > 0 && hasNode[r - 1][c]);
                boolean d = (r < 4 && hasNode[r + 1][c]);
                boolean l = (c > 0 && hasNode[r][c - 1]);
                boolean rgt = (c < 8 && hasNode[r][c + 1]);

                if (c == 8 && l && (hasNode[r][5] || hasNode[r][3] || hasNode[r][1] || hasNode[r][0])) rgt = true;
                if (c == 0 && rgt && (hasNode[r][3] || hasNode[r][5] || hasNode[r][7] || hasNode[r][8])) l = true;
                if (r == 4 && u && (hasNode[2][c] || hasNode[0][c])) d = true;
                if (r == 0 && d && (hasNode[2][c] || hasNode[4][c])) u = true;

                int count = (u ? 1 : 0) + (d ? 1 : 0) + (l ? 1 : 0) + (rgt ? 1 : 0);
                if (count < 2) continue;

                int shapeIdx = getShapeIndex(u, d, l, rgt);
                if (shapeIdx < 0) continue;

                boolean lit = (u && r > 0 && litNode[r - 1][c])
                        || (d && r < 4 && litNode[r + 1][c])
                        || (l && c > 0 && litNode[r][c - 1])
                        || (rgt && c < 8 && litNode[r][c + 1]);

                inv.setItem(r * 9 + c, createLineItem(shapeIdx, lit));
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

    private ItemStack createLineItem(int shapeIdx, boolean lit) {
        String id = "ff14_ui:tree_line_" + SHAPES[shapeIdx] + "_" + (lit ? "lit" : "dark");
        ItemStack item = getItemsAdderItem(id);
        if (item == null) {
            item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
            ItemMeta fallbackMeta = item.getItemMeta();
            fallbackMeta.setCustomModelData((lit ? 2001 : 1001) + shapeIdx);
            item.setItemMeta(fallbackMeta);
        }
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.empty());
        meta.setHideTooltip(true);
        meta.getPersistentDataContainer().set(lineKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("stopen")) {
            if (sender instanceof Player p) {
                String sel = args.length >= 1 ? args[0] : "";
                String px = args.length >= 2 ? args[1] : "";
                String py = args.length >= 3 ? args[2] : "";
                SkillTreeMcguiHelper.openFor(this, p, sel, px, py);
            }
            return true;
        }
        if (command.getName().equalsIgnoreCase("stupgrade")) {
            if (sender instanceof Player p && args.length >= 2) {
                SkillTreeMcguiHelper.upgradeNode(this, p, args[0], args[1]);
            }
            return true;
        }
        if (command.getName().equalsIgnoreCase("strealloc")) {
            if (sender instanceof Player p) {
                SkillTreeMcguiHelper.reallocate(this, p);
            }
            return true;
        }
        if (command.getName().equalsIgnoreCase("treelines")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                for (UUID uuid : List.copyOf(savedInventories.keySet())) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null) restoreInventory(p);
                }
                savedInventories.clear();
                sender.sendMessage(Component.text("MMOCoreTreeLines reloaded."));
                return true;
            }
            sender.sendMessage(Component.text("Usage: /treelines reload"));
            return true;
        }
        if (!command.getName().equalsIgnoreCase("safewarp")) return false;
        if (args.length < 2) return true;

        Player player = Bukkit.getPlayerExact(args[0]);
        if (player == null) return true;

        double maxRange = 10.0;
        try {
            maxRange = Math.max(1.0, Math.min(100.0, Double.parseDouble(args[1])));
        } catch (NumberFormatException ignored) {
        }

        Location eye = player.getEyeLocation();
        RayTraceResult hit = player.rayTraceBlocks(maxRange, FluidCollisionMode.NEVER);
        Location dest;

        if (hit != null && hit.getHitBlock() != null) {
            Block hitBlock = hit.getHitBlock();
            BlockFace face = hit.getHitBlockFace();
            Block target = (face == BlockFace.UP)
                    ? hitBlock.getRelative(BlockFace.UP)
                    : (face != null ? hitBlock.getRelative(face) : hitBlock.getRelative(BlockFace.UP));

            // If hitting side of a 1-block ledge, check if standing on top of hitBlock is safe
            if (face != BlockFace.UP && !isSafeStanding(target) && isSafeStanding(hitBlock.getRelative(BlockFace.UP))) {
                target = hitBlock.getRelative(BlockFace.UP);
            }
            // If standing space is blocked above, try stepping 1 block down or up
            if (!isSafeStanding(target)) {
                if (isSafeStanding(target.getRelative(BlockFace.DOWN))) {
                    target = target.getRelative(BlockFace.DOWN);
                } else if (isSafeStanding(target.getRelative(BlockFace.UP))) {
                    target = target.getRelative(BlockFace.UP);
                }
            }
            dest = target.getLocation().add(0.5, 0.0, 0.5);
        } else {
            // Aiming at air: step forward maxRange and snap down to ground if within 5 blocks
            Location airEnd = eye.clone().add(eye.getDirection().normalize().multiply(maxRange));
            Block b = airEnd.getBlock();
            for (int dy = 0; dy <= 5; dy++) {
                Block candidate = b.getRelative(0, -dy, 0);
                if (!candidate.getRelative(BlockFace.DOWN).isPassable() && isSafeStanding(candidate)) {
                    b = candidate;
                    break;
                }
            }
            dest = b.getLocation().add(0.5, 0.0, 0.5);
        }

        dest.setYaw(eye.getYaw());
        dest.setPitch(eye.getPitch());
        player.teleport(dest);
        player.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
        return true;
    }

    private boolean isSafeStanding(Block feet) {
        return feet.isPassable() && feet.getRelative(BlockFace.UP).isPassable();
    }

    private ItemStack getItemsAdderItem(String namespacedId) {
        try {
            Class<?> csClass = Class.forName("dev.lone.itemsadder.api.CustomStack");
            Method getInstance = csClass.getMethod("getInstance", String.class);
            Object stack = getInstance.invoke(null, namespacedId);
            if (stack != null) {
                Method getItemStack = csClass.getMethod("getItemStack");
                return (ItemStack) getItemStack.invoke(stack);
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
