package com.sotsuluna.mmocoretreelines;

import net.Indyuce.mmocore.api.event.PlayerEnterCastingModeEvent;
import net.Indyuce.mmocore.api.event.PlayerExitCastingModeEvent;
import net.Indyuce.mmocore.api.event.PlayerResourceUpdateEvent;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.profess.resource.PlayerResource;
import net.Indyuce.mmocore.skill.ClassSkill;
import net.Indyuce.mmocore.skill.binding.BoundSkillInfo;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives the persistent RPG HUD action bar independently of MMOCore's action bar
 * and renders MMOCore skill-casting slots on a BossBar so HUD bars stay visible during casting.
 */
public final class RpgHudController implements Listener {

    private static final long HUD_UPDATE_PERIOD_TICKS = 2L;
    private static final long FOOD_SPRINT_PERIOD_TICKS = 4L;
    private static final int FIXED_FOOD_LEVEL = 19;
    /** Sprint always empties the stamina bar in roughly this many seconds (from full). */
    private static final double SPRINT_DURATION_SECONDS = 30.0;
    private static final double MIN_SPRINT_STAMINA = 0.5;
    private static final double EXHAUSTED_RECOVER_RATIO = 0.20;

    private final JavaPlugin plugin;
    private final RpgHudExpansion hudExpansion;
    private final Map<UUID, BossBar> castingBossBars = new ConcurrentHashMap<>();
    private final Map<UUID, org.bukkit.scoreboard.Scoreboard> prevScoreboards = new ConcurrentHashMap<>();
    private final Map<UUID, org.bukkit.scoreboard.Scoreboard> castingScoreboards = new ConcurrentHashMap<>();
    private final Set<UUID> allowOurActionBar = ConcurrentHashMap.newKeySet();
    private final Set<UUID> exhaustedSprintPlayers = ConcurrentHashMap.newKeySet();
    private Object packetListener;
    private BukkitTask tickTask;
    private BukkitTask foodAndSprintTask;

    public RpgHudController(JavaPlugin plugin, RpgHudExpansion hudExpansion) {
        this.plugin = plugin;
        this.hudExpansion = hudExpansion;
    }

