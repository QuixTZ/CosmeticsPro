package dev.cosmetics.command;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CoinsCommand implements CommandExecutor, TabCompleter {

    private final CosmeticsPlugin plugin;

    public CoinsCommand(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        String prefix = plugin.getCoinsPrefix();

        // /coins — посмотреть свой баланс
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                ColorUtil.send(sender, prefix, "&eИспользование из консоли: &f/coins <give|take|set|reset|balance> <игрок> [сумма]");
                return true;
            }
            PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
            String formatted = ColorUtil.formatWithSpaces(profile.getCoins());
            ColorUtil.send(player, prefix, "&7Ваш баланс: &#FFD980&l" + formatted + " " + currency);
            return true;
        }

        String sub = args[0].toLowerCase();

        // /coins pay <игрок> <сумма> (если включена передача между игроками)
        if (sub.equals("pay") || sub.equals("send")) {
            if (!(sender instanceof Player player)) {
                ColorUtil.send(sender, prefix, plugin.getConfig().getString("messages.only-players", ""));
                return true;
            }
            if (!plugin.getConfig().getBoolean("coins.allow-pay", true)) {
                ColorUtil.send(player, prefix, "&cПередача монет между игроками отключена.");
                return true;
            }
            if (args.length < 3) {
                ColorUtil.send(player, prefix, "&cИспользование: &e/coins pay <игрок> <сумма>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null || !target.isOnline()) {
                ColorUtil.send(player, prefix, plugin.getConfig().getString("messages.player-not-found", ""));
                return true;
            }
            if (target.getUniqueId().equals(player.getUniqueId())) {
                ColorUtil.send(player, prefix, "&cНельзя перевести монеты самому себе!");
                return true;
            }
            long amount = parsePositiveAmount(args[2]);
            if (amount <= 0) {
                ColorUtil.send(player, prefix, "&cВведите корректную положительную сумму!");
                return true;
            }
            PlayerCosmeticProfile senderProf = plugin.getProfileManager().getOrCreate(player);
            if (!senderProf.withdrawCoins(amount)) {
                ColorUtil.send(player, prefix, "&cНедостаточно монет! Ваш баланс: &#FFD980"
                        + ColorUtil.formatWithSpaces(senderProf.getCoins()) + " " + currency);
                return true;
            }
            PlayerCosmeticProfile targetProf = plugin.getProfileManager().getOrCreate(target);
            targetProf.addCoins(amount);
            plugin.getProfileManager().saveProfile(senderProf);
            plugin.getProfileManager().saveProfile(targetProf);

            String amtStr = ColorUtil.formatWithSpaces(amount) + " " + currency;
            ColorUtil.send(player, prefix, "&aВы перевели &#FFD980" + amtStr + " &aигроку &f" + target.getName() + "&a!");
            ColorUtil.send(target, prefix, "&aВы получили &#FFD980" + amtStr + " &aот игрока &f" + player.getName() + "&a!");
            return true;
        }

        // Админские подкоманды: /coins <give|add|take|remove|set|reset> <игрок> [сумма]
        if (sub.equals("give") || sub.equals("add") || sub.equals("take") || sub.equals("remove")
                || sub.equals("set") || sub.equals("reset")) {
            if (!sender.hasPermission("cosmetics.admin") && !sender.hasPermission("coins.admin")) {
                ColorUtil.send(sender, prefix, plugin.getConfig().getString("messages.no-permission", ""));
                return true;
            }
            if (args.length < 2) {
                ColorUtil.send(sender, prefix, "&cИспользование: &e/coins " + sub + " <игрок>" + (sub.equals("reset") ? "" : " <сумма>"));
                return true;
            }
            OfflinePlayer target = resolveOfflinePlayer(args[1]);
            if (target == null) {
                ColorUtil.send(sender, prefix, plugin.getConfig().getString("messages.player-not-found", ""));
                return true;
            }
            PlayerCosmeticProfile prof = target.getPlayer() != null
                    ? plugin.getProfileManager().getOrCreate(target.getPlayer())
                    : plugin.getProfileManager().getOrCreate(target.getUniqueId(), target.getName());
            String tName = target.getName() != null ? target.getName() : args[1];

            if (sub.equals("reset")) {
                long start = plugin.getConfig().getLong("coins.starting-balance", 0L);
                prof.setCoins(start);
                plugin.getProfileManager().saveProfile(prof);
                ColorUtil.send(sender, prefix, "&eБаланс игрока &f" + tName + " &eсброшен до &#FFD980"
                        + ColorUtil.formatWithSpaces(start) + " " + currency);
                return true;
            }

            if (args.length < 3) {
                ColorUtil.send(sender, prefix, "&cУкажите сумму: &e/coins " + sub + " " + tName + " <сумма>");
                return true;
            }
            long amount = parseNonNegativeAmount(args[2]);
            if (amount < 0 || ((sub.equals("give") || sub.equals("add") || sub.equals("take") || sub.equals("remove")) && amount == 0)) {
                ColorUtil.send(sender, prefix, "&cВведите корректное число монет!");
                return true;
            }

            switch (sub) {
                case "give", "add" -> {
                    prof.addCoins(amount);
                    plugin.getProfileManager().saveProfile(prof);
                    ColorUtil.send(sender, prefix, "&aНачислено &#FFD980+" + ColorUtil.formatWithSpaces(amount)
                            + " " + currency + " &aигроку &f" + tName + " &8(Баланс: &#FFD980"
                            + ColorUtil.formatWithSpaces(prof.getCoins()) + " " + currency + "&8)");
                    if (target.getPlayer() != null) {
                        ColorUtil.send(target.getPlayer(), prefix, "&aВам начислено &#FFD980+"
                                + ColorUtil.formatWithSpaces(amount) + " " + currency + "&a!");
                    }
                }
                case "take", "remove" -> {
                    prof.setCoins(Math.max(0L, prof.getCoins() - amount));
                    plugin.getProfileManager().saveProfile(prof);
                    ColorUtil.send(sender, prefix, "&eСписано &#FFD980-" + ColorUtil.formatWithSpaces(amount)
                            + " " + currency + " &eу игрока &f" + tName + " &8(Баланс: &#FFD980"
                            + ColorUtil.formatWithSpaces(prof.getCoins()) + " " + currency + "&8)");
                }
                case "set" -> {
                    prof.setCoins(amount);
                    plugin.getProfileManager().saveProfile(prof);
                    ColorUtil.send(sender, prefix, "&aБаланс игрока &f" + tName + " &aустановлен на &#FFD980"
                            + ColorUtil.formatWithSpaces(prof.getCoins()) + " " + currency);
                }
            }
            return true;
        }

        // /coins balance <игрок> или /coins <ник>
        String targetName = (sub.equals("balance") || sub.equals("bal")) && args.length >= 2 ? args[1] : args[0];
        OfflinePlayer target = resolveOfflinePlayer(targetName);
        if (target == null) {
            ColorUtil.send(sender, prefix, plugin.getConfig().getString("messages.player-not-found", ""));
            return true;
        }
        PlayerCosmeticProfile prof = target.getPlayer() != null
                ? plugin.getProfileManager().getOrCreate(target.getPlayer())
                : plugin.getProfileManager().getOrCreate(target.getUniqueId(), target.getName());
        ColorUtil.send(sender, prefix, "&7Баланс &f" + (target.getName() != null ? target.getName() : targetName)
                + "&7: &#FFD980&l" + ColorUtil.formatWithSpaces(prof.getCoins()) + " " + currency);
        return true;
    }

    private OfflinePlayer resolveOfflinePlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        for (OfflinePlayer off : Bukkit.getOfflinePlayers()) {
            if (off.getName() != null && off.getName().equalsIgnoreCase(name)) {
                return off;
            }
        }
        return null;
    }

    private long parsePositiveAmount(String raw) {
        try {
            long val = Long.parseLong(raw);
            return val > 0 ? val : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private long parseNonNegativeAmount(String raw) {
        try {
            long val = Long.parseLong(raw);
            return val >= 0 ? val : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean isAdmin = sender.hasPermission("cosmetics.admin") || sender.hasPermission("coins.admin");
        if (args.length == 1) {
            List<String> opts = new ArrayList<>();
            opts.add("pay");
            opts.add("balance");
            if (isAdmin) {
                opts.addAll(Arrays.asList("give", "take", "set", "reset"));
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                opts.add(p.getName());
            }
            return filter(opts, args[0]);
        }
        if (args.length == 2) {
            List<String> players = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                players.add(p.getName());
            }
            return filter(players, args[1]);
        }
        if (args.length == 3 && Arrays.asList("pay", "give", "add", "take", "remove", "set").contains(args[0].toLowerCase())) {
            return filter(Arrays.asList("100", "500", "1000", "5000", "10000"), args[2]);
        }
        return Collections.emptyList();
    }

    private List<String> filter(List<String> source, String prefix) {
        String low = prefix.toLowerCase();
        List<String> out = new ArrayList<>();
        for (String s : source) {
            if (s.toLowerCase().startsWith(low)) {
                out.add(s);
            }
        }
        return out;
    }
}
