package com.sotsuluna.mmocoretreelines;

import io.lumine.mythic.lib.api.event.SynchronizedDataLoadEvent;
import net.Indyuce.mmocore.MMOCore;
import net.Indyuce.mmocore.api.event.PlayerChangeClassEvent;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.profess.PlayerClass;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MMOCoreTreeLines extends JavaPlugin implements Listener, TabCompleter {

    private EvolutionManager evolutionManager;
    private AccessorySlotManager accessorySlotManager;
    private RpgHudController hudController;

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
        saveDefaultConfig();
        evolutionManager = new EvolutionManager(this);
        accessorySlotManager = new AccessorySlotManager(this);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(accessorySlotManager, this);
        registerClassChangeListener();
        for (String cmd : List.of("evoright", "evoopen", "evoreset")) {
            PluginCommand pc = getCommand(cmd);
            if (pc != null) pc.setTabCompleter(this);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            evolutionManager.applyEvolutionStats(p);
            accessorySlotManager.refreshPlayer(p);
        }
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            RpgHudExpansion hudExpansion = new RpgHudExpansion(this, evolutionManager);
            hudExpansion.register();
            getLogger().info("Registered RpgHudExpansion with PlaceholderAPI.");
            hudController = new RpgHudController(this, hudExpansion);
            hudController.start();
            getLogger().info("Started RpgHudController (persistent action bar & skill-casting BossBar).");
        }
        getLogger().info("MMOCoreTreeLines enabled.");
    }

    @Override
    public void onDisable() {
        if (hudController != null) {
            hudController.stop();
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onClassChangeGuard(PlayerChangeClassEvent event) {
        PlayerChangeClassEvent.Reason reason = event.getReason();
        if (reason != PlayerChangeClassEvent.Reason.GUI
                && reason != PlayerChangeClassEvent.Reason.COMMAND_SELECT) {
            return;
        }
        PlayerData data = event.getData();
        PlayerClass curClass = data.getProfess();
        PlayerClass newClass = event.getNewClass();
        boolean curAdv = curClass != null && EvolutionManager.isAdvancedClass(curClass.getId());
        boolean newAdv = newClass != null && EvolutionManager.isAdvancedClass(newClass.getId());
        if (curAdv || newAdv) {
            event.setCancelled(true);
            if (data.isOnline() && data.getPlayer() != null) {
                data.getPlayer().sendMessage(Component.text("§c上位職への直接転職や元職へのやり直しはできません。"));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClassChangeAfter(PlayerChangeClassEvent event) {
        PlayerData data = event.getData();
        if (data.isOnline() && data.getPlayer() != null) {
            Player p = data.getPlayer();
            Bukkit.getScheduler().runTask(this, () -> evolutionManager.applyEvolutionStats(p));
        }
    }

    @EventHandler
    public void onSynchronizedDataLoad(SynchronizedDataLoadEvent event) {
        if (event.getHolder() instanceof PlayerData data && data.isOnline()) {
            Player p = data.getPlayer();
            if (p != null) {
                Bukkit.getScheduler().runTask(this, () -> {
                    evolutionManager.applyEvolutionStats(p);
                    accessorySlotManager.refreshPlayer(p);
                });
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        accessorySlotManager.ensureGuideItems(p);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            evolutionManager.applyEvolutionStats(p);
            accessorySlotManager.refreshPlayer(p);
        }, 10L);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            evolutionManager.applyEvolutionStats(p);
            accessorySlotManager.refreshPlayer(p);
        }, 30L);
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            evolutionManager.applyEvolutionStats(p);
            accessorySlotManager.refreshPlayer(p);
        }, 2L);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        if (!PlayerData.has(p)) return;
        PlayerData data = PlayerData.get(p);
        if (data.getProfess() == null || !EvolutionManager.isAdvancedClass(data.getProfess().getId())) {
            return;
        }
        String raw = event.getMessage().trim().toLowerCase(Locale.ROOT);
        if (raw.equals("/class") || raw.startsWith("/class ")
                || raw.equals("/c") || raw.startsWith("/c ")
                || raw.equals("/mmocore:class") || raw.startsWith("/mmocore:class ")
                || raw.equals("/mmocore:c") || raw.startsWith("/mmocore:c ")
                || raw.startsWith("/mmocore class select")) {
            event.setCancelled(true);
            p.sendMessage(Component.text("§c上位職に進化後は通常のクラス変更（/class）は利用できません。"));
        }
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
        if (command.getName().equalsIgnoreCase("evoright")) {
            return handleEvoRight(sender, args);
        }
        if (command.getName().equalsIgnoreCase("evoopen")) {
            if (args.length < 1) {
                sender.sendMessage(Component.text("§cUsage: /evoopen <player>"));
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(Component.text("§cプレイヤーが見つかりません（オンラインである必要があります）: " + args[0]));
                return true;
            }
            evolutionManager.openEvolutionGui(target);
            return true;
        }
        if (command.getName().equalsIgnoreCase("evoexec")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage(Component.text("§cThis command can only be executed by a player."));
                return true;
            }
            if (args.length < 1) {
                p.sendMessage(Component.text("§cUsage: /evoexec <classId>"));
                return true;
            }
            evolutionManager.executeEvolution(p, args[0]);
            return true;
        }
        if (command.getName().equalsIgnoreCase("evoreset")) {
            if (args.length < 1) {
                sender.sendMessage(Component.text("§cUsage: /evoreset <player> [classId] [level]"));
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage(Component.text("§cプレイヤーが見つかりません（オンラインである必要があります）: " + args[0]));
                return true;
            }
            String classArg = args.length >= 2 ? args[1] : null;
            Integer levelArg = null;
            if (args.length >= 3) {
                try {
                    levelArg = Integer.parseInt(args[2]);
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("§cレベルは数値で指定してください: " + args[2]));
                    return true;
                }
            }
            evolutionManager.resetEvolution(sender, target, classArg, levelArg);
            return true;
        }
        if (command.getName().equalsIgnoreCase("treelines")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    evolutionManager.applyEvolutionStats(p);
                    accessorySlotManager.refreshPlayer(p);
                }
                sender.sendMessage(Component.text("MMOCoreTreeLines reloaded."));
                return true;
            }
            sender.sendMessage(Component.text("Usage: /treelines reload"));
            return true;
        }
        return false;
    }

    private boolean handleEvoRight(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(Component.text("§cUsage: /evoright <grant|revoke> <player> <classId|all> | /evoright check <player>"));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Component.text("§cプレイヤーが見つかりません（オンラインである必要があります）: " + args[1]));
            return true;
        }
        switch (sub) {
            case "grant" -> {
                if (args.length < 3) {
                    sender.sendMessage(Component.text("§cUsage: /evoright grant <player> <classId|all>"));
                    return true;
                }
                String classArg = args[2];
                boolean isAll = classArg.equalsIgnoreCase("all");
                if (!isAll && !EvolutionManager.isAdvancedClass(classArg)) {
                    sender.sendMessage(Component.text("§c不明な上位職IDです: " + classArg + "（例: HEAVY_KNIGHT, SWORD_SAINT, all）"));
                    return true;
                }
                evolutionManager.grantEvolutionRight(target, classArg);
                String label = isAll ? "全上位職"
                        : EvolutionManager.getAdvancedClassDisplayName(classArg) + " (" + classArg.toUpperCase(Locale.ROOT) + ")";
                sender.sendMessage(Component.text("§a[EvoRight] " + target.getName() + " に「" + label + "」の進化権を付与しました。"));
                target.sendMessage(Component.text("§6§l[進化] §e「" + label + "」への進化権を獲得しました！転職の導師に話しかけて進化できます。"));
            }
            case "revoke" -> {
                if (args.length < 3) {
                    sender.sendMessage(Component.text("§cUsage: /evoright revoke <player> <classId|all>"));
                    return true;
                }
                String classArg = args[2];
                boolean isAll = classArg.equalsIgnoreCase("all");
                if (!isAll && !EvolutionManager.isAdvancedClass(classArg)) {
                    sender.sendMessage(Component.text("§c不明な上位職IDです: " + classArg + "（例: HEAVY_KNIGHT, SWORD_SAINT, all）"));
                    return true;
                }
                evolutionManager.revokeEvolutionRight(target, classArg);
                String label = isAll ? "全上位職"
                        : EvolutionManager.getAdvancedClassDisplayName(classArg) + " (" + classArg.toUpperCase(Locale.ROOT) + ")";
                sender.sendMessage(Component.text("§e[EvoRight] " + target.getName() + " の「" + label + "」の進化権を剥奪しました。"));
            }
            case "check" -> {
                Set<String> rights = evolutionManager.getEvolutionRights(target);
                String rightsStr = rights.isEmpty() ? "なし" : String.join(", ", rights);
                String curClass = PlayerData.has(target) ? PlayerData.get(target).getProfess().getId() : "N/A";
                int curLvl = PlayerData.has(target) ? PlayerData.get(target).getLevel() : 0;
                String origin = evolutionManager.getStoredOriginClass(target);
                Integer originLvl = evolutionManager.getStoredOriginLevel(target);
                String adv = evolutionManager.getStoredAdvClass(target);
                sender.sendMessage(Component.text("§b[EvoRight] " + target.getName()
                        + " | rights=[" + rightsStr + "]"
                        + " | class=" + curClass + " (Lv." + curLvl + ")"
                        + (origin != null ? " | evolvedFrom=" + origin + "@" + originLvl + "->" + adv : "")));
            }
            default -> sender.sendMessage(Component.text("§cUsage: /evoright <grant|revoke> <player> <classId|all> | /evoright check <player>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("evoright")) {
            if (args.length == 1) {
                return List.of("grant", "revoke", "check").stream()
                        .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
            }
            if (args.length == 2) return onlinePlayerNames(args[1]);
            if (args.length == 3 && (args[0].equalsIgnoreCase("grant") || args[0].equalsIgnoreCase("revoke"))) {
                String low = args[2].toLowerCase(Locale.ROOT);
                List<String> suggestions = new ArrayList<>();
                if ("all".startsWith(low)) {
                    suggestions.add("all");
                }
                for (String id : EvolutionManager.getAllAdvancedClassIds()) {
                    if (id.toLowerCase(Locale.ROOT).startsWith(low)) {
                        suggestions.add(id);
                    }
                }
                return suggestions;
            }
        } else if (name.equals("evoopen")) {
            if (args.length == 1) return onlinePlayerNames(args[0]);
        } else if (name.equals("evoreset")) {
            if (args.length == 1) return onlinePlayerNames(args[0]);
            if (args.length == 2) {
                List<String> ids = new ArrayList<>();
                for (PlayerClass pc : MMOCore.plugin.classManager.getAll()) {
                    if (pc.getId().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                        ids.add(pc.getId());
                    }
                }
                return ids;
            }
        }
        return List.of();
    }

    private List<String> onlinePlayerNames(String prefix) {
        List<String> list = new ArrayList<>();
        String low = prefix.toLowerCase(Locale.ROOT);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(low)) {
                list.add(p.getName());
            }
        }
        return list;
    }
}
