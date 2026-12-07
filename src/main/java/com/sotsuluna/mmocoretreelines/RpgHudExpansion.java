package com.sotsuluna.mmocoretreelines;

import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.Indyuce.mmocore.api.player.PlayerData;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

/**
 * PlaceholderAPI expansion providing dynamic ItemsAdder bar glyphs
 * (%rpghud_hp_bar%, %rpghud_mana_bar%, %rpghud_stamina_bar%, %rpghud_shield_icon%)
 * backed by MMOCore / player stats.
 */
public final class RpgHudExpansion extends PlaceholderExpansion {

    private static final int MAX_FRAME = 20;
    private final JavaPlugin plugin;

    public RpgHudExpansion(JavaPlugin plugin) {
        this.plugin = plugin;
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
        if (player == null || params == null) {
            return "";
        }
        String key = params.toLowerCase(Locale.ROOT);
        switch (key) {
            case "hp_bar" -> {
                double cur = player.getHealth();
                AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
                double max = (attr != null && attr.getValue() > 0.0) ? attr.getValue() : 20.0;
                return resolveFontImage(player, "hp_bar_" + toFrame(cur, max));
            }
            case "mana_bar" -> {
                if (!PlayerData.has(player)) {
                    return resolveFontImage(player, "mana_bar_0");
                }
                PlayerData data = PlayerData.get(player);
                double cur = data.getMana();
                double max = data.getStats().getStat("MAX_MANA");
                return resolveFontImage(player, "mana_bar_" + toFrame(cur, max));
            }
            case "stamina_bar" -> {
                if (!PlayerData.has(player)) {
                    return resolveFontImage(player, "stamina_bar_0");
                }
                PlayerData data = PlayerData.get(player);
                double cur = data.getStamina();
                double max = data.getStats().getStat("MAX_STAMINA");
                return resolveFontImage(player, "stamina_bar_" + toFrame(cur, max));
            }
            case "shield_icon" -> {
                return resolveFontImage(player, "shield_icon");
            }
            default -> {
                return null;
            }
        }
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

    private static String resolveFontImage(Player player, String imageId) {
        String token = "%img_" + imageId + "%";
        String resolved = PlaceholderAPI.setPlaceholders(player, token);
        if (resolved == null || resolved.equals(token) || resolved.equals(imageId)) {
            return "";
        }
        return resolved;
    }
}
