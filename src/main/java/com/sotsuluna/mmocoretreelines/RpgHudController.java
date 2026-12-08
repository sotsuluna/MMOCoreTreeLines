package com.sotsuluna.mmocoretreelines;

import net.Indyuce.mmocore.api.event.PlayerEnterCastingModeEvent;
import net.Indyuce.mmocore.api.event.PlayerExitCastingModeEvent;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.skill.ClassSkill;
import net.Indyuce.mmocore.skill.binding.BoundSkillInfo;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drives the persistent RPG HUD action bar independently of MMOCore's action bar
 * and renders MMOCore skill-casting slots on a BossBar so HUD bars stay visible during casting.
 */
public final class RpgHudController implements Listener {

    private static final long HUD_UPDATE_PERIOD_TICKS = 2L;

    private final JavaPlugin plugin;
    private final RpgHudExpansion hudExpansion;
    private final Map<UUID, BossBar> castingBossBars = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> allowOurActionBar = ConcurrentHashMap.newKeySet();
    private Object packetListener;
    private BukkitTask tickTask;

    public RpgHudController(JavaPlugin plugin, RpgHudExpansion hudExpansion) {
        this.plugin = plugin;
        this.hudExpansion = hudExpansion;
    }

    public void start() {
        stop();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        registerActionBarFilter();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllPlayers, 20L, HUD_UPDATE_PERIOD_TICKS);
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        unregisterActionBarFilter();
        for (Map.Entry<UUID, BossBar> entry : castingBossBars.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null) {
                p.hideBossBar(entry.getValue());
            }
        }
        castingBossBars.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnterCastingMode(PlayerEnterCastingModeEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> updatePlayerHudAndBossBar(player));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExitCastingMode(PlayerExitCastingModeEvent event) {
        hideCastingBossBar(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        hideCastingBossBar(event.getPlayer());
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
        Component hudComp = Component.text(hud, NamedTextColor.WHITE);
        hideCastingBossBar(player);

        if (data.isCasting()) {
            String rawSkill = formatSkillBar(player, data);
            int w = estimatePixelWidth(rawSkill);
            int half = w / 2;
            String leftShift = RpgHudExpansion.offsetPixels(player, -half);
            String rightShift = RpgHudExpansion.offsetPixels(player, -(w - half));
            Component skillComp = Component.text(leftShift, NamedTextColor.WHITE)
                    .append(LegacyComponentSerializer.legacySection().deserialize(rawSkill))
                    .append(Component.text(rightShift, NamedTextColor.WHITE));
            sendOurActionBar(player, hudComp.append(skillComp));
        } else if (!hud.isEmpty()) {
            sendOurActionBar(player, hudComp);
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
                    com.comphenix.protocol.PacketType.Play.Server.SET_ACTION_BAR_TEXT) {
                @Override
                public void onPacketSending(com.comphenix.protocol.events.PacketEvent event) {
                    Player p = event.getPlayer();
                    if (p != null && !allowOurActionBar.contains(p.getUniqueId())) {
                        event.setCancelled(true);
                    }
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
