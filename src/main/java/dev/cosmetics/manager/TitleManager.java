package dev.cosmetics.manager;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Автономный менеджер титулов-суффиксов для Tab без зависимости от сторонних плагинов:
 * - Режим TAB_ONLY (по умолчанию): устанавливает player.setPlayerListName(ник + суффикс) с сохранением
 *   префикса команды scoreboard (если он есть), не мешая никаким сайдбарам.
 * - Режим SCOREBOARD_TEAM: устанавливает суффикс через Team на главном scoreboard (видно и в Tab, и над головой).
 * - Поддерживает статические HEX-цвета, градиенты и плавно анимируемые <anim:...> / <rainbow> титулы.
 */
public class TitleManager {

    private static final String TEAM_PREFIX = "cos_t_";

    private final CosmeticsPlugin plugin;
    private final Map<UUID, String> lastAppliedListNames = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastAppliedTeamSuffixes = new ConcurrentHashMap<>();
    private BukkitTask titleTask;
    private long tickCounter = 0;

    public TitleManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
        cleanupOrphanTeams();
        startTicker();
    }

    public void startTicker() {
        if (titleTask != null) {
            titleTask.cancel();
            titleTask = null;
        }
        titleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllPlayers, 4L, 4L);
    }

    public void shutdown() {
        if (titleTask != null) {
            titleTask.cancel();
            titleTask = null;
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            clearPlayerTitle(online);
        }
        lastAppliedListNames.clear();
        lastAppliedTeamSuffixes.clear();
        cleanupOrphanTeams();
    }

    public void cleanupOrphanTeams() {
        ScoreboardManager mgr = Bukkit.getScoreboardManager();
        if (mgr == null) return;
        Scoreboard main = mgr.getMainScoreboard();
        for (Team team : main.getTeams()) {
            if (team.getName().startsWith(TEAM_PREFIX)) {
                try {
                    team.unregister();
                } catch (IllegalStateException ignored) {
                }
            }
        }
    }

    public void handlePlayerQuit(Player player) {
        if (player == null) return;
        clearPlayerTitle(player);
        lastAppliedListNames.remove(player.getUniqueId());
        lastAppliedTeamSuffixes.remove(player.getUniqueId());
    }

    public void updateAllOnline() {
        double phase = getCurrentPhase();
        for (Player online : Bukkit.getOnlinePlayers()) {
            updatePlayer(online, phase);
        }
    }

    public void updatePlayer(Player player) {
        updatePlayer(player, getCurrentPhase());
    }

    public void sendPreview(Player player, CosmeticItem item) {
        if (player == null || item == null) return;
        String renderedSuffix = formatTitleSuffix(item, getCurrentPhase());
        String previewLine = player.getName() + renderedSuffix;
        ColorUtil.send(player, plugin.getPrefix(), "&#FFE066👁 Предпросмотр в Tab: &f" + previewLine);
        ColorUtil.sendActionBar(player, "&7Tab: &f" + previewLine);
    }

    public String formatTitleSuffix(CosmeticItem item, double phase) {
        if (item == null) return "";
        String raw = item.getTitleSuffix();
        if (raw == null || raw.isBlank()) {
            raw = "&8[" + item.getDisplayName() + "&8]";
        }
        String tabFormat = plugin.getConfig().getString("titles.tab-format", " %title%");
        return ColorUtil.colorAnimated(tabFormat.replace("%title%", raw), phase);
    }

    private double getCurrentPhase() {
        return (tickCounter * 4L) * 0.08;
    }

    private void tickAllPlayers() {
        tickCounter++;
        double phase = getCurrentPhase();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.isValid()) continue;
            updatePlayer(online, phase);
        }
    }

    private void updatePlayer(Player player, double phase) {
        if (player == null || !player.isOnline()) return;

        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        boolean hideOnPause = plugin.getConfig().getBoolean("titles.hide-when-paused", false);
        if (hideOnPause && profile.isPaused()) {
            clearPlayerTitle(player);
            return;
        }

        String titleId = profile.getEquippedId(CosmeticCategory.TITLES);
        CosmeticItem item = titleId != null ? plugin.getCosmeticManager().getById(titleId) : null;
        if (item == null || item.getCategory() != CosmeticCategory.TITLES) {
            clearPlayerTitle(player);
            return;
        }

        String renderedSuffix = formatTitleSuffix(item, phase);
        String mode = plugin.getConfig().getString("titles.mode", "TAB_ONLY");

        if ("SCOREBOARD_TEAM".equalsIgnoreCase(mode)) {
            clearTabListNameOnly(player);
            applyScoreboardTeamSuffix(player, renderedSuffix);
        } else {
            clearScoreboardTeamOnly(player);
            applyTabListName(player, renderedSuffix);
        }
    }

    private void applyTabListName(Player player, String renderedSuffix) {
        UUID uuid = player.getUniqueId();
        String base = buildBasePlayerName(player);
        String targetListName = base + renderedSuffix;

        String prevApplied = lastAppliedListNames.get(uuid);
        String currentListName = player.getPlayerListName();
        if (targetListName.equals(prevApplied) && targetListName.equals(currentListName)) {
            return;
        }
        lastAppliedListNames.put(uuid, targetListName);
        player.setPlayerListName(targetListName);
    }

    private String buildBasePlayerName(Player player) {
        if (!plugin.getConfig().getBoolean("titles.preserve-team-prefix", true)) {
            return player.getName();
        }
        Team team = findNonTitleTeam(player);
        if (team == null) {
            return player.getName();
        }
        String prefix = team.getPrefix();
        String colorStr = "";
        try {
            ChatColor col = team.getColor();
            if (col != null && col != ChatColor.RESET) {
                colorStr = col.toString();
            }
        } catch (IllegalStateException ignored) {
        }
        return (prefix != null ? prefix : "") + colorStr + player.getName();
    }

    private Team findNonTitleTeam(Player player) {
        Scoreboard sb = player.getScoreboard();
        Team t = sb.getEntryTeam(player.getName());
        if (t != null && !t.getName().startsWith(TEAM_PREFIX)) {
            return t;
        }
        ScoreboardManager mgr = Bukkit.getScoreboardManager();
        if (mgr != null) {
            Team mainTeam = mgr.getMainScoreboard().getEntryTeam(player.getName());
            if (mainTeam != null && !mainTeam.getName().startsWith(TEAM_PREFIX)) {
                return mainTeam;
            }
        }
        return null;
    }

    private void applyScoreboardTeamSuffix(Player player, String renderedSuffix) {
        ScoreboardManager mgr = Bukkit.getScoreboardManager();
        if (mgr == null) return;
        Scoreboard main = mgr.getMainScoreboard();
        String teamName = getTeamName(player.getUniqueId());

        Team team = main.getTeam(teamName);
        if (team == null) {
            team = main.registerNewTeam(teamName);
        }
        if (!team.hasEntry(player.getName())) {
            team.addEntry(player.getName());
        }
        String prev = lastAppliedTeamSuffixes.get(player.getUniqueId());
        if (!renderedSuffix.equals(prev)) {
            team.setSuffix(renderedSuffix);
            lastAppliedTeamSuffixes.put(player.getUniqueId(), renderedSuffix);
        }
    }

    private void clearPlayerTitle(Player player) {
        clearTabListNameOnly(player);
        clearScoreboardTeamOnly(player);
    }

    private void clearTabListNameOnly(Player player) {
        if (lastAppliedListNames.remove(player.getUniqueId()) != null) {
            player.setPlayerListName(null);
        }
    }

    private void clearScoreboardTeamOnly(Player player) {
        lastAppliedTeamSuffixes.remove(player.getUniqueId());
        ScoreboardManager mgr = Bukkit.getScoreboardManager();
        if (mgr == null) return;
        Scoreboard main = mgr.getMainScoreboard();
        Team team = main.getTeam(getTeamName(player.getUniqueId()));
        if (team != null) {
            if (team.hasEntry(player.getName())) {
                team.removeEntry(player.getName());
            }
            if (team.getEntries().isEmpty()) {
                try {
                    team.unregister();
                } catch (IllegalStateException ignored) {
                }
            }
        }
    }

    private String getTeamName(UUID uuid) {
        return TEAM_PREFIX + uuid.toString().replace("-", "").substring(0, 10);
    }
}
