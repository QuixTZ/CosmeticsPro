package dev.cosmetics.command;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CosmeticsAdminCommand implements CommandExecutor, TabCompleter {

    private final CosmeticsPlugin plugin;

    public CosmeticsAdminCommand(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("cosmetics.admin")) {
            ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.no-permission", ""));
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "reload" -> {
                plugin.reloadAllConfigs();
                ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.reloaded", ""));
            }
            case "list", "perms" -> {
                ColorUtil.send(sender, plugin.getPrefix(), "&#F4A7B9&lСписок всей косметики и прав &8(&f"
                        + plugin.getCosmeticManager().getAllCosmetics().size() + "&8):");
                for (CosmeticCategory cat : CosmeticCategory.values()) {
                    sender.sendMessage(ColorUtil.color(" &8▪ " + cat.getColoredTitle() + " &8(Все: &7" + cat.getWildcardPermission() + "&8)"));
                    for (CosmeticItem item : plugin.getCosmeticManager().getByCategory(cat)) {
                        sender.sendMessage(ColorUtil.color("   &7- &f" + item.getId() + " &8» " + item.getDisplayName()
                                + " &8| &e" + item.getPermission() + " &8(" + item.getObtainType().name() + ")"));
                    }
                }
            }
            case "info" -> {
                if (args.length < 2) {
                    ColorUtil.send(sender, plugin.getPrefix(), "&cИспользование: &e/ca info <игрок>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.player-not-found", ""));
                    return true;
                }
                PlayerCosmeticProfile prof = plugin.getProfileManager().getOrCreate(target);
                int unlocked = plugin.getCosmeticManager().countTotalUnlocked(target);
                ColorUtil.send(sender, plugin.getPrefix(), "&#F4A7B9&lКосметика игрока &f" + target.getName()
                        + " &8(&7Открыто: &a" + unlocked + "/" + plugin.getCosmeticManager().getAllCosmetics().size() + "&8):");
                for (CosmeticCategory cat : CosmeticCategory.values()) {
                    String eq = prof.getEquippedId(cat);
                    CosmeticItem item = eq != null ? plugin.getCosmeticManager().getById(eq) : null;
                    sender.sendMessage(ColorUtil.color(" &8• &7" + cat.getPlainTitle() + ": "
                            + (item != null ? item.getDisplayName() + " &8(" + item.getId() + ")" : "&8Пусто")));
                }
            }
            case "equip" -> {
                if (args.length < 3) {
                    ColorUtil.send(sender, plugin.getPrefix(), "&cИспользование: &e/ca equip <игрок> <id_косметики>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.player-not-found", ""));
                    return true;
                }
                CosmeticItem item = plugin.getCosmeticManager().getById(args[2]);
                if (item == null) {
                    ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.cosmetic-not-found", "")
                            .replace("%id%", args[2]));
                    return true;
                }
                if (!plugin.getCosmeticManager().hasAccess(target, item)) {
                    ColorUtil.send(sender, plugin.getPrefix(), "&eПодсказка: у &f" + target.getName()
                            + " &eнет права &f" + item.getPermission() + "&e! Выдайте его через LuckPerms: &a/lp user "
                            + target.getName() + " permission set " + item.getPermission() + " true");
                    return true;
                }
                PlayerCosmeticProfile prof = plugin.getProfileManager().getOrCreate(target);
                prof.setEquipped(item.getCategory(), item.getId());
                if (item.getCategory() == CosmeticCategory.ARMOR) {
                    plugin.getArmorManager().applyArmor(target, item);
                } else if (item.getCategory() == CosmeticCategory.PETS) {
                    plugin.getPetManager().despawnPet(target.getUniqueId());
                } else if (item.getCategory() == CosmeticCategory.TITLES) {
                    plugin.getTitleManager().updatePlayer(target);
                }
                plugin.getProfileManager().saveProfile(prof);
                ColorUtil.send(sender, plugin.getPrefix(), "&aИгроку &f" + target.getName() + " &aустановлена косметика " + item.getDisplayName());
            }
            case "clear" -> {
                if (args.length < 2) {
                    ColorUtil.send(sender, plugin.getPrefix(), "&cИспользование: &e/ca clear <игрок>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.player-not-found", ""));
                    return true;
                }
                PlayerCosmeticProfile prof = plugin.getProfileManager().getOrCreate(target);
                prof.clearAll();
                plugin.getArmorManager().clearCosmeticArmor(target);
                plugin.getPetManager().despawnPet(target.getUniqueId());
                plugin.getTitleManager().updatePlayer(target);
                plugin.getProfileManager().saveProfile(prof);
                ColorUtil.send(sender, plugin.getPrefix(), "&eВся активная косметика игрока &f" + target.getName() + " &eснята.");
            }
            case "preview" -> {
                if (!(sender instanceof Player adminPlayer) || args.length < 2) {
                    ColorUtil.send(sender, plugin.getPrefix(), "&cИспользование (в игре): &e/ca preview <id_косметики>");
                    return true;
                }
                CosmeticItem item = plugin.getCosmeticManager().getById(args[1]);
                if (item == null) {
                    ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.cosmetic-not-found", "")
                            .replace("%id%", args[1]));
                    return true;
                }
                plugin.getParticleRenderer().startPreview(adminPlayer, item);
                ColorUtil.send(sender, plugin.getPrefix(), "&aЗапущен тест эффекта " + item.getDisplayName());
            }
            case "cases", "case" -> {
                if (!(sender instanceof Player adminPlayer)) {
                    ColorUtil.send(sender, plugin.getPrefix(), plugin.getConfig().getString("messages.only-players", ""));
                    return true;
                }
                plugin.getCaseGuiManager().openAdminListMenu(adminPlayer, 0);
            }
            default -> sendHelp(sender);
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        ColorUtil.send(sender, plugin.getPrefix(), "&#F4A7B9&lCosmeticsPro Admin &8— &7Команды:");
        sender.sendMessage(ColorUtil.color(" &e/ca reload &8— &7Перезагрузить config.yml и cosmetics.yml"));
        sender.sendMessage(ColorUtil.color(" &e/ca list &8— &7Показать все ID косметики и их права (permissions)"));
        sender.sendMessage(ColorUtil.color(" &e/ca info <игрок> &8— &7Проверить открытые и активные слоты игрока"));
        sender.sendMessage(ColorUtil.color(" &e/ca equip <игрок> <id> &8— &7Надеть доступную косметику игроку"));
        sender.sendMessage(ColorUtil.color(" &e/ca clear <игрок> &8— &7Снять всю косметику с игрока"));
        sender.sendMessage(ColorUtil.color(" &e/ca preview <id> &8— &7Протестировать любой эффект на себе"));
        sender.sendMessage(ColorUtil.color(" &e/ca cases &8— &7Открыть меню создания и настройки кейсов"));
        sender.sendMessage(ColorUtil.color(" &8💡 Выдача косметики через LuckPerms: &f/lp user <ник> permission set <право> true"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("cosmetics.admin")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return filterPrefix(Arrays.asList("reload", "list", "info", "equip", "clear", "preview", "cases"), args[0]);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (sub.equals("info") || sub.equals("equip") || sub.equals("clear")) {
                List<String> players = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    players.add(p.getName());
                }
                return filterPrefix(players, args[1]);
            }
            if (sub.equals("preview")) {
                List<String> ids = new ArrayList<>();
                for (CosmeticItem item : plugin.getCosmeticManager().getAllCosmetics()) {
                    ids.add(item.getId());
                }
                return filterPrefix(ids, args[1]);
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("equip")) {
            List<String> ids = new ArrayList<>();
            for (CosmeticItem item : plugin.getCosmeticManager().getAllCosmetics()) {
                ids.add(item.getId());
            }
            return filterPrefix(ids, args[2]);
        }
        return Collections.emptyList();
    }

    private List<String> filterPrefix(List<String> list, String prefix) {
        String low = prefix.toLowerCase();
        List<String> res = new ArrayList<>();
        for (String s : list) {
            if (s.toLowerCase().startsWith(low)) {
                res.add(s);
            }
        }
        return res;
    }
}
