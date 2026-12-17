package dev.cosmetics.command;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticRarity;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CosMarketCommand implements CommandExecutor, TabCompleter {

    private final CosmeticsPlugin plugin;

    public CosMarketCommand(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.only-players", ""));
            return true;
        }
        if (!player.hasPermission("cosmetics.use")) {
            ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.no-permission", ""));
            return true;
        }

        if (args.length == 0) {
            plugin.getGuiManager().openMarketHub(player);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "all", "showcase", "витрина" -> plugin.getGuiManager().openMarketShowcase(player, null, null, 0);
            case "categories", "category", "cat", "категории" -> plugin.getGuiManager().openMarketCategoriesMenu(player);
            case "rarities", "rarity", "редкости" -> plugin.getGuiManager().openMarketRaritiesMenu(player);
            default -> {
                CosmeticCategory cat = CosmeticCategory.fromString(sub);
                if (cat != null) {
                    plugin.getGuiManager().openMarketShowcase(player, cat, null, 0);
                    return true;
                }
                CosmeticRarity rarity = CosmeticRarity.fromStringOrNull(sub);
                if (rarity != null) {
                    plugin.getGuiManager().openMarketShowcase(player, null, rarity, 0);
                    return true;
                }
                plugin.getGuiManager().openMarketHub(player);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(Arrays.asList("all", "categories", "rarities"));
            for (CosmeticCategory cat : CosmeticCategory.values()) {
                options.add(cat.getKey());
            }
            for (CosmeticRarity rarity : CosmeticRarity.values()) {
                options.add(rarity.name().toLowerCase());
            }
            String pref = args[0].toLowerCase();
            List<String> matches = new ArrayList<>();
            for (String opt : options) {
                if (opt.startsWith(pref)) {
                    matches.add(opt);
                }
            }
            return matches;
        }
        return Collections.emptyList();
    }
}
