package com.sotsuluna.mmocoretreelines;

import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.profess.PlayerClass;
import net.Indyuce.mmocore.manager.data.OfflinePlayerData;
import org.bukkit.OfflinePlayer;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

/**
 * PlaceholderAPI expansion providing RPG HUD bars, formatted MMOCore stats,
 * overlaid numeric widgets positioned beside the hotbar, and evolution trial state flags.
 */
public final class RpgHudExpansion extends PlaceholderExpansion {

    private static final int MAX_FRAME = 20;
    private static final int BAR_WIDTH = 54;
    private static final int GLYPH_WIDTH = 4;
    private static final int GLYPH_GAP = 1;
    private static final int SHIELD_WIDTH = 9;
    private static final int SHIELD_GAP = 2;
    private static final int HOTBAR_GAP_WIDTH = 200; // 9px left margin + 182px hotbar + 9px right margin

    private final JavaPlugin plugin;
    private final EvolutionManager evolutionManager;

    private record HudStats(double hp, double maxHp, double mana, double maxMana,
                            double stamina, double maxStamina, double armor) {}

    public RpgHudExpansion(JavaPlugin plugin, EvolutionManager evolutionManager) {
        this.plugin = plugin;
        this.evolutionManager = evolutionManager;
    }

    @Override
    public String getIdentifier() {
        return "rpghud";
    }

