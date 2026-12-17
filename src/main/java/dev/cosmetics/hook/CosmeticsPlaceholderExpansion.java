package dev.cosmetics.hook;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public class CosmeticsPlaceholderExpansion extends PlaceholderExpansion {

    private final CosmeticsPlugin plugin;

    public CosmeticsPlaceholderExpansion(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "cosmetics";
    }

    @Override
    public @NotNull String getAuthor() {
        return "CosmeticsTeam";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer offlinePlayer, @NotNull String params) {
        String lower = params.toLowerCase();

        if (lower.equals("total")) {
            return String.valueOf(plugin.getCosmeticManager().getAllCosmetics().size());
        }

        if (offlinePlayer == null) {
            return "";
        }

        Player online = offlinePlayer.getPlayer();
        PlayerCosmeticProfile profile = online != null
                ? plugin.getProfileManager().getOrCreate(online)
                : plugin.getProfileManager().getOrCreate(offlinePlayer.getUniqueId(), offlinePlayer.getName());

        return switch (lower) {
            case "coins", "balance" -> String.valueOf(profile.getCoins());
            case "coins_formatted" -> CoinsPlaceholderExpansion.formatWithSpaces(profile.getCoins())
                    + " " + plugin.getConfig().getString("settings.currency-symbol", "⛃");
            case "coins_short" -> CoinsPlaceholderExpansion.formatCompact(profile.getCoins());
            case "equipped_count" -> String.valueOf(profile.getEquippedCount());
            case "unlocked" -> online != null
                    ? String.valueOf(plugin.getCosmeticManager().countTotalUnlocked(online))
                    : "0";
            case "title", "title_suffix" -> {
                String eqId = profile.getEquippedId(CosmeticCategory.TITLES);
                CosmeticItem item = eqId != null ? plugin.getCosmeticManager().getById(eqId) : null;
                yield item != null ? plugin.getTitleManager().formatTitleSuffix(item, (System.currentTimeMillis() / 90L) % 1000L / 20.0) : "";
            }
            default -> {
                if (lower.startsWith("active_")) {
                    String catRaw = lower.substring("active_".length());
                    CosmeticCategory cat = CosmeticCategory.fromString(catRaw);
                    if (cat != null) {
                        String eqId = profile.getEquippedId(cat);
                        CosmeticItem item = eqId != null ? plugin.getCosmeticManager().getById(eqId) : null;
                        yield item != null ? ColorUtil.color(item.getDisplayName()) : "Нет";
                    }
                }
                yield null;
            }
        };
    }
}
