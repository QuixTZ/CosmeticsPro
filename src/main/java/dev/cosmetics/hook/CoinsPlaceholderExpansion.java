package dev.cosmetics.hook;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.PlayerCosmeticProfile;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Общий плейсхолдер баланса монет (%coins_balance%, %coins_formatted%, %coins%, %coins_short%)
 * для удобного использования в скорбордах, табе, меню и любых других плагинах сервера.
 */
public class CoinsPlaceholderExpansion extends PlaceholderExpansion {

    private final CosmeticsPlugin plugin;

    public CoinsPlaceholderExpansion(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "coins";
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
        if (offlinePlayer == null) {
            return "0";
        }
        Player online = offlinePlayer.getPlayer();
        PlayerCosmeticProfile profile = online != null
                ? plugin.getProfileManager().getOrCreate(online)
                : plugin.getProfileManager().getOrCreate(offlinePlayer.getUniqueId(), offlinePlayer.getName());

        long coins = profile.getCoins();
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");

        return switch (params.toLowerCase()) {
            case "", "amount", "balance", "raw", "value" -> String.valueOf(coins);
            case "formatted", "pretty" -> formatWithSpaces(coins) + " " + currency;
            case "commas" -> String.format("%,d", coins);
            case "short", "compact" -> formatCompact(coins);
            case "symbol", "currency" -> currency;
            default -> String.valueOf(coins);
        };
    }

    public static String formatWithSpaces(long amount) {
        return String.format("%,d", amount).replace(',', ' ').replace('\u00A0', ' ');
    }

    public static String formatCompact(long amount) {
        if (amount >= 1_000_000_000L) {
            return String.format("%.1fB", amount / 1_000_000_000.0).replace(',', '.');
        }
        if (amount >= 1_000_000L) {
            return String.format("%.1fM", amount / 1_000_000.0).replace(',', '.');
        }
        if (amount >= 1_000L) {
            return String.format("%.1fK", amount / 1_000.0).replace(',', '.');
        }
        return String.valueOf(amount);
    }
}