    @Override
    public String getAuthor() {
        return "sotsuluna";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    public String onPlaceholderRequest(Player player, String params) {
        return resolve(player, params);
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        return resolve(player, params);
    }

    private String resolve(OfflinePlayer offlinePlayer, String params) {
        if (params == null) {
            return "";
        }
        String key = params.toLowerCase(Locale.ROOT);
        Player onlinePlayer = offlinePlayer != null ? offlinePlayer.getPlayer() : null;

        switch (key) {
            case "has_evo_right" -> {
                if (onlinePlayer == null) return "false";
                return evolutionManager.getEvolutionRights(onlinePlayer).isEmpty() ? "false" : "true";
            }
            case "is_initial_evo_ready" -> {
                if (onlinePlayer == null || !PlayerData.has(onlinePlayer)) return "false";
                PlayerData data = PlayerData.get(onlinePlayer);
                PlayerClass profess = data.getProfess();
                if (profess == null) return "false";
                boolean ready = EvolutionManager.isInitialClass(profess.getId())
                        && data.getLevel() >= EvolutionManager.MIN_EVOLUTION_LEVEL;
                return ready ? "true" : "false";
            }
            case "shield_icon" -> {
                return resolveFontImage(offlinePlayer, "shield_icon");
            }
            default -> {
                // Handled below using stats
            }
        }

        HudStats s = readStats(offlinePlayer);
        return switch (key) {
            case "hp_bar" -> resolveFontImage(offlinePlayer, "hp_bar_" + toFrame(s.hp(), s.maxHp()));
            case "mana_bar" -> resolveFontImage(offlinePlayer, "mana_bar_" + toFrame(s.mana(), s.maxMana()));
            case "stamina_bar" -> resolveFontImage(offlinePlayer, "stamina_bar_" + toFrame(s.stamina(), s.maxStamina()));
            case "hp_text" -> formatPair(s.hp(), s.maxHp());
            case "mana_text" -> formatPair(s.mana(), s.maxMana());
            case "stamina_text" -> formatPair(s.stamina(), s.maxStamina());
            case "armor_text" -> String.valueOf(Math.max(0L, Math.round(s.armor())));
            case "hp_widget" -> buildBarWithOverlay(
                    offlinePlayer, "hp_bar_" + toFrame(s.hp(), s.maxHp()),
                    formatPair(s.hp(), s.maxHp()), "hud_top_");
            case "mana_widget" -> buildBarWithOverlay(
                    offlinePlayer, "mana_bar_" + toFrame(s.mana(), s.maxMana()),
                    formatPair(s.mana(), s.maxMana()), "hud_top_");
            case "stamina_widget" -> buildBarWithOverlay(
                    offlinePlayer, "stamina_bar_" + toFrame(s.stamina(), s.maxStamina()),
                    formatPair(s.stamina(), s.maxStamina()), "hud_bot_");
            case "armor_widget" -> buildArmorWidget(
                    offlinePlayer, String.valueOf(Math.max(0L, Math.round(s.armor()))));
            case "hud" -> buildFullHud(offlinePlayer, s);
            default -> null;
        };
    }

    private HudStats readStats(OfflinePlayer offlinePlayer) {
        if (offlinePlayer != null && offlinePlayer.getPlayer() != null) {
            Player player = offlinePlayer.getPlayer();
            double hp = player.getHealth();
            AttributeInstance maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = (maxHpAttr != null && maxHpAttr.getValue() > 0.0) ? maxHpAttr.getValue() : 20.0;

            AttributeInstance armorAttr = player.getAttribute(Attribute.ARMOR);
            double armor = armorAttr != null ? armorAttr.getValue() : 0.0;

            double mana = 20.0;
            double maxMana = 20.0;
            double stamina = 20.0;
            double maxStamina = 20.0;

            if (PlayerData.has(player)) {
                PlayerData data = PlayerData.get(player);
                mana = data.getMana();
                maxMana = Math.max(0.0, data.getStats().getStat("MAX_MANA"));
                stamina = data.getStamina();
                maxStamina = Math.max(0.0, data.getStats().getStat("MAX_STAMINA"));
                armor = Math.max(armor, Math.max(0.0, data.getStats().getStat("ARMOR")));
            }
            return new HudStats(hp, maxHp, mana, maxMana, stamina, maxStamina, armor);
        }

        if (offlinePlayer != null) {
            try {
                OfflinePlayerData off = OfflinePlayerData.get(offlinePlayer.getUniqueId());
                if (off != null && off.getProfess() != null) {
                    PlayerClass pc = off.getProfess();
                    int lvl = Math.max(1, off.getLevel());
                    double maxHp = Math.max(1.0, pc.calculateBaseStat("MAX_HEALTH", lvl));
                    double maxMana = Math.max(0.0, pc.calculateBaseStat("MAX_MANA", lvl));
                    double maxStamina = Math.max(0.0, pc.calculateBaseStat("MAX_STAMINA", lvl));
                    double armor = Math.max(0.0, pc.calculateBaseStat("ARMOR", lvl));
                    return new HudStats(maxHp, maxHp, maxMana, maxMana, maxStamina, maxStamina, armor);
                }
            } catch (Exception ignored) {
                // Fall back to defaults when offline player data is unavailable
            }
        }
        return new HudStats(20.0, 20.0, 20.0, 20.0, 20.0, 20.0, 0.0);
    }

    private String buildFullHud(OfflinePlayer player, HudStats s) {
        String hpWidget = buildBarWithOverlay(
                player, "hp_bar_" + toFrame(s.hp(), s.maxHp()),
                formatPair(s.hp(), s.maxHp()), "hud_top_");
        String armorWidget = buildArmorWidget(
                player, String.valueOf(Math.max(0L, Math.round(s.armor()))));
        String manaWidget = buildBarWithOverlay(
                player, "mana_bar_" + toFrame(s.mana(), s.maxMana()),
                formatPair(s.mana(), s.maxMana()), "hud_top_");
        String staminaWidget = buildBarWithOverlay(
                player, "stamina_bar_" + toFrame(s.stamina(), s.maxStamina()),
                formatPair(s.stamina(), s.maxStamina()), "hud_bot_");

        if (hpWidget.isEmpty() || manaWidget.isEmpty() || staminaWidget.isEmpty()) {
            return "";
        }

        String backColumn = offsetPixels(player, -BAR_WIDTH);
        String gapHotbar = offsetPixels(player, HOTBAR_GAP_WIDTH);
        return hpWidget + backColumn + armorWidget + gapHotbar
                + manaWidget + backColumn + staminaWidget;
    }

    private String buildBarWithOverlay(OfflinePlayer player, String barImageId,
                                       String text, String digitPrefix) {
        String bar = resolveFontImage(player, barImageId);
        if (bar.isEmpty()) {
            return "";
        }
        String digits = renderDigits(player, text, digitPrefix);
        if (digits.isEmpty()) {
            return bar;
        }
        int n = text.length();
        int digitsWidth = digitsTotalWidth(n);
        int startX = (BAR_WIDTH - digitsWidth) / 2;
        int back = BAR_WIDTH - startX;
        int forward = back - digitsWidth;
        return bar + offsetPixels(player, -back) + digits + offsetPixels(player, forward);
    }

    private String buildArmorWidget(OfflinePlayer player, String armorText) {
        String shield = resolveFontImage(player, "shield_icon");
        String digits = renderDigits(player, armorText, "hud_bot_");
        if (shield.isEmpty()) {
            return offsetPixels(player, BAR_WIDTH);
        }
        int n = digits.isEmpty() ? 0 : armorText.length();
        int digitsWidth = n > 0 ? digitsTotalWidth(n) : 0;
        int contentWidth = SHIELD_WIDTH + (n > 0 ? SHIELD_GAP + digitsWidth : 0);
        int padLeft = Math.max(0, (BAR_WIDTH - contentWidth) / 2);
        int padRight = BAR_WIDTH - padLeft - contentWidth;

        StringBuilder sb = new StringBuilder();
        sb.append(offsetPixels(player, padLeft));
        sb.append(shield);
        if (n > 0) {
            sb.append(offsetPixels(player, SHIELD_GAP));
            sb.append(digits);
        }
        sb.append(offsetPixels(player, padRight));
        return sb.toString();
    }

    private static int digitsTotalWidth(int charCount) {
        if (charCount <= 0) {
            return 0;
        }
        return charCount * GLYPH_WIDTH + (charCount - 1) * GLYPH_GAP;
    }

    private String renderDigits(OfflinePlayer player, String text, String digitPrefix) {
        String gap = offsetPixels(player, GLYPH_GAP);
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String suffix;
            if (c >= '0' && c <= '9') {
                suffix = String.valueOf(c);
            } else if (c == '/') {
                suffix = "slash";
            } else {
                continue;
            }
            String glyph = resolveFontImage(player, digitPrefix + suffix);
            if (glyph.isEmpty()) {
                return "";
            }
            if (!first) {
                sb.append(gap);
            }
            sb.append(glyph);
            first = false;
        }
        return sb.toString();
    }

