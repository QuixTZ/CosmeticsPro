package dev.cosmetics.command;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCase;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CasesCommand implements CommandExecutor, TabCompleter {

    private final CosmeticsPlugin plugin;

    public CasesCommand(CosmeticsPlugin plugin) {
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
            if (player.hasPermission("cosmetics.admin")) {
                plugin.getCaseGuiManager().openAdminListMenu(player, 0);
            } else {
                List<CosmeticCase> all = new ArrayList<>(plugin.getCaseManager().getAllCases());
                if (all.isEmpty()) {
                    ColorUtil.send(player, plugin.getPrefix(), "&7На сервере пока нет доступных кейсов.");
                } else {
                    plugin.getCaseGuiManager().openCaseMenu(player, all.get(0), null, 0);
                }
            }
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "admin", "edit", "menu" -> {
                if (!player.hasPermission("cosmetics.admin")) {
                    ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                if (args.length >= 2) {
                    CosmeticCase cCase = plugin.getCaseManager().getById(args[1]);
                    if (cCase == null) {
                        ColorUtil.send(player, plugin.getPrefix(), "&cКейс &f" + args[1] + " &cне найден!");
                        return true;
                    }
                    plugin.getCaseGuiManager().openAdminEditMenu(player, cCase);
                } else {
                    plugin.getCaseGuiManager().openAdminListMenu(player, 0);
                }
            }
            case "create" -> {
                if (!player.hasPermission("cosmetics.admin")) {
                    ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                if (args.length < 2) {
                    plugin.getCaseGuiManager().openAdminListMenu(player, 0);
                    return true;
                }
                CosmeticCase created = plugin.getCaseManager().createCase(args[1]);
                if (created == null) {
                    ColorUtil.send(player, plugin.getPrefix(), "&cКейс с таким ID уже существует!");
                    return true;
                }
                ColorUtil.send(player, plugin.getPrefix(), "&aКейс &f" + created.getId() + " &aсоздан!");
                plugin.getCaseGuiManager().openAdminEditMenu(player, created);
            }
            case "wand", "stick", "tool" -> {
                if (!player.hasPermission("cosmetics.admin")) {
                    ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                String caseId = args.length >= 2 ? args[1] : null;
                plugin.getCaseGuiManager().giveAdminWand(player, caseId);
            }
            case "bind", "setchest" -> {
                if (!player.hasPermission("cosmetics.admin")) {
                    ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                if (args.length < 2) {
                    ColorUtil.send(player, plugin.getPrefix(), "&cИспользование: &e/coscases bind <id_кейса>");
                    return true;
                }
                CosmeticCase cCase = plugin.getCaseManager().getById(args[1]);
                if (cCase == null) {
                    ColorUtil.send(player, plugin.getPrefix(), "&cКейс &f" + args[1] + " &cне найден!");
                    return true;
                }
                Block target = player.getTargetBlockExact(6);
                if (target == null || target.getType().isAir()) {
                    ColorUtil.send(player, plugin.getPrefix(), "&cНаведите прицел на сундук (или любой блок) в радиусе 6 блоков!");
                    return true;
                }
                plugin.getCaseManager().bindBlock(cCase, target);
                ColorUtil.send(player, plugin.getPrefix(), "&aБлок &f" + target.getType().name()
                        + " &aпривязан к кейсу " + cCase.getDisplayName() + "&a!");
            }
            case "unbind", "removechest" -> {
                if (!player.hasPermission("cosmetics.admin")) {
                    ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.no-permission", ""));
                    return true;
                }
                Block target = player.getTargetBlockExact(6);
                if (target == null || target.getType().isAir()) {
                    ColorUtil.send(player, plugin.getPrefix(), "&cНаведите прицел на привязанный блок в радиусе 6 блоков!");
                    return true;
                }
                if (plugin.getCaseManager().unbindBlock(target)) {
                    ColorUtil.send(player, plugin.getPrefix(), "&eБлок отвязан от кейса!");
                } else {
                    ColorUtil.send(player, plugin.getPrefix(), "&cЭтот блок не привязан ни к одному кейсу.");
                }
            }
            default -> {
                CosmeticCase cCase = plugin.getCaseManager().getById(sub);
                if (cCase != null) {
                    plugin.getCaseGuiManager().openCaseMenu(player, cCase, null, 0);
                } else if (player.hasPermission("cosmetics.admin")) {
                    plugin.getCaseGuiManager().openAdminListMenu(player, 0);
                } else {
                    ColorUtil.send(player, plugin.getPrefix(), "&cКейс &f" + sub + " &cне найден!");
                }
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean isAdmin = sender.hasPermission("cosmetics.admin");
        if (args.length == 1) {
            List<String> opts = new ArrayList<>();
            if (isAdmin) {
                opts.addAll(Arrays.asList("admin", "wand", "create", "bind", "unbind"));
            }
            for (CosmeticCase c : plugin.getCaseManager().getAllCases()) {
                opts.add(c.getId());
            }
            return filter(opts, args[0]);
        }
        if (args.length == 2 && isAdmin) {
            String sub = args[0].toLowerCase();
            if (sub.equals("admin") || sub.equals("edit") || sub.equals("bind") || sub.equals("setchest") || sub.equals("wand")) {
                List<String> ids = new ArrayList<>();
                for (CosmeticCase c : plugin.getCaseManager().getAllCases()) {
                    ids.add(c.getId());
                }
                return filter(ids, args[1]);
            }
        }
        return Collections.emptyList();
    }

    private List<String> filter(List<String> src, String prefix) {
        String low = prefix.toLowerCase();
        List<String> out = new ArrayList<>();
        for (String s : src) {
            if (s.toLowerCase().startsWith(low)) {
                out.add(s);
            }
        }
        return out;
    }
}
