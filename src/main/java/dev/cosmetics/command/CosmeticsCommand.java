package dev.cosmetics.command;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.PlayerCosmeticProfile;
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

public class CosmeticsCommand implements CommandExecutor, TabCompleter {

    private final CosmeticsPlugin plugin;

    public CosmeticsCommand(CosmeticsPlugin plugin) {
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

        // Быстрые алиасы /wings или /cloaks сразу открывают нужный раздел
        String lowerLabel = label.toLowerCase();
        if (args.length == 0) {
            if (lowerLabel.equals("wings")) {
                plugin.getGuiManager().openCategoryMenu(player, CosmeticCategory.WINGS, 0);
                return true;
            }
            if (lowerLabel.equals("cloaks")) {
                plugin.getGuiManager().openCategoryMenu(player, CosmeticCategory.CLOAKS, 0);
                return true;
            }
            if (lowerLabel.equals("pets")) {
                plugin.getGuiManager().openCategoryMenu(player, CosmeticCategory.PETS, 0);
                return true;
            }
            if (lowerLabel.equals("titles")) {
                plugin.getGuiManager().openCategoryMenu(player, CosmeticCategory.TITLES, 0);
                return true;
            }
            plugin.getGuiManager().openMainMenu(player);
            return true;
        }

        String sub = args[0].toLowerCase();
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);

        switch (sub) {
            case "clear", "unequip", "off" -> {
                profile.clearAll();
                plugin.getArmorManager().clearCosmeticArmor(player);
                plugin.getPetManager().despawnPet(player.getUniqueId());
                plugin.getTitleManager().updatePlayer(player);
                plugin.getProfileManager().saveProfile(profile);
                ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.cleared-all", ""));
            }
            case "toggle", "pause" -> {
                profile.setPaused(!profile.isPaused());
                plugin.getProfileManager().saveProfile(profile);
                ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString(
                        profile.isPaused() ? "messages.toggled-pause-on" : "messages.toggled-pause-off", ""));
            }
            case "selfview", "self" -> {
                profile.setSelfView(!profile.isSelfView());
                plugin.getProfileManager().saveProfile(profile);
                ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString(
                        profile.isSelfView() ? "messages.toggled-self-on" : "messages.toggled-self-off", ""));
            }
            case "others", "fps" -> {
                profile.setSeeOthers(!profile.isSeeOthers());
                plugin.getProfileManager().saveProfile(profile);
                ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString(
                        profile.isSeeOthers() ? "messages.toggled-others-on" : "messages.toggled-others-off", ""));
            }
            case "active", "loadout" -> plugin.getGuiManager().openActiveLoadoutMenu(player);
            default -> {
                CosmeticCategory cat = CosmeticCategory.fromString(sub);
                if (cat != null) {
                    plugin.getGuiManager().openCategoryMenu(player, cat, 0);
                } else {
                    plugin.getGuiManager().openMainMenu(player);
                }
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(Arrays.asList("clear", "toggle", "selfview", "others", "active"));
            for (CosmeticCategory cat : CosmeticCategory.values()) {
                options.add(cat.getKey());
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