    private static String formatPair(double cur, double max) {
        long maxInt = Math.max(0L, Math.round(max));
        long curInt = Math.max(0L, Math.round(cur));
        if (cur > 0.0 && curInt == 0L) {
            curInt = 1L;
        }
        return curInt + "/" + maxInt;
    }

    private static int toFrame(double cur, double max) {
        if (max <= 0.0 || cur <= 0.0) {
            return 0;
        }
        double ratio = Math.max(0.0, Math.min(1.0, cur / max));
        int frame = (int) Math.round(ratio * MAX_FRAME);
        if (frame == 0) {
            frame = 1;
        }
        return Math.min(MAX_FRAME, frame);
    }

    private static String offsetPixels(OfflinePlayer player, int px) {
        if (px == 0) {
            return "";
        }
        String token = "%img_offset_" + px + "%";
        String resolved = PlaceholderAPI.setPlaceholders(player, token);
        if (resolved == null || resolved.equals(token)) {
            return "";
        }
        return resolved;
    }

    private static String resolveFontImage(OfflinePlayer player, String imageId) {
        String token = "%img_" + imageId + "%";
        String resolved = PlaceholderAPI.setPlaceholders(player, token);
        if (resolved == null || resolved.equals(token) || resolved.equals(imageId)) {
            return "";
        }
        return resolved;
    }
}
