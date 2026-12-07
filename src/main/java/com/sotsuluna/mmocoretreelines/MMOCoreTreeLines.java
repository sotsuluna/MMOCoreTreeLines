package com.sotsuluna.mmocoretreelines;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;

import org.bukkit.NamespacedKey;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

public class MMOCoreTreeLines extends JavaPlugin implements Listener {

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

    @Override
    public void onEnable() {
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
                sender.sendMessage(Component.text("MMOCoreTreeLines reloaded."));
                return true;
            }
            sender.sendMessage(Component.text("Usage: /treelines reload"));
            return true;
        }
        return false;
    }
}
