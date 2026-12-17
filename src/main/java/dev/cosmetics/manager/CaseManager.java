package dev.cosmetics.manager;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CaseAnimationType;
import dev.cosmetics.model.CaseIdleEffect;
import dev.cosmetics.model.CosmeticCase;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.CosmeticRarity;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Lidded;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CaseManager {

    private static final String TAG_HOLO = "cosmetics_pro_case_holo";
    private static final String TAG_ANIM = "cosmetics_pro_case_anim";
    private static final String TAG_IDLE = "cosmetics_pro_case_idle";

    private record ExclusionZone(Location center, UUID ownerUuid, double radius) {}

    private static class MysteryBoxSession {
        final UUID ownerUuid;
        final List<Interaction> hitboxes = new ArrayList<>();
        volatile int chosenIndex = -1;
        volatile boolean readyForPick = false;

        MysteryBoxSession(UUID ownerUuid) {
            this.ownerUuid = ownerUuid;
        }
    }

    private final CosmeticsPlugin plugin;
    private final Map<String, CosmeticCase> casesById = new LinkedHashMap<>();
    private final Map<String, String> locationToCaseId = new ConcurrentHashMap<>();
    private final Map<String, TextDisplay> hologramsByLoc = new ConcurrentHashMap<>();
    private final Map<String, List<BlockDisplay>> idleDisplaysByLoc = new ConcurrentHashMap<>();
    private final Set<String> animatingLocations = ConcurrentHashMap.newKeySet();
    private final Set<UUID> animatingPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Location> lockedPlayerAnchors = new ConcurrentHashMap<>();
    private final Map<String, ExclusionZone> exclusionZones = new ConcurrentHashMap<>();
    private final Map<UUID, MysteryBoxSession> mysterySessions = new ConcurrentHashMap<>();
    private final Set<BukkitTask> activeTasks = ConcurrentHashMap.newKeySet();

    private BukkitTask idleDecorTask;
    private long idleTick = 0;

    private File casesFile;
    private FileConfiguration casesConfig;

    public CaseManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
        loadCases();
    }

    public void loadCases() {
        shutdownAnimationsAndHolograms();
        casesById.clear();
        locationToCaseId.clear();

        casesFile = new File(plugin.getDataFolder(), "cases.yml");
        if (!casesFile.exists()) {
            plugin.saveResource("cases.yml", false);
        }
        casesConfig = YamlConfiguration.loadConfiguration(casesFile);

        ConfigurationSection root = casesConfig.getConfigurationSection("cases");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                ConfigurationSection sec = root.getConfigurationSection(id);
                if (sec == null) continue;

                String display = sec.getString("display", "&#FFD980&l" + id);
                Material icon = parseMaterial(sec.getString("icon"), Material.CHEST);
                long price = Math.max(0L, sec.getLong("price", 1000L));
                CaseAnimationType anim = CaseAnimationType.fromString(sec.getString("animation"));
                CaseIdleEffect idle = CaseIdleEffect.fromString(sec.getString("idle-effect"));
                double animSec = sec.getDouble("animation-seconds", 4.0);
                String colorHex = sec.getString("particle-color", "#FFD980");
                int refundPct = sec.getInt("duplicate-refund-percent", 40);

                CosmeticCase cCase = new CosmeticCase(id, display, icon, price, anim, animSec, colorHex, refundPct);
                cCase.setIdleEffect(idle);

                ConfigurationSection rewSec = sec.getConfigurationSection("rewards");
                if (rewSec != null) {
                    for (String cosmId : rewSec.getKeys(false)) {
                        double weight = rewSec.getDouble(cosmId, 0.0);
                        if (weight > 0.0) {
                            cCase.setRewardWeight(cosmId, weight);
                        }
                    }
                }

                for (String locKey : sec.getStringList("locations")) {
                    if (locKey != null && !locKey.isBlank()) {
                        cCase.getBoundLocations().add(locKey);
                        locationToCaseId.put(locKey, cCase.getId());
                    }
                }

                casesById.put(cCase.getId(), cCase);
            }
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            spawnAllHolograms();
            startIdleDecorTicker();
        }, 20L);
    }

    public void saveCases() {
        if (casesFile == null) {
            casesFile = new File(plugin.getDataFolder(), "cases.yml");
        }
        casesConfig = new YamlConfiguration();
        for (CosmeticCase cCase : casesById.values()) {
            String base = "cases." + cCase.getId();
            casesConfig.set(base + ".display", cCase.getDisplayName());
            casesConfig.set(base + ".icon", cCase.getIcon().name());
            casesConfig.set(base + ".price", cCase.getPrice());
            casesConfig.set(base + ".animation", cCase.getAnimationType().name());
            casesConfig.set(base + ".idle-effect", cCase.getIdleEffect().name());
            casesConfig.set(base + ".animation-seconds", cCase.getAnimationSeconds());
            casesConfig.set(base + ".particle-color", cCase.getParticleColorHex());
            casesConfig.set(base + ".duplicate-refund-percent", cCase.getDuplicateRefundPercent());

            casesConfig.set(base + ".rewards", null);
            for (Map.Entry<String, Double> entry : cCase.getRewardWeights().entrySet()) {
                casesConfig.set(base + ".rewards." + entry.getKey(), entry.getValue());
            }
            casesConfig.set(base + ".locations", new ArrayList<>(cCase.getBoundLocations()));
        }
        try {
            casesConfig.save(casesFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Не удалось сохранить cases.yml: " + e.getMessage());
        }
    }

    public void shutdown() {
        shutdownAnimationsAndHolograms();
        saveCases();
    }

    private void shutdownAnimationsAndHolograms() {
        if (idleDecorTask != null) {
            idleDecorTask.cancel();
            idleDecorTask = null;
        }
        for (BukkitTask task : activeTasks) {
            if (task != null) {
                task.cancel();
            }
        }
        activeTasks.clear();
        animatingLocations.clear();
        animatingPlayers.clear();
        lockedPlayerAnchors.clear();
        exclusionZones.clear();
        mysterySessions.clear();

        for (TextDisplay holo : hologramsByLoc.values()) {
            if (holo != null && !holo.isDead()) {
                holo.remove();
            }
        }
        hologramsByLoc.clear();

        for (List<BlockDisplay> list : idleDisplaysByLoc.values()) {
            for (BlockDisplay bd : list) {
                if (bd != null && !bd.isDead()) {
                    bd.remove();
                }
            }
        }
        idleDisplaysByLoc.clear();

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(Display.class)) {
                if (entity.getScoreboardTags().contains(TAG_HOLO)
                        || entity.getScoreboardTags().contains(TAG_ANIM)
                        || entity.getScoreboardTags().contains(TAG_IDLE)) {
                    entity.remove();
                }
            }
            for (Entity entity : world.getEntitiesByClass(Interaction.class)) {
                if (entity.getScoreboardTags().contains(TAG_ANIM)) {
                    entity.remove();
                }
            }
        }
    }

    // ==========================================
    //    БЛОКИРОВКА ИГРОКА, ОТТАЛКИВАНИЕ И КЛИК «?»
    // ==========================================

    public Location getLockedAnchor(UUID playerUuid) {
        return lockedPlayerAnchors.get(playerUuid);
    }

    public void handlePlayerQuit(UUID uuid) {
        lockedPlayerAnchors.remove(uuid);
        mysterySessions.remove(uuid);
        animatingPlayers.remove(uuid);
    }

    public boolean handleMysteryBoxClick(Player player, Entity clicked) {
        if (player == null || clicked == null) return false;
        if (!clicked.getScoreboardTags().contains(TAG_ANIM)) return false;

        MysteryBoxSession session = mysterySessions.get(player.getUniqueId());
        if (session == null || !session.readyForPick || session.chosenIndex >= 0) {
            return true;
        }
        for (int i = 0; i < session.hitboxes.size(); i++) {
            if (session.hitboxes.get(i).getUniqueId().equals(clicked.getUniqueId())) {
                session.chosenIndex = i;
                return true;
            }
        }
        return true;
    }

    private void pushIntrudersInZones() {
        if (exclusionZones.isEmpty()) return;
        for (ExclusionZone zone : exclusionZones.values()) {
            World w = zone.center().getWorld();
            if (w == null) continue;
            double rSq = zone.radius() * zone.radius();
            for (Player other : w.getPlayers()) {
                if (other.getUniqueId().equals(zone.ownerUuid())) continue;
                if (other.getLocation().distanceSquared(zone.center()) < rSq) {
                    Vector push = other.getLocation().toVector().subtract(zone.center().toVector());
                    push.setY(0);
                    if (push.lengthSquared() < 0.01) {
                        push = new Vector(1, 0, 0);
                    }
                    push.normalize().multiply(0.55).setY(0.18);
                    other.setVelocity(push);
                }
            }
        }
    }

    // ==========================================
    //            УПРАВЛЕНИЕ КЕЙСАМИ
    // ==========================================

    public Collection<CosmeticCase> getAllCases() {
        return Collections.unmodifiableCollection(casesById.values());
    }

    public CosmeticCase getById(String id) {
        if (id == null) return null;
        return casesById.get(id.toLowerCase());
    }

    public CosmeticCase getByBlock(Block block) {
        if (block == null) return null;
        String key = toLocationKey(block.getLocation());
        String caseId = locationToCaseId.get(key);
        return caseId != null ? casesById.get(caseId) : null;
    }

    public CosmeticCase createCase(String rawId) {
        String clean = rawId.trim().toLowerCase().replaceAll("[^a-z0-9_]", "_");
        if (clean.isEmpty()) {
            clean = "case_" + (casesById.size() + 1);
        }
        if (casesById.containsKey(clean)) {
            return null;
        }
        CosmeticCase created = new CosmeticCase(
                clean,
                "&#FFD980&l✦ Кейс " + clean,
                Material.CHEST,
                1000L,
                CaseAnimationType.ROULETTE_RISE,
                4.0,
                "#FFD980",
                40
        );
        casesById.put(clean, created);
        saveCases();
        return created;
    }

    public boolean deleteCase(String id) {
        CosmeticCase removed = casesById.remove(id.toLowerCase());
        if (removed == null) return false;
        for (String locKey : removed.getBoundLocations()) {
            locationToCaseId.remove(locKey);
            removeHologram(locKey);
            removeIdleDisplays(locKey);
        }
        saveCases();
        return true;
    }

    public boolean bindBlock(CosmeticCase cCase, Block block) {
        if (cCase == null || block == null || block.getType().isAir()) return false;
        String locKey = toLocationKey(block.getLocation());

        String prevId = locationToCaseId.put(locKey, cCase.getId());
        if (prevId != null && !prevId.equals(cCase.getId())) {
            CosmeticCase prevCase = casesById.get(prevId);
            if (prevCase != null) {
                prevCase.getBoundLocations().remove(locKey);
            }
        }
        cCase.getBoundLocations().add(locKey);
        saveCases();
        spawnOrUpdateHologram(locKey, cCase);
        spawnOrUpdateIdleDisplays(locKey, cCase);
        return true;
    }

    public boolean unbindBlock(Block block) {
        if (block == null) return false;
        String locKey = toLocationKey(block.getLocation());
        String caseId = locationToCaseId.remove(locKey);
        if (caseId == null) return false;
        CosmeticCase cCase = casesById.get(caseId);
        if (cCase != null) {
            cCase.getBoundLocations().remove(locKey);
        }
        removeHologram(locKey);
        removeIdleDisplays(locKey);
        saveCases();
        return true;
    }

    public void refreshHolograms(CosmeticCase cCase) {
        if (cCase == null) return;
        for (String locKey : cCase.getBoundLocations()) {
            if (!animatingLocations.contains(locKey)) {
                spawnOrUpdateHologram(locKey, cCase);
                spawnOrUpdateIdleDisplays(locKey, cCase);
            }
        }
    }

    private void spawnAllHolograms() {
        for (CosmeticCase cCase : casesById.values()) {
            refreshHolograms(cCase);
        }
    }

    private void spawnOrUpdateHologram(String locKey, CosmeticCase cCase) {
        removeHologram(locKey);
        Location loc = fromLocationKey(locKey);
        if (loc == null || loc.getWorld() == null) return;
        if (!loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;

        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        String text = ColorUtil.color(
                cCase.getDisplayName() + "\n"
                        + "&7Цена: &#FFD980&l" + ColorUtil.formatWithSpaces(cCase.getPrice()) + " " + currency + "\n"
                        + "&#A8E6CF▶ ПКМ — Открыть кейс"
        );

        Location holoLoc = loc.clone().add(0.5, 1.72, 0.5);
        TextDisplay display = loc.getWorld().spawn(holoLoc, TextDisplay.class, td -> {
            td.setText(text);
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(135, 15, 15, 22));
            td.setPersistent(false);
            td.addScoreboardTag(TAG_HOLO);
        });
        hologramsByLoc.put(locKey, display);
    }

    private void removeHologram(String locKey) {
        TextDisplay old = hologramsByLoc.remove(locKey);
        if (old != null && !old.isDead()) {
            old.remove();
        }
    }

    // ==========================================
    //     3D-ДЕКОР КЕЙСА НА МЕСТЕ (МИНИ-БЛОКИ + РОГА + ЛЁД)
    // ==========================================

    private void spawnOrUpdateIdleDisplays(String locKey, CosmeticCase cCase) {
        removeIdleDisplays(locKey);
        CaseIdleEffect effect = cCase.getIdleEffect();
        if (effect == null || effect == CaseIdleEffect.NONE || effect.getBlockMaterial() == Material.AIR) {
            return;
        }
        Location loc = fromLocationKey(locKey);
        if (loc == null || loc.getWorld() == null) return;
        if (!loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) return;

        int count = switch (effect) {
            case DEMON_HORNS -> 2;
            case HALLOWEEN_PUMPKINS -> 3;
            default -> 4;
        };
        float miniScale = switch (effect) {
            case HALLOWEEN_PUMPKINS -> 0.30f;
            case ICE_CRYSTALS -> 0.28f;
            default -> 0.24f;
        };

        List<BlockDisplay> list = new ArrayList<>();
        Location center = loc.clone().add(0.5, 0.85, 0.5);
        for (int i = 0; i < count; i++) {
            BlockDisplay bd = loc.getWorld().spawn(center, BlockDisplay.class, d -> {
                d.setBlock(effect.getBlockMaterial().createBlockData());
                d.setTransformation(makeCenteredBlockTransform(0f, miniScale));
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(2);
                d.setPersistent(false);
                d.addScoreboardTag(TAG_IDLE);
            });
            list.add(bd);
        }
        idleDisplaysByLoc.put(locKey, list);
    }

    private void removeIdleDisplays(String locKey) {
        List<BlockDisplay> old = idleDisplaysByLoc.remove(locKey);
        if (old != null) {
            for (BlockDisplay bd : old) {
                if (bd != null && !bd.isDead()) {
                    bd.remove();
                }
            }
        }
    }

    private void startIdleDecorTicker() {
        if (idleDecorTask != null) {
            idleDecorTask.cancel();
        }
        idleDecorTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            idleTick++;
            pushIntrudersInZones();

            double phase = idleTick * 0.12;
            for (CosmeticCase cCase : casesById.values()) {
                CaseIdleEffect effect = cCase.getIdleEffect();
                if (effect == null || effect == CaseIdleEffect.NONE) continue;

                for (String locKey : cCase.getBoundLocations()) {
                    if (animatingLocations.contains(locKey)) continue;
                    Location loc = fromLocationKey(locKey);
                    if (loc == null || loc.getWorld() == null) continue;
                    if (!loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) continue;

                    Location center = loc.clone().add(0.5, 0.75, 0.5);
                    if (!hasNearbyPlayer(center, 28.0)) continue;

                    List<BlockDisplay> displays = idleDisplaysByLoc.get(locKey);
                    if (displays == null || displays.isEmpty() || displays.get(0).isDead()) {
                        spawnOrUpdateIdleDisplays(locKey, cCase);
                        displays = idleDisplaysByLoc.get(locKey);
                    }
                    animateIdleDecor(loc.getWorld(), center, effect, displays, phase);
                }
            }
        }, 4L, 2L);
    }

    private void animateIdleDecor(World world, Location center, CaseIdleEffect effect, List<BlockDisplay> displays, double phase) {
        if (displays != null) {
            int n = displays.size();
            for (int i = 0; i < n; i++) {
                BlockDisplay bd = displays.get(i);
                if (bd == null || bd.isDead()) continue;

                double baseAng = (2.0 * Math.PI * i / n) + phase * (effect == CaseIdleEffect.FLOATING_CROWN ? 0.9 : 0.65);
                double radius = switch (effect) {
                    case FLOATING_CROWN -> 0.58;
                    case DEMON_HORNS -> 0.85;
                    default -> 0.92;
                };
                double yOff = switch (effect) {
                    case FLOATING_CROWN -> 0.68 + Math.sin(phase * 1.4 + i) * 0.08;
                    case AMETHYST_SHARDS -> 0.25 + Math.sin(phase * 1.6 + i * 1.5) * 0.35;
                    case DEMON_HORNS -> 0.35 + Math.sin(phase * 1.5 + i * Math.PI) * 0.20;
                    default -> 0.15 + Math.sin(phase * 1.2 + i * 1.4) * 0.22;
                };
                float scale = switch (effect) {
                    case HALLOWEEN_PUMPKINS -> 0.30f;
                    case ICE_CRYSTALS -> 0.28f;
                    default -> 0.24f;
                };

                Location target = center.clone().add(Math.cos(baseAng) * radius, yOff, Math.sin(baseAng) * radius);
                bd.teleport(target);
                bd.setTransformation(makeCenteredBlockTransform((float) (-baseAng * 1.5), scale));
            }
        }

        // Партиклы декора
        switch (effect) {
            case DEMON_HORNS -> {
                // Два изогнутых огненных рога по бокам кейса
                Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(239, 68, 68), 0.85f);
                Particle.DustOptions dark = new Particle.DustOptions(Color.fromRGB(127, 29, 29), 0.75f);
                for (int side = -1; side <= 1; side += 2) {
                    for (int s = 0; s <= 7; s++) {
                        double t = s / 7.0;
                        double x = center.getX() + side * (0.48 + Math.sin(t * Math.PI * 0.82) * 0.45);
                        double y = center.getY() + 0.15 + t * 0.95;
                        double z = center.getZ() + Math.sin(t * Math.PI * 0.6) * 0.18;
                        world.spawnParticle(Particle.REDSTONE, x, y, z, 1, 0, 0, 0, 0, s > 4 ? red : dark);
                    }
                }
                if (idleTick % 4 == 0) {
                    world.spawnParticle(Particle.FLAME, center.getX(), center.getY() + 0.35, center.getZ(), 1, 0.45, 0.2, 0.45, 0.01);
                }
            }
            case ICE_CRYSTALS -> {
                if (idleTick % 2 == 0) {
                    world.spawnParticle(Particle.SNOWFLAKE, center.getX(), center.getY() + 0.35, center.getZ(), 2, 0.65, 0.35, 0.65, 0.01);
                }
                if (idleTick % 4 == 0) {
                    world.spawnParticle(Particle.CLOUD, center.getX(), center.getY() - 0.15, center.getZ(), 1, 0.55, 0.05, 0.55, 0.01);
                }
            }
            case FLOATING_CROWN -> {
                if (idleTick % 3 == 0) {
                    world.spawnParticle(Particle.END_ROD, center.getX(), center.getY() + 0.75, center.getZ(), 1, 0.45, 0.15, 0.45, 0.01);
                }
            }
            case AMETHYST_SHARDS -> {
                if (idleTick % 3 == 0) {
                    world.spawnParticle(Particle.SPELL_WITCH, center.getX(), center.getY() + 0.25, center.getZ(), 2, 0.55, 0.35, 0.55, 0.02);
                }
            }
            case HALLOWEEN_PUMPKINS -> {
                if (idleTick % 2 == 0) {
                    world.spawnParticle(Particle.SOUL_FIRE_FLAME, center.getX(), center.getY() + 0.25, center.getZ(), 2, 0.65, 0.3, 0.65, 0.01);
                }
            }
            case CYBER_CUBES -> {
                if (idleTick % 2 == 0) {
                    world.spawnParticle(Particle.ELECTRIC_SPARK, center.getX(), center.getY() + 0.25, center.getZ(), 2, 0.65, 0.3, 0.65, 0.02);
                }
            }
            case SAKURA_RING -> {
                if (idleTick % 2 == 0) {
                    world.spawnParticle(Particle.CHERRY_LEAVES, center.getX(), center.getY() + 0.65, center.getZ(), 2, 0.65, 0.25, 0.65, 0.01);
                }
            }
            default -> {}
        }
    }

    private boolean hasNearbyPlayer(Location loc, double radius) {
        double rSq = radius * radius;
        for (Player p : loc.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= rSq) {
                return true;
            }
        }
        return false;
    }

    public List<CosmeticItem> getValidRewards(CosmeticCase cCase) {
        List<CosmeticItem> list = new ArrayList<>();
        if (cCase == null) return list;
        for (String cosmId : cCase.getRewardWeights().keySet()) {
            CosmeticItem item = plugin.getCosmeticManager().getById(cosmId);
            if (item != null) {
                list.add(item);
            }
        }
        return list;
    }

    // ==========================================
    //     ОТКРЫТИЕ КЕЙСА И ЗАПУСК АНИМАЦИИ
    // ==========================================

    public boolean startCaseOpening(Player player, CosmeticCase cCase, Location chestBlockLoc) {
        if (player == null || cCase == null) return false;

        List<CosmeticItem> pool = getValidRewards(cCase);
        if (pool.isEmpty()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            ColorUtil.send(player, plugin.getPrefix(), "&cВ этом кейсе пока нет наград! Настройте его через &e/coscases admin");
            return false;
        }

        if (animatingPlayers.contains(player.getUniqueId())) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            ColorUtil.send(player, plugin.getPrefix(), "&eДождитесь окончания текущего открытия кейса!");
            return false;
        }

        String locKey = chestBlockLoc != null ? toLocationKey(chestBlockLoc) : null;
        if (locKey != null && animatingLocations.contains(locKey)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            ColorUtil.send(player, plugin.getPrefix(), "&eЭтот блок сейчас уже открывает другой игрок! Подождите пару секунд.");
            return false;
        }

        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        if (cCase.getPrice() > 0 && !profile.withdrawCoins(cCase.getPrice())) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            String msg = plugin.getConfig().getString("messages.not-enough-coins",
                            "&cНедостаточно Coins! Нужно: &#FFD980%price% %currency% &8(у вас: &f%balance% %currency%&8)")
                    .replace("%price%", ColorUtil.formatWithSpaces(cCase.getPrice()))
                    .replace("%balance%", ColorUtil.formatWithSpaces(profile.getCoins()))
                    .replace("%currency%", currency);
            ColorUtil.send(player, plugin.getPrefix(), msg);
            return false;
        }
        plugin.getProfileManager().saveProfile(profile);

        String winnerId = cCase.rollRandomRewardId();
        CosmeticItem winner = winnerId != null ? plugin.getCosmeticManager().getById(winnerId) : pool.get(0);
        if (winner == null) {
            winner = pool.get(0);
        }

        Location origin;
        if (chestBlockLoc != null && chestBlockLoc.getWorld() != null) {
            origin = chestBlockLoc.getBlock().getLocation().add(0.5, 1.65, 0.5);
        } else {
            Location dir = player.getLocation().clone();
            origin = dir.add(dir.getDirection().setY(0).normalize().multiply(2.8)).add(0, 1.45, 0);
        }

        if (locKey != null) {
            animatingLocations.add(locKey);
            removeHologram(locKey);
            removeIdleDisplays(locKey);
        }
        animatingPlayers.add(player.getUniqueId());
        player.closeInventory();

        setChestLidOpen(chestBlockLoc, true);
        origin.getWorld().playSound(origin, Sound.BLOCK_CHEST_OPEN, 0.9f, 1.05f);

        switch (cCase.getAnimationType()) {
            case MYSTERY_BOXES -> runMysteryBoxesAnimation(player, cCase, winner, pool, origin, chestBlockLoc, locKey);
            case WHEEL_CIRCLE -> runWheelCircleAnimation(player, cCase, winner, pool, origin, chestBlockLoc, locKey);
            case METEOR_DROP -> runMeteorDropAnimation(player, cCase, winner, pool, origin, chestBlockLoc, locKey);
            case RISING_PILLARS -> runRisingPillarsAnimation(player, cCase, winner, pool, origin, chestBlockLoc, locKey);
            case LIGHTNING_FORGE -> runLightningForgeAnimation(player, cCase, winner, pool, origin, chestBlockLoc, locKey);
            default -> runStandardOpeningAnimation(player, cCase, winner, pool, origin, chestBlockLoc, locKey);
        }
        return true;
    }

    // ==========================================
    //   АНИМАЦИЯ 1: ВЫБОР КОРОБОЧКИ «?» (ИНТЕРАКТИВ!)
    // ==========================================

    private void runMysteryBoxesAnimation(Player player, CosmeticCase cCase, CosmeticItem winner,
                                          List<CosmeticItem> pool, Location origin, Location chestBlockLoc, String locKey) {
        World world = origin.getWorld();
        if (world == null) {
            finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
            return;
        }

        // Ставим игрока прямо перед кейсом и фиксируем его + отталкиваем чужих
        Vector toPlayer = player.getLocation().toVector().subtract(origin.toVector()).setY(0);
        if (toPlayer.lengthSquared() < 0.05) {
            toPlayer = new Vector(0, 0, 1);
        }
        toPlayer.normalize();
        Location standSpot = origin.clone().add(toPlayer.clone().multiply(2.8));
        standSpot.setY(player.getLocation().getY());
        Vector lookVec = origin.toVector().subtract(standSpot.toVector());
        standSpot.setDirection(lookVec);

        player.teleport(standSpot);
        lockedPlayerAnchors.put(player.getUniqueId(), standSpot.clone());
        String zoneKey = "mystery_" + player.getUniqueId();
        exclusionZones.put(zoneKey, new ExclusionZone(origin, player.getUniqueId(), 3.6));

        Vector rightVec = new Vector(-toPlayer.getZ(), 0, toPlayer.getX()).normalize();

        final int boxCount = 5;
        final List<ItemDisplay> boxDisplays = new ArrayList<>();
        final List<TextDisplay> boxLabels = new ArrayList<>();
        final List<Location> arcLocations = new ArrayList<>();

        for (int i = 0; i < boxCount; i++) {
            double spread = (i - 2) * 0.92;
            double curve = (1.0 - Math.abs(i - 2) * 0.25) * 0.45;
            Location arcPos = origin.clone()
                    .add(rightVec.clone().multiply(spread))
                    .add(toPlayer.clone().multiply(curve))
                    .add(0, 0.15, 0);
            arcLocations.add(arcPos);

            ItemDisplay bd = world.spawn(origin, ItemDisplay.class, id -> {
                id.setItemStack(new ItemStack(cCase.getIcon()));
                id.setBillboard(Display.Billboard.FIXED);
                id.setTransformation(makeTransform(0f, 0.72f));
                id.setInterpolationDelay(0);
                id.setInterpolationDuration(1);
                id.setPersistent(false);
                id.addScoreboardTag(TAG_ANIM);
            });
            TextDisplay td = world.spawn(origin.clone().add(0, 0.65, 0), TextDisplay.class, lbl -> {
                lbl.setText(ColorUtil.color("&#FFD980&l[ ? ]"));
                lbl.setBillboard(Display.Billboard.CENTER);
                lbl.setAlignment(TextDisplay.TextAlignment.CENTER);
                lbl.setShadowed(true);
                lbl.setBackgroundColor(Color.fromARGB(150, 12, 12, 18));
                lbl.setPersistent(false);
                lbl.addScoreboardTag(TAG_ANIM);
            });
            boxDisplays.add(bd);
            boxLabels.add(td);
        }

        MysteryBoxSession session = new MysteryBoxSession(player.getUniqueId());
        mysterySessions.put(player.getUniqueId(), session);

        final int shuffleTicks = 34;
        final int maxWaitTicks = 240; // 12 секунд на выбор
        final int highlightTicks = 26;
        final int flyTicks = 12;

        final BukkitTask[] taskRef = new BukkitTask[1];
        BukkitRunnable runnable = new BukkitRunnable() {
            int tick = 0;
            int waitTick = 0;
            int revealTick = -1;
            Location chosenOrigin = origin.clone();
            Location risePeak = origin.clone();
            ItemDisplay winnerDisplay = null;
            TextDisplay winnerLabel = null;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cleanupAll();
                    finishMystery();
                    cancel();
                    return;
                }

                // Фаза 1: 5 коробок крутятся и выстраиваются дугой перед игроком
                if (tick < shuffleTicks) {
                    double p = tick / (double) shuffleTicks;
                    for (int i = 0; i < boxCount; i++) {
                        Location cur;
                        if (p < 0.65) {
                            double ang = tick * 0.35 + (2.0 * Math.PI * i / boxCount);
                            cur = origin.clone().add(Math.cos(ang) * 1.15, Math.sin(ang * 2) * 0.12, Math.sin(ang) * 1.15);
                        } else {
                            double lp = (p - 0.65) / 0.35;
                            Location prev = boxDisplays.get(i).getLocation();
                            Location target = arcLocations.get(i);
                            cur = prev.clone().add(target.clone().subtract(prev).multiply(Math.min(1.0, lp * 0.45 + 0.15)));
                        }
                        boxDisplays.get(i).teleport(cur);
                        boxDisplays.get(i).setTransformation(makeTransform((float) (tick * 0.25), 0.72f));
                        boxLabels.get(i).teleport(cur.clone().add(0, 0.62, 0));
                    }
                    if (tick % 4 == 0) {
                        world.playSound(origin, Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, (float) (0.9 + p * 0.6));
                    }
                    tick++;
                    return;
                }

                // Активируем кликабельные хитбоксы
                if (!session.readyForPick) {
                    session.readyForPick = true;
                    for (int i = 0; i < boxCount; i++) {
                        Location arcPos = arcLocations.get(i);
                        boxDisplays.get(i).teleport(arcPos);
                        boxLabels.get(i).teleport(arcPos.clone().add(0, 0.66, 0));
                        boxLabels.get(i).setText(ColorUtil.color("&#FFD980&l[ ? ]\n&aПКМ / ЛКМ"));
                        Interaction boxHitbox = world.spawn(arcPos.clone().add(0, -0.45, 0), Interaction.class, inter -> {
                            inter.setInteractionWidth(0.95f);
                            inter.setInteractionHeight(0.95f);
                            inter.setResponsive(true);
                            inter.setPersistent(false);
                            inter.addScoreboardTag(TAG_ANIM);
                        });
                        session.hitboxes.add(boxHitbox);
                    }
                    player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.3f);
                    player.sendTitle(
                            ColorUtil.color("&#FFD980&l🎁 Выберите коробочку!"),
                            ColorUtil.color("&7Кликните на любую из 5 коробок с «?»"),
                            5, 50, 10
                    );
                }

                // Фаза 2: Ждём выбор игрока
                if (session.chosenIndex < 0) {
                    waitTick++;
                    for (int i = 0; i < boxCount; i++) {
                        double bob = Math.sin((tick + i * 5) * 0.18) * 0.08;
                        Location pos = arcLocations.get(i).clone().add(0, bob, 0);
                        boxDisplays.get(i).teleport(pos);
                        boxDisplays.get(i).setTransformation(makeTransform((float) (tick * 0.10), 0.76f));
                        boxLabels.get(i).teleport(pos.clone().add(0, 0.64, 0));
                    }
                    if (waitTick % 10 == 0) {
                        int secLeft = Math.max(1, (maxWaitTicks - waitTick) / 20);
                        ColorUtil.sendActionBar(player, "&#FFD980🎁 Выберите любую коробочку! &8(" + secLeft + " сек.)");
                    }
                    if (waitTick >= maxWaitTicks) {
                        session.chosenIndex = ThreadLocalRandom.current().nextInt(boxCount);
                    }
                    tick++;
                    return;
                }

                // Фаза 3: Коробка выбрана — открываем, подсвечиваем, поднимаем и летим к игроку!
                if (revealTick < 0) {
                    revealTick = 0;
                    int chosen = session.chosenIndex;
                    chosenOrigin = arcLocations.get(chosen).clone();

                    for (Interaction inter : session.hitboxes) {
                        if (!inter.isDead()) inter.remove();
                    }
                    session.hitboxes.clear();

                    // Убираем остальные 4 коробки с дымком
                    for (int i = 0; i < boxCount; i++) {
                        if (i != chosen) {
                            world.spawnParticle(Particle.CLOUD, boxDisplays.get(i).getLocation(), 6, 0.2, 0.2, 0.2, 0.02);
                            if (!boxDisplays.get(i).isDead()) boxDisplays.get(i).remove();
                            if (!boxLabels.get(i).isDead()) boxLabels.get(i).remove();
                        }
                    }

                    winnerDisplay = boxDisplays.get(chosen);
                    winnerLabel = boxLabels.get(chosen);
                    winnerDisplay.setItemStack(winner.createDisplayStack());
                    winnerDisplay.setGlowing(true);
                    winnerLabel.setText(formatRollingLabel(cCase, winner, true));
                    playRarityRevealBurst(world, chosenOrigin, winner);
                }

                if (revealTick < highlightTicks) {
                    double t = revealTick / (double) Math.max(1, highlightTicks - 1);
                    double eased = 1.0 - Math.pow(1.0 - t, 3.0);
                    Location cur = chosenOrigin.clone().add(0, eased * 0.85, 0);
                    risePeak = cur.clone();
                    winnerDisplay.teleport(cur);
                    winnerDisplay.setTransformation(makeTransform((float) (tick * 0.22), (float) (0.78 + eased * 0.34)));
                    winnerLabel.teleport(cur.clone().add(0, 0.74, 0));
                    renderRarityRevealTick(world, cur, winner, revealTick, eased);
                } else if (revealTick < highlightTicks + flyTicks) {
                    int flyLocal = revealTick - highlightTicks;
                    double t = flyLocal / (double) Math.max(1, flyTicks - 1);
                    double eased = t * t;
                    if (flyLocal == 0) {
                        if (winnerLabel != null && !winnerLabel.isDead()) winnerLabel.remove();
                        world.playSound(risePeak, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.65f, 1.5f);
                    }
                    flyDisplayToPlayer(world, player, winnerDisplay, winner, risePeak, t, eased, tick);
                } else {
                    cleanupAll();
                    finishMystery();
                    cancel();
                    return;
                }

                revealTick++;
                tick++;
            }

            private void cleanupAll() {
                for (Interaction inter : session.hitboxes) {
                    if (!inter.isDead()) inter.remove();
                }
                for (ItemDisplay d : boxDisplays) {
                    if (!d.isDead()) d.remove();
                }
                for (TextDisplay t : boxLabels) {
                    if (!t.isDead()) t.remove();
                }
            }

            private void finishMystery() {
                lockedPlayerAnchors.remove(player.getUniqueId());
                exclusionZones.remove(zoneKey);
                mysterySessions.remove(player.getUniqueId());
                if (taskRef[0] != null) activeTasks.remove(taskRef[0]);
                finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
            }
        };

        BukkitTask task = runnable.runTaskTimer(plugin, 0L, 1L);
        taskRef[0] = task;
        activeTasks.add(task);
    }

    // ==========================================
    //   АНИМАЦИЯ 2: КОЛЕСО ФОРТУНЫ (8 ПРЕДМЕТОВ В КРУГУ)
    // ==========================================

    private void runWheelCircleAnimation(Player player, CosmeticCase cCase, CosmeticItem winner,
                                         List<CosmeticItem> pool, Location origin, Location chestBlockLoc, String locKey) {
        World world = origin.getWorld();
        if (world == null) {
            finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
            return;
        }

        final int slots = 8;
        final double radius = 1.45;
        final List<CosmeticItem> wheelItems = new ArrayList<>(slots);
        wheelItems.add(winner); // индекс 0 — всегда победитель!
        for (int i = 1; i < slots; i++) {
            wheelItems.add(pool.get(ThreadLocalRandom.current().nextInt(pool.size())));
        }

        // Угол указателя со стороны игрока
        Vector toPlayer = player.getLocation().toVector().subtract(origin.toVector()).setY(0);
        double pointerAngle = toPlayer.lengthSquared() > 0.01 ? Math.atan2(toPlayer.getZ(), toPlayer.getX()) : 0.0;

        Location pointerLoc = origin.clone().add(Math.cos(pointerAngle) * radius, 0.72, Math.sin(pointerAngle) * radius);
        TextDisplay pointerLabel = world.spawn(pointerLoc, TextDisplay.class, td -> {
            td.setText(ColorUtil.color("&#FFD980&l▼ ПРИЗ ▼"));
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(150, 12, 12, 18));
            td.setPersistent(false);
            td.addScoreboardTag(TAG_ANIM);
        });

        List<ItemDisplay> wheelDisplays = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            CosmeticItem it = wheelItems.get(i);
            ItemDisplay id = world.spawn(origin, ItemDisplay.class, d -> {
                d.setItemStack(it.createDisplayStack());
                d.setBillboard(Display.Billboard.FIXED);
                d.setTransformation(makeTransform(0f, 0.68f));
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(1);
                d.setPersistent(false);
                d.addScoreboardTag(TAG_ANIM);
            });
            wheelDisplays.add(id);
        }

        int rollTicks = Math.max(45, (int) Math.round(cCase.getAnimationSeconds() * 20.0));
        int highlightTicks = 26;
        int flyTicks = 12;
        double totalRotation = Math.PI * 6.0; // ровно 3 полных оборота -> индекс 0 останавливается точно на pointerAngle!

        final BukkitTask[] taskRef = new BukkitTask[1];
        BukkitRunnable runnable = new BukkitRunnable() {
            int tick = 0;
            int lastNearest = -1;
            Location winnerStart = origin.clone();
            Location risePeak = origin.clone();

            @Override
            public void run() {
                if (tick < rollTicks) {
                    double p = tick / (double) (rollTicks - 1);
                    double eased = 1.0 - Math.pow(1.0 - p, 3.0);
                    double currentBaseAngle = pointerAngle - totalRotation * (1.0 - eased);

                    int nearest = 0;
                    double bestDiff = 999.0;
                    for (int i = 0; i < slots; i++) {
                        double ang = currentBaseAngle + (2.0 * Math.PI * i / slots);
                        Location pos = origin.clone().add(Math.cos(ang) * radius, Math.sin(tick * 0.2 + i) * 0.05, Math.sin(ang) * radius);
                        wheelDisplays.get(i).teleport(pos);
                        wheelDisplays.get(i).setTransformation(makeTransform((float) (-ang), 0.68f));

                        double diff = Math.abs(Math.atan2(Math.sin(ang - pointerAngle), Math.cos(ang - pointerAngle)));
                        if (diff < bestDiff) {
                            bestDiff = diff;
                            nearest = i;
                        }
                    }

                    if (nearest != lastNearest) {
                        lastNearest = nearest;
                        CosmeticItem under = wheelItems.get(nearest);
                        pointerLabel.setText(ColorUtil.color("&#FFD980&l▼\n" + formatRollingLabel(cCase, under, false)));
                        world.playSound(origin, Sound.BLOCK_NOTE_BLOCK_HAT, 0.55f, (float) (0.85 + p * 0.7));
                    }

                    if (tick % 2 == 0) {
                        Particle.DustOptions dust = new Particle.DustOptions(cCase.getParticleColor(), 0.8f);
                        world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(pointerAngle) * radius, origin.getY() + 0.45, origin.getZ() + Math.sin(pointerAngle) * radius, 2, 0.05, 0.05, 0.05, 0, dust);
                    }
                } else if (tick < rollTicks + highlightTicks) {
                    int local = tick - rollTicks;
                    double t = local / (double) Math.max(1, highlightTicks - 1);
                    double eased = 1.0 - Math.pow(1.0 - t, 3.0);

                    if (local == 0) {
                        winnerStart = wheelDisplays.get(0).getLocation().clone();
                        for (int i = 1; i < slots; i++) {
                            world.spawnParticle(Particle.CLOUD, wheelDisplays.get(i).getLocation(), 5, 0.15, 0.15, 0.15, 0.02);
                            if (!wheelDisplays.get(i).isDead()) wheelDisplays.get(i).remove();
                        }
                        wheelDisplays.get(0).setGlowing(true);
                        pointerLabel.setText(formatRollingLabel(cCase, winner, true));
                        playRarityRevealBurst(world, winnerStart, winner);
                    }

                    Location cur = winnerStart.clone().add(
                            (origin.getX() - winnerStart.getX()) * eased,
                            eased * 0.85,
                            (origin.getZ() - winnerStart.getZ()) * eased
                    );
                    risePeak = cur.clone();
                    wheelDisplays.get(0).teleport(cur);
                    wheelDisplays.get(0).setTransformation(makeTransform((float) (tick * 0.22), (float) (0.78 + eased * 0.34)));
                    pointerLabel.teleport(cur.clone().add(0, 0.74, 0));
                    renderRarityRevealTick(world, cur, winner, local, eased);
                } else if (tick < rollTicks + highlightTicks + flyTicks) {
                    int flyLocal = tick - rollTicks - highlightTicks;
                    double t = flyLocal / (double) Math.max(1, flyTicks - 1);
                    double eased = t * t;
                    if (flyLocal == 0) {
                        if (!pointerLabel.isDead()) pointerLabel.remove();
                        world.playSound(risePeak, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.65f, 1.5f);
                    }
                    flyDisplayToPlayer(world, player, wheelDisplays.get(0), winner, risePeak, t, eased, tick);
                } else {
                    if (!pointerLabel.isDead()) pointerLabel.remove();
                    for (ItemDisplay d : wheelDisplays) {
                        if (!d.isDead()) d.remove();
                    }
                    if (taskRef[0] != null) activeTasks.remove(taskRef[0]);
                    finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
                    cancel();
                    return;
                }
                tick++;
            }
        };

        BukkitTask task = runnable.runTaskTimer(plugin, 0L, 1L);
        taskRef[0] = task;
        activeTasks.add(task);
    }

    // ==========================================
    //   АНИМАЦИЯ 3: ПАДЕНИЕ МЕТЕОРА С НЕБА
    // ==========================================

    private void runMeteorDropAnimation(Player player, CosmeticCase cCase, CosmeticItem winner,
                                        List<CosmeticItem> pool, Location origin, Location chestBlockLoc, String locKey) {
        World world = origin.getWorld();
        if (world == null) {
            finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
            return;
        }

        Location skyStart = origin.clone().add(2.5, 11.0, -2.0);
        ItemDisplay meteor = world.spawn(skyStart, ItemDisplay.class, id -> {
            id.setItemStack(new ItemStack(Material.MAGMA_BLOCK));
            id.setBillboard(Display.Billboard.FIXED);
            id.setTransformation(makeTransform(0f, 1.15f));
            id.setInterpolationDelay(0);
            id.setInterpolationDuration(1);
            id.setPersistent(false);
            id.addScoreboardTag(TAG_ANIM);
        });
        TextDisplay label = world.spawn(origin.clone().add(0, 0.65, 0), TextDisplay.class, td -> {
            td.setText(ColorUtil.color("&#FF5E1A&l☄ МЕТЕОР ПРИБЛИЖАЕТСЯ..."));
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(150, 12, 12, 18));
            td.setPersistent(false);
            td.addScoreboardTag(TAG_ANIM);
        });

        int fallTicks = 28;
        int rollTicks = 30;
        int highlightTicks = 26;
        int flyTicks = 12;

        final BukkitTask[] taskRef = new BukkitTask[1];
        BukkitRunnable runnable = new BukkitRunnable() {
            int tick = 0;
            int poolIdx = 0;
            Location risePeak = origin.clone();

            @Override
            public void run() {
                if (tick < fallTicks) {
                    double t = tick / (double) (fallTicks - 1);
                    double eased = t * t;
                    Location cur = skyStart.clone().add(origin.clone().subtract(skyStart).multiply(eased));
                    meteor.teleport(cur);
                    meteor.setTransformation(makeTransform((float) (tick * 0.45), 1.15f));
                    world.spawnParticle(Particle.FLAME, cur, 6, 0.25, 0.25, 0.25, 0.03);
                    world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, cur, 2, 0.15, 0.15, 0.15, 0.02);
                    if (tick == 0) {
                        world.playSound(origin, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, 0.65f);
                    }
                } else if (tick < fallTicks + rollTicks) {
                    int local = tick - fallTicks;
                    if (local == 0) {
                        world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.1f);
                        world.spawnParticle(Particle.EXPLOSION_LARGE, origin, 2, 0.2, 0.2, 0.2, 0);
                        world.spawnParticle(Particle.FLAME, origin, 35, 0.5, 0.3, 0.5, 0.12);
                        meteor.teleport(origin);
                    }
                    if (local % 3 == 0) {
                        poolIdx = (poolIdx + 1) % pool.size();
                        CosmeticItem shown = (local >= rollTicks - 3) ? winner : pool.get(poolIdx);
                        meteor.setItemStack(shown.createDisplayStack());
                        label.setText(formatRollingLabel(cCase, shown, false));
                        world.playSound(origin, Sound.BLOCK_NOTE_BLOCK_HAT, 0.5f, 1.0f + (local / (float) rollTicks) * 0.5f);
                    }
                    meteor.setTransformation(makeTransform((float) (tick * 0.35), 0.78f));
                } else if (tick < fallTicks + rollTicks + highlightTicks) {
                    int local = tick - fallTicks - rollTicks;
                    double t = local / (double) Math.max(1, highlightTicks - 1);
                    double eased = 1.0 - Math.pow(1.0 - t, 3.0);
                    if (local == 0) {
                        meteor.setItemStack(winner.createDisplayStack());
                        meteor.setGlowing(true);
                        label.setText(formatRollingLabel(cCase, winner, true));
                        playRarityRevealBurst(world, origin, winner);
                    }
                    Location cur = origin.clone().add(0, eased * 0.85, 0);
                    risePeak = cur.clone();
                    meteor.teleport(cur);
                    meteor.setTransformation(makeTransform((float) (tick * 0.22), (float) (0.78 + eased * 0.34)));
                    label.teleport(cur.clone().add(0, 0.74, 0));
                    renderRarityRevealTick(world, cur, winner, local, eased);
                } else if (tick < fallTicks + rollTicks + highlightTicks + flyTicks) {
                    int flyLocal = tick - fallTicks - rollTicks - highlightTicks;
                    double t = flyLocal / (double) Math.max(1, flyTicks - 1);
                    double eased = t * t;
                    if (flyLocal == 0) {
                        if (!label.isDead()) label.remove();
                        world.playSound(risePeak, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.65f, 1.5f);
                    }
                    flyDisplayToPlayer(world, player, meteor, winner, risePeak, t, eased, tick);
                } else {
                    if (!meteor.isDead()) meteor.remove();
                    if (!label.isDead()) label.remove();
                    if (taskRef[0] != null) activeTasks.remove(taskRef[0]);
                    finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
                    cancel();
                    return;
                }
                tick++;
            }
        };

        BukkitTask task = runnable.runTaskTimer(plugin, 0L, 1L);
        taskRef[0] = task;
        activeTasks.add(task);
    }

    // ==========================================
    //   АНИМАЦИЯ 4: 3 МИСТИЧЕСКИЕ КОЛОННЫ
    // ==========================================

    private void runRisingPillarsAnimation(Player player, CosmeticCase cCase, CosmeticItem winner,
                                           List<CosmeticItem> pool, Location origin, Location chestBlockLoc, String locKey) {
        World world = origin.getWorld();
        if (world == null) {
            finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
            return;
        }

        List<CosmeticItem> trio = List.of(
                winner,
                pool.get(ThreadLocalRandom.current().nextInt(pool.size())),
                pool.get(ThreadLocalRandom.current().nextInt(pool.size()))
        );
        List<ItemDisplay> pillars = new ArrayList<>();
        for (CosmeticItem item : trio) {
            ItemDisplay d = world.spawn(origin.clone().add(0, -0.5, 0), ItemDisplay.class, id -> {
                id.setItemStack(item.createDisplayStack());
                id.setBillboard(Display.Billboard.FIXED);
                id.setTransformation(makeTransform(0f, 0.72f));
                id.setInterpolationDelay(0);
                id.setInterpolationDuration(1);
                id.setPersistent(false);
                id.addScoreboardTag(TAG_ANIM);
            });
            pillars.add(d);
        }
        TextDisplay label = world.spawn(origin.clone().add(0, 0.72, 0), TextDisplay.class, td -> {
            td.setText(ColorUtil.color("&#C4B5FD&l🏛 Выбираем колонну..."));
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(150, 12, 12, 18));
            td.setPersistent(false);
            td.addScoreboardTag(TAG_ANIM);
        });

        int rollTicks = Math.max(45, (int) Math.round(cCase.getAnimationSeconds() * 20.0));
        int highlightTicks = 26;
        int flyTicks = 12;

        final BukkitTask[] taskRef = new BukkitTask[1];
        BukkitRunnable runnable = new BukkitRunnable() {
            int tick = 0;
            Location risePeak = origin.clone();

            @Override
            public void run() {
                if (tick < rollTicks) {
                    double p = tick / (double) rollTicks;
                    double r = 1.25 * (1.0 - p * 0.35);
                    double speed = 0.28 * (1.0 - p * 0.55) + 0.08;
                    for (int i = 0; i < 3; i++) {
                        double ang = tick * speed + i * (2.0 * Math.PI / 3.0);
                        double yOff = -0.3 + Math.min(1.0, p * 3.0) * 0.45 + Math.sin(tick * 0.25 + i * 2.0) * 0.12;
                        Location pos = origin.clone().add(Math.cos(ang) * r, yOff, Math.sin(ang) * r);
                        pillars.get(i).teleport(pos);
                        pillars.get(i).setTransformation(makeTransform((float) (tick * 0.2), 0.72f));
                        if (tick % 2 == 0) {
                            Particle.DustOptions dust = new Particle.DustOptions(cCase.getParticleColor(), 0.75f);
                            world.spawnParticle(Particle.REDSTONE, pos.getX(), pos.getY() - 0.35, pos.getZ(), 1, 0, 0, 0, 0, dust);
                        }
                    }
                    if (tick % 6 == 0) {
                        world.playSound(origin, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.55f, (float) (0.85 + p * 0.6));
                    }
                } else if (tick < rollTicks + highlightTicks) {
                    int local = tick - rollTicks;
                    double t = local / (double) Math.max(1, highlightTicks - 1);
                    double eased = 1.0 - Math.pow(1.0 - t, 3.0);

                    if (local == 0) {
                        for (int i = 1; i < 3; i++) {
                            world.spawnParticle(Particle.CLOUD, pillars.get(i).getLocation(), 6, 0.15, 0.15, 0.15, 0.02);
                            if (!pillars.get(i).isDead()) pillars.get(i).remove();
                        }
                        pillars.get(0).setGlowing(true);
                        label.setText(formatRollingLabel(cCase, winner, true));
                        playRarityRevealBurst(world, origin, winner);
                    }
                    Location cur = origin.clone().add(0, eased * 0.90, 0);
                    risePeak = cur.clone();
                    pillars.get(0).teleport(cur);
                    pillars.get(0).setTransformation(makeTransform((float) (tick * 0.22), (float) (0.78 + eased * 0.34)));
                    label.teleport(cur.clone().add(0, 0.74, 0));
                    renderRarityRevealTick(world, cur, winner, local, eased);
                } else if (tick < rollTicks + highlightTicks + flyTicks) {
                    int flyLocal = tick - rollTicks - highlightTicks;
                    double t = flyLocal / (double) Math.max(1, flyTicks - 1);
                    double eased = t * t;
                    if (flyLocal == 0) {
                        if (!label.isDead()) label.remove();
                        world.playSound(risePeak, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.65f, 1.5f);
                    }
                    flyDisplayToPlayer(world, player, pillars.get(0), winner, risePeak, t, eased, tick);
                } else {
                    if (!label.isDead()) label.remove();
                    for (ItemDisplay d : pillars) {
                        if (!d.isDead()) d.remove();
                    }
                    if (taskRef[0] != null) activeTasks.remove(taskRef[0]);
                    finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
                    cancel();
                    return;
                }
                tick++;
            }
        };

        BukkitTask task = runnable.runTaskTimer(plugin, 0L, 1L);
        taskRef[0] = task;
        activeTasks.add(task);
    }

    // ==========================================
    //   АНИМАЦИЯ 5: КУЗНИЦА МОЛНИЙ
    // ==========================================

    private void runLightningForgeAnimation(Player player, CosmeticCase cCase, CosmeticItem winner,
                                            List<CosmeticItem> pool, Location origin, Location chestBlockLoc, String locKey) {
        World world = origin.getWorld();
        if (world == null) {
            finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
            return;
        }

        ItemDisplay forged = world.spawn(origin, ItemDisplay.class, id -> {
            id.setItemStack(pool.get(0).createDisplayStack());
            id.setBillboard(Display.Billboard.FIXED);
            id.setTransformation(makeTransform(0f, 0.78f));
            id.setInterpolationDelay(0);
            id.setInterpolationDuration(1);
            id.setPersistent(false);
            id.addScoreboardTag(TAG_ANIM);
        });
        TextDisplay label = world.spawn(origin.clone().add(0, 0.62, 0), TextDisplay.class, td -> {
            td.setText(ColorUtil.color("&#38BDF8&l⚡ Ковка награды..."));
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(150, 12, 12, 18));
            td.setPersistent(false);
            td.addScoreboardTag(TAG_ANIM);
        });

        int forgeTicks = Math.max(40, (int) Math.round(cCase.getAnimationSeconds() * 20.0));
        int highlightTicks = 26;
        int flyTicks = 12;

        final BukkitTask[] taskRef = new BukkitTask[1];
        BukkitRunnable runnable = new BukkitRunnable() {
            int tick = 0;
            int poolIdx = 0;
            Location risePeak = origin.clone();

            @Override
            public void run() {
                if (tick < forgeTicks) {
                    double p = tick / (double) forgeTicks;
                    if (tick % 3 == 0) {
                        poolIdx = (poolIdx + 1) % pool.size();
                        CosmeticItem shown = (tick >= forgeTicks - 4) ? winner : pool.get(poolIdx);
                        forged.setItemStack(shown.createDisplayStack());
                        label.setText(formatRollingLabel(cCase, shown, false));
                    }
                    forged.setTransformation(makeTransform((float) (tick * 0.40), 0.78f));

                    // 4 луча энергии сходятся в центр
                    Particle.DustOptions bolt = new Particle.DustOptions(Color.fromRGB(56, 189, 248), 0.85f);
                    double dist = 1.8 * (1.0 - (tick % 10) / 10.0);
                    for (int k = 0; k < 4; k++) {
                        double a = k * (Math.PI / 2.0) + p * Math.PI;
                        world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(a) * dist, origin.getY(), origin.getZ() + Math.sin(a) * dist, 1, 0, 0, 0, 0, bolt);
                    }
                    world.spawnParticle(Particle.ELECTRIC_SPARK, origin, 3, 0.35, 0.35, 0.35, 0.04);

                    if (tick == forgeTicks / 3 || tick == (forgeTicks * 2) / 3) {
                        world.strikeLightningEffect(origin);
                    }
                } else if (tick < forgeTicks + highlightTicks) {
                    int local = tick - forgeTicks;
                    double t = local / (double) Math.max(1, highlightTicks - 1);
                    double eased = 1.0 - Math.pow(1.0 - t, 3.0);
                    if (local == 0) {
                        world.strikeLightningEffect(origin);
                        forged.setItemStack(winner.createDisplayStack());
                        forged.setGlowing(true);
                        label.setText(formatRollingLabel(cCase, winner, true));
                        playRarityRevealBurst(world, origin, winner);
                    }
                    Location cur = origin.clone().add(0, eased * 0.85, 0);
                    risePeak = cur.clone();
                    forged.teleport(cur);
                    forged.setTransformation(makeTransform((float) (tick * 0.22), (float) (0.78 + eased * 0.34)));
                    label.teleport(cur.clone().add(0, 0.74, 0));
                    renderRarityRevealTick(world, cur, winner, local, eased);
                } else if (tick < forgeTicks + highlightTicks + flyTicks) {
                    int flyLocal = tick - forgeTicks - highlightTicks;
                    double t = flyLocal / (double) Math.max(1, flyTicks - 1);
                    double eased = t * t;
                    if (flyLocal == 0) {
                        if (!label.isDead()) label.remove();
                        world.playSound(risePeak, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.65f, 1.5f);
                    }
                    flyDisplayToPlayer(world, player, forged, winner, risePeak, t, eased, tick);
                } else {
                    if (!forged.isDead()) forged.remove();
                    if (!label.isDead()) label.remove();
                    if (taskRef[0] != null) activeTasks.remove(taskRef[0]);
                    finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
                    cancel();
                    return;
                }
                tick++;
            }
        };

        BukkitTask task = runnable.runTaskTimer(plugin, 0L, 1L);
        taskRef[0] = task;
        activeTasks.add(task);
    }

    // ==========================================
    //   АНИМАЦИИ 6-13: РУЛЕТКА / КАРУСЕЛЬ / ВИХРЬ / ЛЁД / ОГОНЬ / САКУРА / КИБЕР
    // ==========================================

    private void runStandardOpeningAnimation(Player player,
                                             CosmeticCase cCase,
                                             CosmeticItem winner,
                                             List<CosmeticItem> pool,
                                             Location origin,
                                             Location chestBlockLoc,
                                             String locKey) {
        World world = origin.getWorld();
        if (world == null) {
            finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
            return;
        }

        Color themeColor = cCase.getParticleColor();
        CaseAnimationType animType = cCase.getAnimationType();
        int rollTicks = Math.max(40, (int) Math.round(cCase.getAnimationSeconds() * 20.0));
        int highlightRiseTicks = 26;
        int flyTicks = 12;
        int totalTicks = rollTicks + highlightRiseTicks + flyTicks;

        CosmeticItem initial = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));

        ItemDisplay mainDisplay = world.spawn(origin, ItemDisplay.class, id -> {
            id.setItemStack(initial.createDisplayStack());
            id.setBillboard(Display.Billboard.FIXED);
            id.setTransformation(makeTransform(0f, 0.78f));
            id.setInterpolationDelay(0);
            id.setInterpolationDuration(1);
            id.setPersistent(false);
            id.addScoreboardTag(TAG_ANIM);
        });

        TextDisplay chanceLabel = world.spawn(origin.clone().add(0, 0.62, 0), TextDisplay.class, td -> {
            td.setText(formatRollingLabel(cCase, initial, false));
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setShadowed(true);
            td.setBackgroundColor(Color.fromARGB(150, 12, 12, 18));
            td.setPersistent(false);
            td.addScoreboardTag(TAG_ANIM);
        });

        List<ItemDisplay> orbitDisplays = new ArrayList<>();
        if (animType == CaseAnimationType.CAROUSEL_ORBIT) {
            int count = Math.min(4, Math.max(2, pool.size()));
            for (int i = 0; i < count; i++) {
                CosmeticItem sample = pool.get(i % pool.size());
                ItemDisplay sat = world.spawn(origin, ItemDisplay.class, id -> {
                    id.setItemStack(sample.createDisplayStack());
                    id.setBillboard(Display.Billboard.CENTER);
                    id.setTransformation(makeTransform(0f, 0.45f));
                    id.setPersistent(false);
                    id.addScoreboardTag(TAG_ANIM);
                });
                orbitDisplays.add(sat);
            }
        }

        final BukkitTask[] taskRef = new BukkitTask[1];
        BukkitRunnable runnable = new BukkitRunnable() {
            int tick = 0;
            int nextSwapTick = 0;
            int poolIdx = 0;
            Location risePeakLoc = origin.clone().add(0, 0.85, 0);

            @Override
            public void run() {
                if (tick >= totalTicks || mainDisplay.isDead()) {
                    cleanupDisplays();
                    finishAndAward(player, cCase, winner, chestBlockLoc, locKey);
                    if (taskRef[0] != null) {
                        activeTasks.remove(taskRef[0]);
                    }
                    cancel();
                    return;
                }

                if (tick < rollTicks) {
                    double progress = tick / (double) rollTicks;
                    float spinAngle = (float) (tick * (0.36 - progress * 0.22));
                    double hoverY = Math.sin(tick * 0.25) * 0.08;

                    Location curLoc = origin.clone().add(0, hoverY, 0);
                    mainDisplay.teleport(curLoc);
                    mainDisplay.setTransformation(makeTransform(spinAngle, 0.78f));
                    chanceLabel.teleport(curLoc.clone().add(0, 0.62, 0));

                    if (tick >= nextSwapTick) {
                        poolIdx = (poolIdx + 1) % pool.size();
                        CosmeticItem shown = (tick >= rollTicks - 4) ? winner : pool.get(poolIdx);
                        mainDisplay.setItemStack(shown.createDisplayStack());
                        chanceLabel.setText(formatRollingLabel(cCase, shown, false));

                        int stepDelay = Math.max(2, (int) Math.round(2 + progress * progress * 8));
                        nextSwapTick = tick + stepDelay;

                        float pitch = (float) (0.85 + progress * 0.75);
                        world.playSound(origin, Sound.BLOCK_NOTE_BLOCK_HAT, 0.55f, pitch);
                    }

                    renderAnimationParticles(world, origin, themeColor, animType, tick, progress, orbitDisplays);
                } else if (tick < rollTicks + highlightRiseTicks) {
                    int localTick = tick - rollTicks;
                    double t = localTick / (double) (highlightRiseTicks - 1);
                    double eased = 1.0 - Math.pow(1.0 - t, 3.0);

                    if (localTick == 0) {
                        for (ItemDisplay sat : orbitDisplays) {
                            if (!sat.isDead()) sat.remove();
                        }
                        orbitDisplays.clear();

                        mainDisplay.setItemStack(winner.createDisplayStack());
                        mainDisplay.setGlowing(true);
                        chanceLabel.setText(formatRollingLabel(cCase, winner, true));

                        playRarityRevealBurst(world, origin, winner);
                    }

                    double riseY = eased * 0.85;
                    Location curLoc = origin.clone().add(0, riseY, 0);
                    risePeakLoc = curLoc.clone();

                    float scale = (float) (0.78 + eased * 0.34);
                    float spin = (float) (tick * 0.20);
                    mainDisplay.teleport(curLoc);
                    mainDisplay.setTransformation(makeTransform(spin, scale));
                    chanceLabel.teleport(curLoc.clone().add(0, 0.74, 0));

                    renderRarityRevealTick(world, curLoc, winner, localTick, eased);
                } else {
                    int localTick = tick - rollTicks - highlightRiseTicks;
                    double t = localTick / (double) Math.max(1, flyTicks - 1);
                    double eased = t * t;

                    if (localTick == 0) {
                        if (!chanceLabel.isDead()) {
                            chanceLabel.remove();
                        }
                        world.playSound(risePeakLoc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.65f, 1.5f);
                    }
                    flyDisplayToPlayer(world, player, mainDisplay, winner, risePeakLoc, t, eased, tick);
                }

                tick++;
            }

            private void cleanupDisplays() {
                if (!mainDisplay.isDead()) mainDisplay.remove();
                if (!chanceLabel.isDead()) chanceLabel.remove();
                for (ItemDisplay sat : orbitDisplays) {
                    if (!sat.isDead()) sat.remove();
                }
                orbitDisplays.clear();
            }
        };

        BukkitTask task = runnable.runTaskTimer(plugin, 0L, 1L);
        taskRef[0] = task;
        activeTasks.add(task);
    }

    private void flyDisplayToPlayer(World world, Player player, ItemDisplay display, CosmeticItem winner,
                                    Location risePeakLoc, double t, double eased, int tick) {
        Location target = (player.isOnline() && player.getWorld().equals(world))
                ? player.getLocation().clone().add(0, 1.15, 0)
                : risePeakLoc;

        double fx = risePeakLoc.getX() + (target.getX() - risePeakLoc.getX()) * eased;
        double fy = risePeakLoc.getY() + (target.getY() - risePeakLoc.getY()) * eased + Math.sin(t * Math.PI) * 0.35;
        double fz = risePeakLoc.getZ() + (target.getZ() - risePeakLoc.getZ()) * eased;

        Location flyLoc = new Location(world, fx, fy, fz);
        float shrinkScale = (float) Math.max(0.30, 1.12 - eased * 0.72);
        display.teleport(flyLoc);
        display.setTransformation(makeTransform((float) (tick * 0.55), shrinkScale));

        Particle.DustOptions trailDust = new Particle.DustOptions(winner.getPrimaryColor(), 0.85f);
        world.spawnParticle(Particle.REDSTONE, flyLoc, 3, 0.06, 0.06, 0.06, 0.0, trailDust);
        world.spawnParticle(Particle.END_ROD, flyLoc, 1, 0.02, 0.02, 0.02, 0.01);
    }

    private void renderAnimationParticles(World world,
                                          Location origin,
                                          Color themeColor,
                                          CaseAnimationType animType,
                                          int tick,
                                          double progress,
                                          List<ItemDisplay> orbitDisplays) {
        Particle.DustOptions dust = new Particle.DustOptions(themeColor, 0.85f);
        switch (animType) {
            case ROULETTE_RISE -> {
                double ang = tick * 0.35;
                double r = 0.75;
                world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(ang) * r, origin.getY() - 0.15 + Math.sin(tick * 0.2) * 0.2, origin.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0, dust);
                world.spawnParticle(Particle.REDSTONE, origin.getX() - Math.cos(ang) * r, origin.getY() - 0.15 - Math.sin(tick * 0.2) * 0.2, origin.getZ() - Math.sin(ang) * r, 1, 0, 0, 0, 0, dust);
            }
            case CAROUSEL_ORBIT -> {
                double radius = Math.max(0.15, (1.0 - progress * 0.75) * 1.15);
                for (int i = 0; i < orbitDisplays.size(); i++) {
                    ItemDisplay sat = orbitDisplays.get(i);
                    if (sat.isDead()) continue;
                    double ang = tick * 0.24 + (2.0 * Math.PI * i / orbitDisplays.size());
                    Location satLoc = origin.clone().add(Math.cos(ang) * radius, Math.sin(ang * 2) * 0.12, Math.sin(ang) * radius);
                    sat.teleport(satLoc);
                    world.spawnParticle(Particle.REDSTONE, satLoc, 1, 0, 0, 0, 0, dust);
                }
            }
            case FOUNTAIN_VORTEX -> {
                for (int arm = 0; arm < 2; arm++) {
                    double t = ((tick % 16) / 16.0);
                    double ang = tick * 0.45 + arm * Math.PI;
                    double r = 0.25 + t * 0.75;
                    double y = origin.getY() - 0.5 + t * 1.35;
                    world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(ang) * r, y, origin.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0, dust);
                }
                if (tick % 3 == 0) {
                    world.spawnParticle(Particle.END_ROD, origin.getX(), origin.getY() - 0.3, origin.getZ(), 1, 0.25, 0.2, 0.25, 0.02);
                }
            }
            case MYSTIC_FLASH -> {
                double ang = tick * 0.5;
                double r = 1.05 - progress * 0.65;
                world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(ang) * r, origin.getY() + 0.05, origin.getZ() + Math.sin(ang) * r, 2, 0.03, 0.03, 0.03, 0, dust);
                if (tick % 2 == 0) {
                    world.spawnParticle(Particle.SOUL_FIRE_FLAME, origin.getX() - Math.cos(ang) * r, origin.getY() - 0.1, origin.getZ() - Math.sin(ang) * r, 1, 0.02, 0.02, 0.02, 0.01);
                }
            }
            case ICE_BLIZZARD -> {
                double ang = tick * 0.38;
                double r = 0.90;
                Particle.DustOptions iceDust = new Particle.DustOptions(Color.fromRGB(125, 211, 252), 0.9f);
                Particle.DustOptions frostWhite = new Particle.DustOptions(Color.WHITE, 0.75f);
                world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(ang) * r, origin.getY() - 0.1, origin.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0, iceDust);
                world.spawnParticle(Particle.REDSTONE, origin.getX() - Math.cos(ang) * r, origin.getY() + 0.15, origin.getZ() - Math.sin(ang) * r, 1, 0, 0, 0, 0, frostWhite);
                if (tick % 2 == 0) {
                    world.spawnParticle(Particle.SNOWFLAKE, origin.getX() + Math.cos(ang * 1.4) * 0.7, origin.getY() - 0.25, origin.getZ() + Math.sin(ang * 1.4) * 0.7, 2, 0.15, 0.18, 0.15, 0.01);
                }
                if (tick % 3 == 0) {
                    world.spawnParticle(Particle.CLOUD, origin.getX(), origin.getY() - 0.55, origin.getZ(), 2, 0.45, 0.08, 0.45, 0.015);
                }
                if (tick % 10 == 0) {
                    world.playSound(origin, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.45f, 1.55f);
                }
            }
            case INFERNO_FLAME -> {
                double ang = tick * 0.45;
                double r = 0.85;
                Particle.DustOptions fireDust = new Particle.DustOptions(Color.fromRGB(255, 107, 53), 0.9f);
                world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(ang) * r, origin.getY() - 0.15, origin.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0, fireDust);
                world.spawnParticle(Particle.FLAME, origin.getX() - Math.cos(ang) * r, origin.getY() - 0.3, origin.getZ() - Math.sin(ang) * r, 1, 0.03, 0.04, 0.03, 0.02);
                if (tick % 4 == 0) {
                    world.spawnParticle(Particle.LAVA, origin.getX(), origin.getY() - 0.35, origin.getZ(), 1, 0.35, 0.1, 0.35, 0.0);
                }
            }
            case SAKURA_BLOOM -> {
                double ang = tick * 0.32;
                double r = 0.92;
                Particle.DustOptions pinkDust = new Particle.DustOptions(Color.fromRGB(244, 167, 185), 0.85f);
                world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(ang) * r, origin.getY() + Math.sin(tick * 0.2) * 0.2, origin.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0, pinkDust);
                if (tick % 2 == 0) {
                    world.spawnParticle(Particle.CHERRY_LEAVES, origin.getX() - Math.cos(ang) * 0.75, origin.getY() + 0.3, origin.getZ() - Math.sin(ang) * 0.75, 2, 0.25, 0.15, 0.25, 0.01);
                }
            }
            case CYBER_MATRIX -> {
                double ang = tick * 0.55;
                double r = 0.88;
                Particle.DustOptions cyanDust = new Particle.DustOptions(Color.fromRGB(34, 211, 238), 0.85f);
                Particle.DustOptions purpleDust = new Particle.DustOptions(Color.fromRGB(168, 85, 247), 0.85f);
                world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(ang) * r, origin.getY() - 0.2, origin.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0, cyanDust);
                world.spawnParticle(Particle.REDSTONE, origin.getX() + Math.cos(-ang) * r, origin.getY() + 0.2, origin.getZ() + Math.sin(-ang) * r, 1, 0, 0, 0, 0, purpleDust);
                if (tick % 3 == 0) {
                    world.spawnParticle(Particle.ELECTRIC_SPARK, origin.getX(), origin.getY(), origin.getZ(), 3, 0.45, 0.25, 0.45, 0.03);
                }
            }
            default -> {}
        }
    }

    private void playRarityRevealBurst(World world, Location origin, CosmeticItem winner) {
        CosmeticRarity rarity = winner.getRarity();
        switch (rarity) {
            case COMMON -> {
                world.playSound(origin, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.2f);
                spawnColoredBurst(world, origin, Color.fromRGB(184, 196, 208), 16, 0.30);
            }
            case RARE -> {
                world.playSound(origin, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.3f);
                world.playSound(origin, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
                world.spawnParticle(Particle.END_ROD, origin, 20, 0.25, 0.25, 0.25, 0.07);
                spawnColoredBurst(world, origin, Color.fromRGB(142, 220, 232), 22, 0.38);
            }
            case EPIC -> {
                world.playSound(origin, Sound.ENTITY_EVOKER_CAST_SPELL, 0.9f, 1.2f);
                world.playSound(origin, Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.25f);
                world.spawnParticle(Particle.SPELL_WITCH, origin, 32, 0.35, 0.35, 0.35, 0.05);
                spawnColoredBurst(world, origin, Color.fromRGB(196, 181, 253), 28, 0.42);
            }
            case LEGENDARY -> {
                world.playSound(origin, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.15f);
                world.playSound(origin, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.1f);
                world.spawnParticle(Particle.TOTEM, origin, 45, 0.35, 0.45, 0.35, 0.25);
                world.spawnParticle(Particle.END_ROD, origin, 28, 0.25, 0.5, 0.25, 0.10);
                spawnColoredBurst(world, origin, Color.fromRGB(255, 217, 128), 32, 0.48);
            }
            case MYTHIC -> {
                world.playSound(origin, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.35f);
                world.playSound(origin, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.95f, 1.25f);
                world.spawnParticle(Particle.END_ROD, origin, 45, 0.4, 0.4, 0.4, 0.14);
                world.spawnParticle(Particle.TOTEM, origin, 35, 0.3, 0.3, 0.3, 0.22);
                spawnColoredBurst(world, origin, Color.fromRGB(244, 167, 185), 36, 0.52);
            }
            case SECRET -> {
                world.strikeLightningEffect(origin);
                world.playSound(origin, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.95f);
                world.spawnParticle(Particle.TOTEM, origin, 60, 0.45, 0.55, 0.45, 0.30);
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, origin, 30, 0.35, 0.35, 0.35, 0.08);
                spawnColoredBurst(world, origin, Color.fromRGB(244, 63, 94), 40, 0.55);
            }
            case HALLOWEEN -> {
                world.playSound(origin, Sound.ENTITY_WITCH_CELEBRATE, 0.9f, 1.05f);
                world.playSound(origin, Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.15f);
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, origin, 28, 0.35, 0.35, 0.35, 0.06);
                world.spawnParticle(Particle.SMOKE_NORMAL, origin, 20, 0.35, 0.3, 0.35, 0.04);
                spawnColoredBurst(world, origin, Color.fromRGB(251, 146, 60), 30, 0.45);
            }
            case WINTER -> {
                world.playSound(origin, Sound.BLOCK_GLASS_BREAK, 0.8f, 1.35f);
                world.playSound(origin, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.5f);
                world.spawnParticle(Particle.SNOWFLAKE, origin, 45, 0.45, 0.45, 0.45, 0.06);
                world.spawnParticle(Particle.CLOUD, origin, 18, 0.4, 0.2, 0.4, 0.04);
                spawnColoredBurst(world, origin, Color.fromRGB(125, 211, 252), 28, 0.45);
            }
            case SAKURA -> {
                world.playSound(origin, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.35f);
                world.playSound(origin, Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.45f);
                world.spawnParticle(Particle.CHERRY_LEAVES, origin, 45, 0.45, 0.45, 0.45, 0.06);
                world.spawnParticle(Particle.HEART, origin, 8, 0.35, 0.35, 0.35, 0.02);
                spawnColoredBurst(world, origin, Color.fromRGB(244, 167, 185), 28, 0.45);
            }
            case CYBER -> {
                world.playSound(origin, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.4f);
                world.playSound(origin, Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.3f);
                world.spawnParticle(Particle.ELECTRIC_SPARK, origin, 45, 0.45, 0.45, 0.45, 0.12);
                world.spawnParticle(Particle.END_ROD, origin, 20, 0.3, 0.3, 0.3, 0.08);
                spawnColoredBurst(world, origin, Color.fromRGB(34, 211, 238), 30, 0.45);
            }
            case FORBIDDEN -> {
                world.strikeLightningEffect(origin);
                world.playSound(origin, Sound.ENTITY_WITHER_SPAWN, 0.55f, 1.25f);
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, origin, 45, 0.45, 0.5, 0.45, 0.12);
                world.spawnParticle(Particle.SMOKE_LARGE, origin, 22, 0.4, 0.4, 0.4, 0.05);
                spawnColoredBurst(world, origin, Color.fromRGB(220, 38, 38), 45, 0.58);
            }
            case VOLCANIC -> {
                world.playSound(origin, Sound.ENTITY_GENERIC_EXPLODE, 0.75f, 1.2f);
                world.playSound(origin, Sound.BLOCK_LAVA_POP, 1.0f, 0.9f);
                world.spawnParticle(Particle.FLAME, origin, 45, 0.4, 0.45, 0.4, 0.12);
                world.spawnParticle(Particle.LAVA, origin, 18, 0.35, 0.35, 0.35, 0.0);
                spawnColoredBurst(world, origin, Color.fromRGB(255, 69, 0), 34, 0.48);
            }
            case COSMIC -> {
                world.playSound(origin, Sound.BLOCK_PORTAL_TRIGGER, 0.65f, 1.45f);
                world.playSound(origin, Sound.ENTITY_PLAYER_LEVELUP, 0.95f, 1.3f);
                world.spawnParticle(Particle.PORTAL, origin, 50, 0.45, 0.45, 0.45, 0.2);
                world.spawnParticle(Particle.END_ROD, origin, 28, 0.35, 0.35, 0.35, 0.1);
                spawnColoredBurst(world, origin, Color.fromRGB(129, 140, 248), 34, 0.48);
            }
            case ABYSSAL -> {
                world.playSound(origin, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 0.9f, 1.15f);
                world.playSound(origin, Sound.BLOCK_CONDUIT_ACTIVATE, 0.9f, 1.3f);
                world.spawnParticle(Particle.WATER_SPLASH, origin, 45, 0.45, 0.4, 0.45, 0.12);
                world.spawnParticle(Particle.NAUTILUS, origin, 24, 0.4, 0.4, 0.4, 0.15);
                spawnColoredBurst(world, origin, Color.fromRGB(14, 165, 233), 30, 0.45);
            }
            case TOXIC -> {
                world.playSound(origin, Sound.ENTITY_SLIME_JUMP, 1.0f, 1.2f);
                world.playSound(origin, Sound.BLOCK_BREWING_STAND_BREW, 1.0f, 1.35f);
                world.spawnParticle(Particle.SLIME, origin, 35, 0.4, 0.4, 0.4, 0.08);
                world.spawnParticle(Particle.VILLAGER_HAPPY, origin, 24, 0.4, 0.4, 0.4, 0.05);
                spawnColoredBurst(world, origin, Color.fromRGB(132, 204, 22), 30, 0.45);
            }
            case CELESTIAL -> {
                world.playSound(origin, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.95f, 1.3f);
                world.playSound(origin, Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.5f);
                world.spawnParticle(Particle.TOTEM, origin, 50, 0.4, 0.55, 0.4, 0.25);
                world.spawnParticle(Particle.END_ROD, origin, 36, 0.3, 0.6, 0.3, 0.12);
                spawnColoredBurst(world, origin, Color.fromRGB(254, 240, 138), 36, 0.52);
            }
        }
    }

    private void renderRarityRevealTick(World world, Location curLoc, CosmeticItem winner, int localTick, double eased) {
        CosmeticRarity rarity = winner.getRarity();
        double ang = localTick * 0.55;
        double r = 0.55;
        Particle.DustOptions dust = new Particle.DustOptions(winner.getPrimaryColor(), 0.95f);

        world.spawnParticle(Particle.REDSTONE, curLoc.getX() + Math.cos(ang) * r, curLoc.getY(), curLoc.getZ() + Math.sin(ang) * r, 1, 0, 0, 0, 0, dust);
        world.spawnParticle(Particle.REDSTONE, curLoc.getX() - Math.cos(ang) * r, curLoc.getY(), curLoc.getZ() - Math.sin(ang) * r, 1, 0, 0, 0, 0, dust);

        switch (rarity) {
            case LEGENDARY, MYTHIC, SECRET, FORBIDDEN, CELESTIAL -> {
                double waveR = 0.35 + eased * 1.15;
                for (int k = 0; k < 4; k++) {
                    double a = ang + k * (Math.PI / 2.0);
                    world.spawnParticle(Particle.REDSTONE, curLoc.getX() + Math.cos(a) * waveR, curLoc.getY() - 0.35, curLoc.getZ() + Math.sin(a) * waveR, 1, 0, 0, 0, 0, dust);
                }
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.END_ROD, curLoc.getX(), curLoc.getY() + 0.3, curLoc.getZ(), 2, 0.12, 0.45, 0.12, 0.03);
                }
            }
            case VOLCANIC -> {
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.FLAME, curLoc, 4, 0.35, 0.25, 0.35, 0.03);
                }
            }
            case COSMIC -> {
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.PORTAL, curLoc, 5, 0.35, 0.3, 0.35, 0.08);
                }
            }
            case TOXIC -> {
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.SLIME, curLoc, 4, 0.35, 0.25, 0.35, 0.02);
                }
            }
            case WINTER -> {
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.SNOWFLAKE, curLoc, 4, 0.35, 0.25, 0.35, 0.02);
                    world.spawnParticle(Particle.CLOUD, curLoc.getX(), curLoc.getY() - 0.4, curLoc.getZ(), 1, 0.3, 0.05, 0.3, 0.01);
                }
            }
            case HALLOWEEN -> {
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.SOUL_FIRE_FLAME, curLoc.getX() + Math.cos(ang) * 0.65, curLoc.getY(), curLoc.getZ() + Math.sin(ang) * 0.65, 1, 0, 0, 0, 0.01);
                }
            }
            case SAKURA -> {
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.CHERRY_LEAVES, curLoc, 3, 0.35, 0.25, 0.35, 0.02);
                }
            }
            case CYBER -> {
                if (localTick % 2 == 0) {
                    world.spawnParticle(Particle.ELECTRIC_SPARK, curLoc, 3, 0.35, 0.25, 0.35, 0.04);
                }
            }
            default -> {}
        }
    }

    private void finishAndAward(Player player, CosmeticCase cCase, CosmeticItem winner, Location chestBlockLoc, String locKey) {
        setChestLidOpen(chestBlockLoc, false);
        if (chestBlockLoc != null && chestBlockLoc.getWorld() != null) {
            chestBlockLoc.getWorld().playSound(chestBlockLoc, Sound.BLOCK_CHEST_CLOSE, 0.8f, 1.0f);
        }
        if (locKey != null) {
            animatingLocations.remove(locKey);
            spawnOrUpdateHologram(locKey, cCase);
            spawnOrUpdateIdleDisplays(locKey, cCase);
        }
        animatingPlayers.remove(player.getUniqueId());

        if (!player.isOnline()) {
            return;
        }

        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        boolean alreadyHad = plugin.getCosmeticManager().hasAccess(player, winner);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        double chance = cCase.getChancePercent(winner.getId());
        String chanceStr = formatChance(chance);

        Location pLoc = player.getLocation().clone().add(0, 1.1, 0);
        spawnColoredBurst(player.getWorld(), pLoc, winner.getPrimaryColor(), 18, 0.35);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.15f);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.25f);

        if (alreadyHad) {
            long refund = Math.round(cCase.getPrice() * (cCase.getDuplicateRefundPercent() / 100.0));
            if (refund > 0) {
                profile.addCoins(refund);
                plugin.getProfileManager().saveProfile(profile);
            }
            player.sendTitle(
                    ColorUtil.color(winner.getDisplayName()),
                    ColorUtil.color("&eДубликат! &7Возврат: &#FFD980+" + ColorUtil.formatWithSpaces(refund) + " " + currency),
                    5, 45, 10
            );
            ColorUtil.send(player, plugin.getPrefix(),
                    "&7Из кейса " + cCase.getDisplayName() + " &7выпал " + winner.getDisplayName()
                            + " &8(&7Шанс: &#FFD980" + chanceStr + "%&8)&7 — у вас уже есть этот предмет! Возвращено &#FFD980+"
                            + ColorUtil.formatWithSpaces(refund) + " " + currency + "&7.");
        } else {
            profile.unlockCosmetic(winner.getId());
            plugin.getProfileManager().saveProfile(profile);
            player.sendTitle(
                    ColorUtil.color("&#FFD980&l★ ВЫИГРЫШ ★"),
                    ColorUtil.color(winner.getDisplayName() + " &8(&7" + chanceStr + "%&8)"),
                    5, 50, 10
            );
            ColorUtil.send(player, plugin.getPrefix(),
                    "&aВы выбили " + winner.getDisplayName() + " &8(" + plugin.getCosmeticManager().getRarityDisplay(winner.getRarity())
                            + "&8, &7шанс &#FFD980" + chanceStr + "%&8) &aиз кейса " + cCase.getDisplayName()
                            + "&a! Наденьте в &f/cosmetics&a.");
        }
    }

    private String formatRollingLabel(CosmeticCase cCase, CosmeticItem item, boolean won) {
        String chance = formatChance(cCase.getChancePercent(item.getId()));
        String rarity = plugin.getCosmeticManager().getRarityDisplay(item.getRarity());
        if (won) {
            return ColorUtil.color(
                    "&#FFD980&l★ ВЫИГРЫШ ★\n"
                            + item.getDisplayName() + "\n"
                            + rarity + " &8• &7Шанс: &#FFD980&l" + chance + "%"
            );
        }
        return ColorUtil.color(
                item.getDisplayName() + "\n"
                        + rarity + " &8• &7Шанс: &#FFD980" + chance + "%"
        );
    }

    private void setChestLidOpen(Location chestBlockLoc, boolean open) {
        if (chestBlockLoc == null || chestBlockLoc.getWorld() == null) return;
        BlockState state = chestBlockLoc.getBlock().getState();
        if (state instanceof Lidded lidded) {
            if (open) {
                lidded.open();
            } else {
                lidded.close();
            }
        }
    }

    private void spawnColoredBurst(World world, Location loc, Color color, int count, double spread) {
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.0f);
        world.spawnParticle(Particle.REDSTONE, loc, count, spread, spread, spread, 0.0, dust);
    }

    private Transformation makeTransform(float yawRadians, float scale) {
        return new Transformation(
                new Vector3f(0f, 0f, 0f),
                new AxisAngle4f(yawRadians, 0f, 1f, 0f),
                new Vector3f(scale, scale, scale),
                new AxisAngle4f(0f, 0f, 1f, 0f)
        );
    }

    private Transformation makeCenteredBlockTransform(float yawRadians, float scale) {
        float half = -scale * 0.5f;
        return new Transformation(
                new Vector3f(half, half, half),
                new AxisAngle4f(yawRadians, 0f, 1f, 0f),
                new Vector3f(scale, scale, scale),
                new AxisAngle4f(0f, 0f, 1f, 0f)
        );
    }

    public static String formatChance(double pct) {
        if (pct >= 10.0) {
            return String.format(Locale.US, "%.1f", pct);
        }
        return String.format(Locale.US, "%.2f", pct);
    }

    public static String toLocationKey(Location loc) {
        return loc.getWorld().getName() + ";" + loc.getBlockX() + ";" + loc.getBlockY() + ";" + loc.getBlockZ();
    }

    public static Location fromLocationKey(String key) {
        if (key == null) return null;
        String[] parts = key.split(";");
        if (parts.length != 4) return null;
        World w = Bukkit.getWorld(parts[0]);
        if (w == null) return null;
        try {
            return new Location(w, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Material parseMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        Material mat = Material.matchMaterial(raw.trim());
        return (mat != null && mat.isItem()) ? mat : fallback;
    }
}