    public void start() {
        stop();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        registerActionBarFilter();
        for (Player player : Bukkit.getOnlinePlayers()) {
            maintainFoodLevel(player);
        }
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllPlayers, 20L, HUD_UPDATE_PERIOD_TICKS);
        foodAndSprintTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFoodAndSprint,
                FOOD_SPRINT_PERIOD_TICKS, FOOD_SPRINT_PERIOD_TICKS);
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (foodAndSprintTask != null) {
            foodAndSprintTask.cancel();
            foodAndSprintTask = null;
        }
        unregisterActionBarFilter();
        for (Map.Entry<UUID, BossBar> entry : castingBossBars.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null) {
                p.hideBossBar(entry.getValue());
            }
        }
        for (UUID uuid : castingScoreboards.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                hideCastingScoreboard(p);
            }
        }
        prevScoreboards.clear();
        castingScoreboards.clear();
        castingBossBars.clear();
        exhaustedSprintPlayers.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnterCastingMode(PlayerEnterCastingModeEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> updatePlayerHudAndBossBar(player));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExitCastingMode(PlayerExitCastingModeEvent event) {
        hideCastingBossBar(event.getPlayer());
        hideCastingScoreboard(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        exhaustedSprintPlayers.remove(event.getPlayer().getUniqueId());
        hideCastingBossBar(event.getPlayer());
        hideCastingScoreboard(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        event.setCancelled(true);
        maintainFoodLevel(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        maintainFoodLevel(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        exhaustedSprintPlayers.remove(player.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> maintainFoodLevel(player));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerResourceUpdate(PlayerResourceUpdateEvent event) {
        if (event.getResource() != PlayerResource.STAMINA) return;
        if (event.getReason() != PlayerResourceUpdateEvent.UpdateReason.REGENERATION) return;
        Player player = event.getPlayer();
        if (player == null) return;
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) return;
        if (player.isSprinting() && !exhaustedSprintPlayers.contains(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerToggleSprint(PlayerToggleSprintEvent event) {
        if (!event.isSprinting()) return;
        Player player = event.getPlayer();
        GameMode mode = player.getGameMode();
        if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) return;
        if (!PlayerData.has(player)) return;
        PlayerData data = PlayerData.get(player);
        if (!data.getMMOPlayerData().isPlaying()) return;
        if (updateAndCheckExhausted(player.getUniqueId(), data)) {
            // Defer stopping sprint to the next tick so server->client entity state transitions cleanly
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    player.setSprinting(false);
                }
            });
        }
    }

    private void tickFoodAndSprint() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline()) continue;
            maintainFoodLevel(player);
            if (player.isDead()) continue;
            GameMode mode = player.getGameMode();
            if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) continue;
            if (!PlayerData.has(player)) continue;
            PlayerData data = PlayerData.get(player);
            if (!data.getMMOPlayerData().isPlaying()) continue;

            UUID uuid = player.getUniqueId();
            if (updateAndCheckExhausted(uuid, data)) {
                if (player.isSprinting()) {
                    player.setSprinting(false);
                }
                continue;
            }
            if (!player.isSprinting()) continue;

            double maxStamina = Math.max(1.0, data.getStats().getStat("MAX_STAMINA"));
            double drainPerSecond = maxStamina / SPRINT_DURATION_SECONDS;
            double drain = drainPerSecond * (FOOD_SPRINT_PERIOD_TICKS / 20.0);
            data.giveStamina(-drain);
            if (data.getStamina() < MIN_SPRINT_STAMINA) {
                exhaustedSprintPlayers.add(uuid);
                player.setSprinting(false);
            }
            maintainFoodLevel(player);
        }
    }

    private boolean updateAndCheckExhausted(UUID uuid, PlayerData data) {
        double stamina = data.getStamina();
        double maxStamina = Math.max(1.0, data.getStats().getStat("MAX_STAMINA"));
        double recoverThreshold = Math.max(MIN_SPRINT_STAMINA, maxStamina * EXHAUSTED_RECOVER_RATIO);
        if (stamina < MIN_SPRINT_STAMINA) {
            exhaustedSprintPlayers.add(uuid);
            return true;
        }
        if (exhaustedSprintPlayers.contains(uuid)) {
            if (stamina >= recoverThreshold) {
                exhaustedSprintPlayers.remove(uuid);
                return false;
            }
            return true;
        }
        return false;
    }

    private void maintainFoodLevel(Player player) {
        int target = exhaustedSprintPlayers.contains(player.getUniqueId()) ? 6 : FIXED_FOOD_LEVEL;
        if (player.getFoodLevel() != target) {
            player.setFoodLevel(target);
        }
    }

    private void tickAllPlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            updatePlayerHudAndBossBar(player);
        }
    }

    private void updatePlayerHudAndBossBar(Player player) {
        if (!player.isOnline() || player.isDead() || !PlayerData.has(player)) {
            hideCastingBossBar(player);
            return;
        }
        PlayerData data = PlayerData.get(player);
        if (!data.getMMOPlayerData().isPlaying()) {
            hideCastingBossBar(player);
            return;
        }

        String hud = hudExpansion.buildHud(player);
        if (!hud.isEmpty()) {
            sendOurActionBar(player, Component.text(hud, NamedTextColor.WHITE));
        }

        hideCastingBossBar(player);
        if (data.isCasting()) {
            showOrUpdateCastingScoreboard(player, data);
        } else {
            hideCastingScoreboard(player);
        }
    }

    private void sendOurActionBar(Player player, Component comp) {
        UUID id = player.getUniqueId();
        allowOurActionBar.add(id);
        try {
            player.sendActionBar(comp);
        } finally {
            allowOurActionBar.remove(id);
        }
    }

    private void registerActionBarFilter() {
        if (Bukkit.getPluginManager().getPlugin("ProtocolLib") == null) return;
        try {
            com.comphenix.protocol.events.PacketAdapter adapter = new com.comphenix.protocol.events.PacketAdapter(
                    plugin, com.comphenix.protocol.events.ListenerPriority.HIGHEST,
                    com.comphenix.protocol.PacketType.Play.Server.SET_ACTION_BAR_TEXT,
                    com.comphenix.protocol.PacketType.Play.Server.SYSTEM_CHAT) {
                @Override
                public void onPacketSending(com.comphenix.protocol.events.PacketEvent event) {
                    Player p = event.getPlayer();
                    if (p == null || allowOurActionBar.contains(p.getUniqueId())) return;
                    if (event.getPacketType() == com.comphenix.protocol.PacketType.Play.Server.SYSTEM_CHAT) {
                        Boolean overlay = event.getPacket().getBooleans().readSafely(0);
                        if (overlay == null || !overlay) return;
                    }
                    event.setCancelled(true);
                }
            };
            com.comphenix.protocol.ProtocolLibrary.getProtocolManager().addPacketListener(adapter);
            this.packetListener = adapter;
        } catch (Throwable ignored) {}
    }

    private void unregisterActionBarFilter() {
        if (packetListener != null && Bukkit.getPluginManager().getPlugin("ProtocolLib") != null) {
            try {
                com.comphenix.protocol.ProtocolLibrary.getProtocolManager().removePacketListener(
                        (com.comphenix.protocol.events.PacketListener) packetListener);
            } catch (Throwable ignored) {}
            packetListener = null;
        }
    }

    private int estimatePixelWidth(String legacyText) {
        int width = 0;
        boolean bold = false;
        for (int i = 0; i < legacyText.length(); i++) {
            char c = legacyText.charAt(i);
            if ((c == '§' || c == '&') && i + 1 < legacyText.length()) {
                char code = Character.toLowerCase(legacyText.charAt(i + 1));
                if (code == 'l') bold = true;
                else if (code == 'r' || (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f')) bold = false;
                i++;
                continue;
            }
            int cw;
            if (c == ' ') cw = 4;
            else if (c == '[' || c == ']' || c == '.' || c == ':' || c == '!' || c == 'i' || c == 'l') cw = 3;
            else if (c == '☄') cw = 9;
            else if (c < 128) cw = 6;
            else cw = 10;
            width += cw + (bold && c != ' ' ? 1 : 0);
        }
        return width;
    }

    private void showOrUpdateCastingBossBar(Player player, PlayerData data) {
        String formatted = formatSkillBar(player, data);
        Component title = LegacyComponentSerializer.legacySection().deserialize(formatted);
        BossBar bar = castingBossBars.computeIfAbsent(player.getUniqueId(), uuid -> {
            BossBar created = BossBar.bossBar(title, 1.0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
            player.showBossBar(created);
            return created;
        });
        bar.name(title);
    }

    private void hideCastingBossBar(Player player) {
        BossBar bar = castingBossBars.remove(player.getUniqueId());
        if (bar != null) {
            player.hideBossBar(bar);
        }
    }

    private void showOrUpdateCastingScoreboard(Player player, PlayerData data) {
        UUID uuid = player.getUniqueId();
        org.bukkit.scoreboard.Scoreboard sb = castingScoreboards.computeIfAbsent(uuid, id -> {
            prevScoreboards.put(id, player.getScoreboard());
            org.bukkit.scoreboard.Scoreboard created = Bukkit.getScoreboardManager().getNewScoreboard();
            org.bukkit.scoreboard.Objective obj = created.registerNewObjective(
                    "skillcast", org.bukkit.scoreboard.Criteria.DUMMY,
                    LegacyComponentSerializer.legacySection().deserialize("§e§l☄ §a§lSKILL CASTING §e§l☄"));
            obj.numberFormat(io.papermc.paper.scoreboard.numbers.NumberFormat.blank());
            obj.setDisplaySlot(org.bukkit.scoreboard.DisplaySlot.SIDEBAR);
            player.setScoreboard(created);
            return created;
        });

        if (player.getScoreboard() != sb) {
            player.setScoreboard(sb);
        }

        org.bukkit.scoreboard.Objective obj = sb.getObjective("skillcast");
        if (obj == null) return;

        for (String entry : new java.util.HashSet<>(sb.getEntries())) {
            sb.resetScores(entry);
        }

        int heldSlot = player.getInventory().getHeldItemSlot();
        int score = 10;
        boolean hasAny = false;
        for (BoundSkillInfo info : data.getBoundSkills().values()) {
            if (info.isPassive()) continue;
            hasAny = true;
            ClassSkill cs = info.getClassSkill();
            int idx = info.skillBarCastSlot + (heldSlot < info.skillBarCastSlot ? 1 : 0);
            String name = org.bukkit.ChatColor.stripColor(
                    org.bukkit.ChatColor.translateAlternateColorCodes('&', cs.getSkill().getName()));
            String line;
            if (data.getCooldownMap().isOnCooldown(cs)) {
                long remainingSec = Math.max(1L,
                        (data.getCooldownMap().getInfo(cs).getRemaining() + 999L) / 1000L);
                line = String.format("§6[%d] §c%s §7(%ds)", idx, name, remainingSec);
            } else if (hasInsufficientResource(cs, data, "mana", data.getMana())
                    || hasInsufficientResource(cs, data, "stamina", data.getStamina())) {
                line = String.format("§6[%d] §9%s §7(不足)", idx, name);
            } else {
                line = String.format("§6[%d] §a%s", idx, name);
            }
            if (line.length() > 40) line = line.substring(0, 40);
            obj.getScore(line).setScore(score--);
        }
        if (!hasAny) {
            obj.getScore("§7(スキル未設定)").setScore(1);
        }
    }

    private void hideCastingScoreboard(Player player) {
        UUID uuid = player.getUniqueId();
        org.bukkit.scoreboard.Scoreboard removed = castingScoreboards.remove(uuid);
        org.bukkit.scoreboard.Scoreboard prev = prevScoreboards.remove(uuid);
        if (removed != null) {
            if (prev != null) {
                player.setScoreboard(prev);
            } else if (Bukkit.getScoreboardManager() != null) {
                player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
        }
    }

    private String formatSkillBar(Player player, PlayerData data) {
        StringBuilder sb = new StringBuilder("§e§l☄ §a§lSKILL CASTING §e§l☄");
        int heldSlot = player.getInventory().getHeldItemSlot();
        boolean hasAny = false;

        for (BoundSkillInfo info : data.getBoundSkills().values()) {
            if (info.isPassive()) {
                continue;
            }
            ClassSkill classSkill = info.getClassSkill();
            int displaySlot = info.skillBarCastSlot + (heldSlot < info.skillBarCastSlot ? 1 : 0);
            String skillName = classSkill.getSkill().getName();

            if (!hasAny) {
                sb.append("  ");
                hasAny = true;
            } else {
                sb.append(" §7- ");
            }

            if (data.getCooldownMap().isOnCooldown(classSkill)) {
                long remainingSec = Math.max(1L,
                        (data.getCooldownMap().getInfo(classSkill).getRemaining() + 999L) / 1000L);
                sb.append("§6[").append(displaySlot).append("] §c§l").append(skillName)
                        .append(" §6(§c").append(remainingSec).append("s§6)");
            } else if (hasInsufficientResource(classSkill, data, "mana", data.getMana())
                    || hasInsufficientResource(classSkill, data, "stamina", data.getStamina())) {
                sb.append("§6[").append(displaySlot).append("] §9§l").append(skillName);
            } else {
                sb.append("§6[").append(displaySlot).append("] §a§l").append(skillName);
            }
        }
        return sb.toString();
    }

    private static boolean hasInsufficientResource(ClassSkill skill, PlayerData data, String param, double current) {
        if (!skill.getSkill().hasParameter(param)) {
            return false;
        }
        return skill.getParameter(param, data) > current;
    }
}
