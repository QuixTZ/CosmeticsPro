package dev.cosmetics.manager;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.EffectShape;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Оригинальный детализированный рендерер на ЧИСТЫХ партиклах с быстрым испарением и компенсацией движения:
 * 1) ИСПАРЯЮТСЯ БЫСТРО БЕЗ ГРЯЗИ: вместо тяжёлых крупных кусков пыли используются компактные партиклы
 *    (size 0.58..0.78), у которых в движке Minecraft время жизни (lifetime) в ~2.5 раза короче, а при беге
 *    размер автоматически поджимается и спавнится в чётком ритме без наслоения "каши" старых кадров!
 * 2) НЕ ОТСТАЮТ ОТ ПЕРСОНАЖА: вычисляется точный вектор реального перемещения игрока (vx, vy, vz) между тиками
 *    и добавляется упреждение позиции (velocity lead compensation), поэтому крылья, плащи и короны сидят
 *    ровно на спине даже при спринте и резком движении вперёд/назад.
 */
public class ParticleEffectRenderer {

    private static final String LEGACY_DISPLAY_TAG = "cosmetics_pro_voxel";

    private final CosmeticsPlugin plugin;
    private final Map<UUID, Location> lastLocations = new ConcurrentHashMap<>();
    private final Map<UUID, double[]> smoothedVelocities = new ConcurrentHashMap<>();
    private final Map<UUID, PreviewSession> previews = new ConcurrentHashMap<>();
    private BukkitTask renderTask;
    private long tickCounter = 0;

    private record PreviewSession(CosmeticItem item, long expiresAtMillis) {}

    public ParticleEffectRenderer(CosmeticsPlugin plugin) {
        this.plugin = plugin;
        cleanupLegacyDisplays();
        startTicker();
    }

    public void startTicker() {
        if (renderTask != null) {
            renderTask.cancel();
            renderTask = null;
        }
        int interval = Math.max(1, plugin.getConfig().getInt("settings.tick-interval", 2));
        this.renderTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllPlayers, 2L, interval);
    }

    public void shutdown() {
        if (renderTask != null) {
            renderTask.cancel();
            renderTask = null;
        }
        previews.clear();
        lastLocations.clear();
        smoothedVelocities.clear();
        cleanupLegacyDisplays();
    }

    private void cleanupLegacyDisplays() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(Display.class)) {
                if (entity.getScoreboardTags().contains(LEGACY_DISPLAY_TAG)) {
                    entity.leaveVehicle();
                    entity.remove();
                }
            }
        }
    }

    public void removePlayerCache(UUID uuid) {
        lastLocations.remove(uuid);
        smoothedVelocities.remove(uuid);
        previews.remove(uuid);
    }

    /**
     * Запускает 6-секундный живой предпросмотр любой (даже закрытой) косметики лично для игрока.
     */
    public void startPreview(Player player, CosmeticItem item) {
        if (item.getCategory() == CosmeticCategory.PETS) {
            plugin.getPetManager().startPreview(player, item);
            return;
        }
        if (item.getCategory() == CosmeticCategory.TITLES) {
            plugin.getTitleManager().sendPreview(player, item);
            return;
        }
        if (item.getCategory() == CosmeticCategory.KILL_EFFECTS) {
            Location front = player.getLocation().clone().add(
                    player.getLocation().getDirection().setY(0).normalize().multiply(2.4));
            playKillEffect(player, front, item, true);
            return;
        }
        previews.put(player.getUniqueId(), new PreviewSession(item, System.currentTimeMillis() + 6000L));
    }

    private void tickAllPlayers() {
        tickCounter++;
        int interval = Math.max(1, plugin.getConfig().getInt("settings.tick-interval", 1));
        double phase = (tickCounter * interval) * 0.08;
        boolean hideInvisible = plugin.getConfig().getBoolean("settings.hide-when-invisible", true);
        double maxDist = plugin.getConfig().getDouble("settings.view-distance", 48.0);
        double maxDistSq = maxDist * maxDist;
        double leadFactor = plugin.getConfig().getDouble("settings.movement-lead-factor", 1.45);
        long now = System.currentTimeMillis();

        for (Player owner : Bukkit.getOnlinePlayers()) {
            if (!owner.isValid() || owner.isDead()) {
                continue;
            }
            plugin.getArmorManager().updateArmorTick(owner, phase);
            if (hideInvisible && (owner.getGameMode() == GameMode.SPECTATOR
                    || owner.hasPotionEffect(PotionEffectType.INVISIBILITY))) {
                lastLocations.put(owner.getUniqueId(), owner.getLocation().clone());
                smoothedVelocities.remove(owner.getUniqueId());
                continue;
            }

            Location rawLoc = owner.getLocation();
            Location prevLoc = lastLocations.put(owner.getUniqueId(), rawLoc.clone());

            double rawDx = 0.0;
            double rawDy = 0.0;
            double rawDz = 0.0;
            if (prevLoc != null && prevLoc.getWorld() == rawLoc.getWorld()) {
                double rdx = rawLoc.getX() - prevLoc.getX();
                double rdy = rawLoc.getY() - prevLoc.getY();
                double rdz = rawLoc.getZ() - prevLoc.getZ();
                // Игнорируем далёкие телепорты (> 4 блоков за тик)
                if (rdx * rdx + rdy * rdy + rdz * rdz < 16.0) {
                    rawDx = rdx;
                    rawDy = rdy;
                    rawDz = rdz;
                } else {
                    smoothedVelocities.remove(owner.getUniqueId());
                }
            }

            // Сглаженный вектор скорости (EMA) убирает дёрганье между тиками и даёт ровное упреждение
            double[] vel = smoothedVelocities.computeIfAbsent(owner.getUniqueId(), k -> new double[3]);
            double alpha = 0.65;
            vel[0] = vel[0] * (1.0 - alpha) + rawDx * alpha;
            vel[1] = vel[1] * (1.0 - alpha) + rawDy * alpha;
            vel[2] = vel[2] * (1.0 - alpha) + rawDz * alpha;
            if (Math.abs(rawDx) < 1e-4 && Math.abs(vel[0]) < 0.015) vel[0] = 0.0;
            if (Math.abs(rawDy) < 1e-4 && Math.abs(vel[1]) < 0.015) vel[1] = 0.0;
            if (Math.abs(rawDz) < 1e-4 && Math.abs(vel[2]) < 0.015) vel[2] = 0.0;

            double dx = vel[0];
            double dy = vel[1];
            double dz = vel[2];

            double speedSq = dx * dx + dz * dz;
            boolean isMoving = speedSq > 0.0012 || Math.abs(dy) > 0.02;
            double moveSpeed = Math.min(1.0, Math.sqrt(speedSq) * 3.2);

            // Адаптивное упреждение с учётом пинга: компенсирует доставку пакетов и время жизни партиклов,
            // чтобы косметика сидела ровно на игроке и не отставала при ходьбе и спринте!
            double pingTicks = Math.min(2.0, Math.max(0.0, owner.getPing() / 50.0) * 0.45);
            double effectiveLead = leadFactor + pingTicks;
            Location anchoredBase = rawLoc.clone().add(
                    dx * effectiveLead,
                    dy * (effectiveLead * 0.65),
                    dz * effectiveLead
            );

            // Плавно уменьшаем размер пыли пропорционально скорости (0.72f стоя -> 0.34f на спринте):
            // время жизни частиц на клиенте падает почти вдвое, поэтому старые кадры мгновенно испаряются без рассеивания!
            float fastFadeMult = (float) (0.72 - moveSpeed * 0.38);

            // Предпросмотр (ПКМ из меню — видит только сам игрок)
            PreviewSession preview = previews.get(owner.getUniqueId());
            CosmeticCategory previewCategory = null;
            if (preview != null) {
                if (now > preview.expiresAtMillis()) {
                    previews.remove(owner.getUniqueId());
                } else {
                    previewCategory = preview.item().getCategory();
                    List<Player> selfOnly = List.of(owner);
                    renderItemForViewers(owner, anchoredBase, rawLoc, preview.item(), selfOnly,
                            phase, isMoving, moveSpeed, fastFadeMult);
                }
            }

            PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(owner);
            if (profile.isPaused() || profile.getEquippedCount() == 0) {
                continue;
            }

            List<Player> viewers = collectViewers(owner, profile, maxDistSq, profile.isSelfView());
            if (viewers.isEmpty()) {
                continue;
            }

            for (CosmeticCategory category : CosmeticCategory.values()) {
                if (category == CosmeticCategory.KILL_EFFECTS
                        || category == CosmeticCategory.PETS
                        || category == CosmeticCategory.ARMOR
                        || category == CosmeticCategory.TITLES
                        || category == previewCategory) {
                    continue;
                }
                String equippedId = profile.getEquippedId(category);
                if (equippedId == null) {
                    continue;
                }
                CosmeticItem item = plugin.getCosmeticManager().getById(equippedId);
                if (item == null) {
                    continue;
                }
                renderItemForViewers(owner, anchoredBase, rawLoc, item, viewers,
                        phase, isMoving, moveSpeed, fastFadeMult);
            }
        }
    }

    private List<Player> collectViewers(Player owner, PlayerCosmeticProfile ownerProfile, double maxDistSq, boolean includeOwner) {
        List<Player> viewers = new ArrayList<>();
        World world = owner.getWorld();
        Location loc = owner.getLocation();
        for (Player candidate : world.getPlayers()) {
            if (candidate.getUniqueId().equals(owner.getUniqueId())) {
                if (includeOwner) {
                    viewers.add(candidate);
                }
                continue;
            }
            if (!candidate.canSee(owner)) {
                continue;
            }
            if (candidate.getLocation().distanceSquared(loc) > maxDistSq) {
                continue;
            }
            PlayerCosmeticProfile candProfile = plugin.getProfileManager().getOrCreate(candidate);
            if (candProfile.isSeeOthers()) {
                viewers.add(candidate);
            }
        }
        return viewers;
    }

    private void renderItemForViewers(Player owner, Location base, Location rawFeetLoc, CosmeticItem item,
                                      List<Player> viewers, double phase, boolean isMoving,
                                      double moveSpeed, float fadeMult) {
        double bodyYawRad = Math.toRadians(base.getYaw());
        double backX = Math.sin(bodyYawRad);
        double backZ = -Math.cos(bodyYawRad);
        double rightX = -Math.cos(bodyYawRad);
        double rightZ = -Math.sin(bodyYawRad);

        double sneakOffset = owner.isSneaking() ? -0.25 : 0.0;
        double scale = item.getScale();
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();

        switch (item.getShape()) {
            case ANGEL_WINGS, PHOENIX_WINGS -> renderFeatheredWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, isMoving, scale, item.getShape() == EffectShape.PHOENIX_WINGS, fadeMult);
            case DEMON_WINGS, DRAGON_WINGS -> renderBatDragonWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, isMoving, scale, item.getShape() == EffectShape.DRAGON_WINGS, fadeMult);
            case BUTTERFLY_WINGS -> renderButterflyWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, isMoving, scale, fadeMult);
            case VALKYRIE_WINGS -> renderValkyrieWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, scale, fadeMult);
            case FAIRY_WINGS -> renderFairyWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, scale, fadeMult);
            case CRYSTAL_WINGS -> renderCrystalWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, scale, fadeMult);
            case CYBER_MECHA_WINGS -> renderCyberMechaWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, scale, fadeMult);
            case BONE_SKELETON_WINGS -> renderBoneSkeletonWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, scale, fadeMult);
            case TENTACLE_WINGS -> renderTentacleWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, scale, fadeMult);
            case SOLAR_SERAPH_WINGS -> renderSolarSeraphWings(base, viewers, item, backX, backZ, rightX, rightZ,
                    sneakOffset, phase, scale, fadeMult);

            case ROYAL_CLOAK, STARLIGHT_CLOAK, FLAME_CLOAK, FROST_CLOAK, SAKURA_CLOAK, SHADOW_CLOAK ->
                    renderCloak(base, viewers, item, backX, backZ, rightX, rightZ,
                            sneakOffset, phase, isMoving, moveSpeed, scale, fadeMult);

            case GOLDEN_HALO -> renderHaloRing(base, viewers, item, sneakOffset, phase, isMoving, scale, false, fadeMult);
            case SAKURA_WREATH -> renderHaloRing(base, viewers, item, sneakOffset, phase, isMoving, scale, true, fadeMult);
            case ROYAL_CROWN, FROST_TIARA -> renderCrown(base, viewers, item, sneakOffset, phase, scale,
                    item.getShape() == EffectShape.FROST_TIARA, fadeMult);
            case DEMON_HORNS -> renderHorns(base, viewers, item, rightX, rightZ, backX, backZ,
                    sneakOffset, isMoving, scale, fadeMult);
            case DOUBLE_HALO -> renderDoubleHalo(base, viewers, item, sneakOffset, phase, scale, fadeMult);
            case CAT_EARS -> renderCatEars(base, viewers, item, rightX, rightZ, backX, backZ, sneakOffset, scale, fadeMult);
            case FLOATING_CRYSTAL_CROWN -> renderFloatingCrystalCrown(base, viewers, item, sneakOffset, phase, scale, fadeMult);
            case FLAME_CREST -> renderFlameCrest(base, viewers, item, rightX, rightZ, backX, backZ, sneakOffset, phase, scale, fadeMult);

            case DNA_HELIX -> renderDnaHelix(base, viewers, c1, c2, phase, scale, fadeMult);
            case ARCANE_RUNE -> renderArcaneRune(base, viewers, c1, c2, item.getAccentParticle(), phase, isMoving, scale, fadeMult);
            case CHERRY_VORTEX -> renderVortexAura(base, viewers, c1, c2, Particle.CHERRY_LEAVES, phase, isMoving, scale, false, fadeMult);
            case FLAME_TORNADO -> renderVortexAura(base, viewers, c1, c2, Particle.FLAME, phase, isMoving, scale, true, fadeMult);
            case SOUL_AURA -> renderSoulAura(base, viewers, c1, c2, phase, isMoving, scale, fadeMult);
            case PENTAGRAM_CIRCLE -> renderPentagramCircle(base, viewers, c1, c2, phase, scale, fadeMult);
            case GALAXY_SPIRAL -> renderGalaxySpiral(base, viewers, c1, c2, phase, scale, fadeMult);
            case PULSE_RINGS -> renderPulseRings(base, viewers, c1, c2, phase, scale, fadeMult);

            case ATOMIC_RINGS -> renderAtomicRings(base, viewers, c1, c2, item.getAccentParticle(), phase, isMoving, scale, fadeMult);
            case FAIRY_WISPS -> renderFairyWisps(base, viewers, c1, c2, item.getAccentParticle(), phase, isMoving, scale, fadeMult);
            case YIN_YANG_ORBIT -> renderYinYang(base, viewers, c1, c2, phase, scale, fadeMult);
            case PLANETARY_ORBIT -> renderPlanetaryOrbit(base, viewers, c1, c2, phase, scale, fadeMult);
            case GUARDIAN_SHIELDS -> renderGuardianShields(base, viewers, c1, c2, phase, scale, fadeMult);
            case MINI_METEORS -> renderMiniMeteors(base, viewers, c1, c2, phase, scale, fadeMult);

            case TRAIL_RAINBOW, TRAIL_SAKURA, TRAIL_FLAME, TRAIL_FROST, TRAIL_NOTES, TRAIL_HEARTS ->
                    renderFootTrail(rawFeetLoc, viewers, item, backX, backZ, rightX, rightZ, phase, isMoving);

            default -> {}
        }
    }

    // ==========================================
    //               1. КРЫЛЬЯ (WINGS)
    // ==========================================

    private void renderFeatheredWings(Location base, List<Player> viewers, CosmeticItem item,
                                      double backX, double backZ, double rightX, double rightZ,
                                      double sneakOffset, double phase, boolean isMoving, double scale,
                                      boolean fiery, float fadeMult) {
        double flap = Math.sin(phase * 0.95) * 0.34 + 0.28;
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();

        int spanSteps = 14;
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i <= spanSteps; i++) {
                double t = i / (double) spanSteps;
                // Плавная волна взмаха к кончикам перьев
                double localFlap = flap - Math.cos(phase - t * 0.9) * 0.10 * t;
                double span = (0.12 + t * 1.38) * scale;
                double archY = Math.sin(t * Math.PI * 0.84) * 0.88 * scale - (t * t * 0.24);

                double foldBack = 0.20 + Math.sin(localFlap) * span * 0.52;
                double spreadOut = Math.cos(localFlap) * span;

                double topX = base.getX() + backX * foldBack + rightX * (side * spreadOut);
                double topY = base.getY() + 1.20 + sneakOffset + archY;
                double topZ = base.getZ() + backZ * foldBack + rightZ * (side * spreadOut);

                spawnQuickDust(viewers, topX, topY, topZ, ColorUtil.lerpColor(c2, c1, t * 0.7), 0.92f * fadeMult);

                // Каскад перьев вниз от дуги крыла (одинаковая плотность стоя и при ходьбе)
                int feathers = (i >= 2 && i <= 10) ? 4 : 3;
                double featherLen = (0.42 + Math.sin(t * Math.PI) * 0.50 - t * 0.16) * scale;
                for (int f = 1; f <= feathers; f++) {
                    double ft = f / (double) feathers;
                    double fanSpan = spreadOut + ft * (t * 0.16) * scale;
                    double fx = base.getX() + backX * (foldBack + ft * 0.06) + rightX * (side * fanSpan);
                    double fy = topY - ft * featherLen;
                    double fz = base.getZ() + backZ * (foldBack + ft * 0.06) + rightZ * (side * fanSpan);

                    Color col = fiery
                            ? ColorUtil.lerpColor(c1, c2, ft)
                            : ColorUtil.lerpColor(c1, c2, ft * 0.55);
                    spawnQuickDust(viewers, fx, fy, fz, col, (0.82f - (float) (ft * 0.16)) * fadeMult);
                }

                // Тонкие искры спавнятся ТОЛЬКО когда игрок стоит на месте (не засоряют экран при беге!)
                if (!isMoving && i == spanSteps - 1 && tickCounter % 4 == 0 && item.getAccentParticle() != null) {
                    spawnAccent(viewers, item.getAccentParticle(), topX, topY - 0.08, topZ, 1, 0.03, 0.03, 0.03, 0.006);
                }
            }
        }
    }

    private void renderBatDragonWings(Location base, List<Player> viewers, CosmeticItem item,
                                      double backX, double backZ, double rightX, double rightZ,
                                      double sneakOffset, double phase, boolean isMoving, double scale,
                                      boolean dragon, float fadeMult) {
        double flap = Math.sin(phase * 0.90) * 0.38 + 0.30;
        Color boneColor = item.getPrimaryColor();
        Color membraneColor = item.getSecondaryColor();

        int boneSteps = 13;
        for (int side = -1; side <= 1; side += 2) {
            double clawSpan = 1.46 * scale;
            double clawHeight = 0.96 * scale;

            // Основная кость крыла до верхнего сгиба и внешнего когтя
            for (int s = 0; s <= boneSteps; s++) {
                double t = s / (double) boneSteps;
                double curSpan = (0.10 + (t < 0.55 ? t * 1.12 : 0.616 + (t - 0.55) * 1.85)) * scale;
                double curY = (t < 0.55 ? t * 1.72 : 0.946 - (t - 0.55) * 0.55) * scale;
                double fold = 0.20 + Math.sin(flap) * curSpan * 0.52;
                double out = Math.cos(flap) * curSpan;

                double bx = base.getX() + backX * fold + rightX * (side * out);
                double by = base.getY() + 1.18 + sneakOffset + curY;
                double bz = base.getZ() + backZ * fold + rightZ * (side * out);
                spawnQuickDust(viewers, bx, by, bz, boneColor, 0.94f * fadeMult);
            }

            // Зубчатые костяные пальцы + перепонки между ними
            double[] fingerEndsSpan = {0.42, 0.84, 1.22, clawSpan / scale};
            double[] fingerEndsY = {-0.42, -0.28, -0.08, 0.14};
            double peakSpan = 0.72 * scale;
            double peakY = clawHeight * 0.92;

            int fingerSteps = 7;
            for (int fg = 0; fg < fingerEndsSpan.length; fg++) {
                double targetSpan = fingerEndsSpan[fg] * scale;
                double targetY = fingerEndsY[fg] * scale;
                for (int p = 1; p <= fingerSteps; p++) {
                    double pt = p / (double) fingerSteps;
                    double curSpan = peakSpan + (targetSpan - peakSpan) * pt;
                    double curY = peakY + (targetY - peakY) * pt;
                    double fold = 0.20 + Math.sin(flap) * curSpan * 0.52;
                    double out = Math.cos(flap) * curSpan;

                    double mx = base.getX() + backX * fold + rightX * (side * out);
                    double my = base.getY() + 1.18 + sneakOffset + curY;
                    double mz = base.getZ() + backZ * fold + rightZ * (side * out);
                    spawnQuickDust(viewers, mx, my, mz,
                            ColorUtil.lerpColor(boneColor, membraneColor, pt * 0.65), 0.84f * fadeMult);

                    // Нижняя арочная кромка перепонки между пальцами (одинаково стоя и в движении)
                    if (fg + 1 < fingerEndsSpan.length && p == fingerSteps) {
                        double nextSpan = fingerEndsSpan[fg + 1] * scale;
                        double nextY = fingerEndsY[fg + 1] * scale;
                        double midSpan = (targetSpan + nextSpan) * 0.5;
                        double midY = (targetY + nextY) * 0.5 + 0.08 * scale;
                        double mFold = 0.20 + Math.sin(flap) * midSpan * 0.52;
                        double mOut = Math.cos(flap) * midSpan;
                        spawnQuickDust(viewers,
                                base.getX() + backX * mFold + rightX * (side * mOut),
                                base.getY() + 1.18 + sneakOffset + midY,
                                base.getZ() + backZ * mFold + rightZ * (side * mOut),
                                membraneColor, 0.76f * fadeMult);
                    }
                }
            }

            if (!isMoving && dragon && tickCounter % 5 == 0 && item.getAccentParticle() != null) {
                double tipFold = 0.20 + Math.sin(flap) * clawSpan * 0.52;
                double tipOut = Math.cos(flap) * clawSpan;
                spawnAccent(viewers, item.getAccentParticle(),
                        base.getX() + backX * tipFold + rightX * (side * tipOut),
                        base.getY() + 1.35 + sneakOffset,
                        base.getZ() + backZ * tipFold + rightZ * (side * tipOut),
                        1, 0.04, 0.04, 0.04, 0.008);
            }
        }
    }

    private void renderButterflyWings(Location base, List<Player> viewers, CosmeticItem item,
                                      double backX, double backZ, double rightX, double rightZ,
                                      double sneakOffset, double phase, boolean isMoving, double scale, float fadeMult) {
        double flap = Math.sin(phase * 1.25) * 0.44 + 0.34;
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();

        int steps = 32;
        for (int i = 0; i < steps; i++) {
            double theta = (i / (double) (steps - 1)) * Math.PI;
            double r = (Math.exp(Math.cos(theta)) - 1.52 * Math.cos(4 * theta) + Math.pow(Math.sin(theta / 12.0), 5)) * 0.43 * scale;
            double localSpan = Math.abs(Math.sin(theta) * r) + 0.09;
            double localY = Math.cos(theta) * r * 0.84;

            for (int side = -1; side <= 1; side += 2) {
                double fold = 0.20 + Math.sin(flap) * localSpan * 0.58;
                double out = Math.cos(flap) * localSpan;

                double wx = base.getX() + backX * fold + rightX * (side * out);
                double wy = base.getY() + 1.16 + sneakOffset + localY;
                double wz = base.getZ() + backZ * fold + rightZ * (side * out);

                spawnQuickDust(viewers, wx, wy, wz, ColorUtil.lerpColor(c1, c2, i / (double) steps), 0.85f * fadeMult);

                // Внутренний двойной контур узора бабочки
                if (i % 2 == 0) {
                    double inFold = 0.20 + Math.sin(flap) * (localSpan * 0.58) * 0.58;
                    double inOut = Math.cos(flap) * (localSpan * 0.58);
                    spawnQuickDust(viewers,
                            base.getX() + backX * inFold + rightX * (side * inOut),
                            base.getY() + 1.16 + sneakOffset + localY * 0.58,
                            base.getZ() + backZ * inFold + rightZ * (side * inOut),
                            c2, 0.72f * fadeMult);
                }
            }
        }
    }

    private void renderValkyrieWings(Location base, List<Player> viewers, CosmeticItem item,
                                     double backX, double backZ, double rightX, double rightZ,
                                     double sneakOffset, double phase, double scale, float fadeMult) {
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();
        double hover = Math.sin(phase * 1.1) * 0.06;

        // Сияющее ядро между крыльями Валькирии
        spawnQuickDust(viewers, base.getX() + backX * 0.22, base.getY() + 1.26 + sneakOffset + hover, base.getZ() + backZ * 0.22,
                Color.WHITE, 0.90f * fadeMult);

        double[] bladeAngles = {0.58, 0.30, 0.02, -0.26, -0.52};
        double[] bladeLengths = {1.42, 1.26, 1.08, 0.90, 0.72};

        for (int side = -1; side <= 1; side += 2) {
            for (int b = 0; b < bladeAngles.length; b++) {
                double ang = bladeAngles[b];
                double len = bladeLengths[b] * scale;
                double bladeWave = Math.sin(phase * 1.35 + b * 0.5) * 0.12 + 0.26;

                for (int p = 1; p <= 7; p++) {
                    double t = p / 7.0;
                    double dist = 0.20 + t * len;
                    double span = Math.cos(ang) * dist;
                    double dy = Math.sin(ang) * dist + hover;

                    double fold = 0.22 + Math.sin(bladeWave) * span * 0.45;
                    double out = Math.cos(bladeWave) * span;

                    double vx = base.getX() + backX * fold + rightX * (side * out);
                    double vy = base.getY() + 1.22 + sneakOffset + dy;
                    double vz = base.getZ() + backZ * fold + rightZ * (side * out);

                    spawnQuickDust(viewers, vx, vy, vz, ColorUtil.lerpColor(c2, c1, t), 0.84f * fadeMult);
                }
            }
        }
    }

    // --- 6 НОВЫХ УНИКАЛЬНЫХ ФОРМ КРЫЛЬЕВ ---

    private void renderFairyWings(Location base, List<Player> viewers, CosmeticItem item,
                                  double backX, double backZ, double rightX, double rightZ,
                                  double sneakOffset, double phase, double scale, float fadeMult) {
        double flap = Math.sin(phase * 1.6) * 0.36 + 0.32;
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();

        for (int side = -1; side <= 1; side += 2) {
            // Верхняя вытянутая стрекозиная петля + нижняя округлая петля
            for (int i = 0; i < 18; i++) {
                double a = (i / 18.0) * Math.PI * 2.0;
                double upperSpan = (0.62 + Math.cos(a) * 0.56) * scale;
                double upperY = (0.34 + Math.sin(a) * 0.28 + upperSpan * 0.25) * scale;
                double fold = 0.20 + Math.sin(flap) * upperSpan * 0.50;
                double out = Math.cos(flap) * upperSpan;
                spawnQuickDust(viewers,
                        base.getX() + backX * fold + rightX * (side * out),
                        base.getY() + 1.18 + sneakOffset + upperY,
                        base.getZ() + backZ * fold + rightZ * (side * out),
                        ColorUtil.lerpColor(c1, c2, (Math.sin(a) + 1.0) * 0.5), 0.78f * fadeMult);

                if (i % 2 == 0) {
                    double lowSpan = (0.42 + Math.cos(a) * 0.36) * scale;
                    double lowY = (-0.28 + Math.sin(a) * 0.24) * scale;
                    double lFold = 0.20 + Math.sin(flap + 0.15) * lowSpan * 0.50;
                    double lOut = Math.cos(flap + 0.15) * lowSpan;
                    spawnQuickDust(viewers,
                            base.getX() + backX * lFold + rightX * (side * lOut),
                            base.getY() + 1.12 + sneakOffset + lowY,
                            base.getZ() + backZ * lFold + rightZ * (side * lOut),
                            c2, 0.74f * fadeMult);
                }
            }
        }
    }

    private void renderCrystalWings(Location base, List<Player> viewers, CosmeticItem item,
                                    double backX, double backZ, double rightX, double rightZ,
                                    double sneakOffset, double phase, double scale, float fadeMult) {
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();
        double pulse = Math.sin(phase * 1.1) * 0.08;
        double[] angles = {0.82, 0.45, 0.10, -0.25, -0.58};
        double[] lengths = {1.35, 1.52, 1.24, 0.96, 0.70};

        for (int side = -1; side <= 1; side += 2) {
            for (int k = 0; k < angles.length; k++) {
                double ang = angles[k];
                double len = lengths[k] * scale;
                for (int p = 1; p <= 8; p++) {
                    double t = p / 8.0;
                    double dist = 0.18 + t * len;
                    double width = Math.sin(t * Math.PI) * 0.13 * scale;
                    double span = Math.cos(ang) * dist;
                    double dy = Math.sin(ang) * dist + pulse;
                    double fold = 0.22 + span * 0.28;
                    spawnQuickDust(viewers,
                            base.getX() + backX * fold + rightX * (side * span),
                            base.getY() + 1.18 + sneakOffset + dy,
                            base.getZ() + backZ * fold + rightZ * (side * span),
                            ColorUtil.lerpColor(c1, c2, t), (0.86f - (float) (t * 0.15)) * fadeMult);
                    if (p == 4) {
                        spawnQuickDust(viewers,
                                base.getX() + backX * (fold + 0.04) + rightX * (side * span),
                                base.getY() + 1.18 + sneakOffset + dy + width,
                                base.getZ() + backZ * (fold + 0.04) + rightZ * (side * span),
                                Color.WHITE, 0.70f * fadeMult);
                    }
                }
            }
        }
    }

    private void renderCyberMechaWings(Location base, List<Player> viewers, CosmeticItem item,
                                       double backX, double backZ, double rightX, double rightZ,
                                       double sneakOffset, double phase, double scale, float fadeMult) {
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();
        double hover = Math.sin(phase * 1.4) * 0.05;

        for (int side = -1; side <= 1; side += 2) {
            // Две жёсткие V-образные техно-панели + светящийся двигатель
            for (int panel = 0; panel < 2; panel++) {
                double yBase = (panel == 0 ? 0.35 : -0.10) + hover;
                double maxLen = (panel == 0 ? 1.48 : 1.05) * scale;
                for (int i = 0; i <= 10; i++) {
                    double t = i / 10.0;
                    double span = 0.24 + t * maxLen;
                    double dy = yBase + (t < 0.35 ? t * 1.05 : 0.367 - (t - 0.35) * 0.35) * scale;
                    double fold = 0.26 + t * 0.35;
                    spawnQuickDust(viewers,
                            base.getX() + backX * fold + rightX * (side * span),
                            base.getY() + 1.18 + sneakOffset + dy,
                            base.getZ() + backZ * fold + rightZ * (side * span),
                            (i % 3 == 0) ? c2 : c1, 0.84f * fadeMult);
                    if (i >= 3 && i <= 8 && i % 2 == 0) {
                        spawnQuickDust(viewers,
                                base.getX() + backX * (fold + 0.05) + rightX * (side * span),
                                base.getY() + 1.02 + sneakOffset + dy,
                                base.getZ() + backZ * (fold + 0.05) + rightZ * (side * span),
                                c2, 0.72f * fadeMult);
                    }
                }
            }
        }
    }

    private void renderBoneSkeletonWings(Location base, List<Player> viewers, CosmeticItem item,
                                         double backX, double backZ, double rightX, double rightZ,
                                         double sneakOffset, double phase, double scale, float fadeMult) {
        double flap = Math.sin(phase * 0.85) * 0.30 + 0.28;
        Color bone = item.getPrimaryColor();
        Color glow = item.getSecondaryColor();

        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i <= 12; i++) {
                double t = i / 12.0;
                double span = (0.14 + t * 1.42) * scale;
                double archY = Math.sin(t * Math.PI * 0.85) * 0.92 * scale - t * 0.18;
                double fold = 0.20 + Math.sin(flap) * span * 0.50;
                double out = Math.cos(flap) * span;
                double bx = base.getX() + backX * fold + rightX * (side * out);
                double by = base.getY() + 1.20 + sneakOffset + archY;
                double bz = base.getZ() + backZ * fold + rightZ * (side * out);
                spawnQuickDust(viewers, bx, by, bz, bone, 0.90f * fadeMult);

                // Костяные ребристые дуги вниз
                if (i >= 2 && i % 2 == 0) {
                    for (int r = 1; r <= 5; r++) {
                        double rt = r / 5.0;
                        double rx = bx - rightX * (side * rt * 0.14 * scale);
                        double ry = by - rt * (0.68 - t * 0.15) * scale;
                        double rz = bz - rightZ * (side * rt * 0.14 * scale);
                        spawnQuickDust(viewers, rx, ry, rz, r == 5 ? glow : bone, 0.78f * fadeMult);
                    }
                }
            }
        }
    }

    private void renderTentacleWings(Location base, List<Player> viewers, CosmeticItem item,
                                     double backX, double backZ, double rightX, double rightZ,
                                     double sneakOffset, double phase, double scale, float fadeMult) {
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();
        double[] baseAngles = {0.65, 0.15, -0.38};

        for (int side = -1; side <= 1; side += 2) {
            for (int arm = 0; arm < 3; arm++) {
                double baseAng = baseAngles[arm];
                for (int s = 1; s <= 11; s++) {
                    double t = s / 11.0;
                    double wave = Math.sin(phase * 1.5 - t * 4.0 + arm * 1.7) * 0.22 * t * scale;
                    double dist = (0.18 + t * 1.38) * scale;
                    double span = Math.cos(baseAng) * dist;
                    double dy = Math.sin(baseAng) * dist + wave;
                    double fold = 0.24 + t * 0.55 + Math.cos(phase * 1.2 - t * 3.0 + arm) * 0.12 * t;

                    spawnQuickDust(viewers,
                            base.getX() + backX * fold + rightX * (side * span),
                            base.getY() + 1.08 + sneakOffset + dy,
                            base.getZ() + backZ * fold + rightZ * (side * span),
                            ColorUtil.lerpColor(c1, c2, t), (0.94f - (float) (t * 0.34)) * fadeMult);
                }
            }
        }
    }

    private void renderSolarSeraphWings(Location base, List<Player> viewers, CosmeticItem item,
                                        double backX, double backZ, double rightX, double rightZ,
                                        double sneakOffset, double phase, double scale, float fadeMult) {
        Color c1 = item.getPrimaryColor();
        Color c2 = item.getSecondaryColor();
        double[] yOffsets = {0.58, 0.10, -0.35};
        double[] tilts = {0.42, 0.05, -0.32};
        double[] lengths = {1.38, 1.22, 0.96};

        for (int pair = 0; pair < 3; pair++) {
            double flap = Math.sin(phase * 1.05 - pair * 0.55) * 0.28 + 0.26;
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i <= 9; i++) {
                    double t = i / 9.0;
                    double span = (0.15 + t * lengths[pair]) * scale;
                    double dy = yOffsets[pair] + Math.sin(tilts[pair]) * span + Math.sin(t * Math.PI) * 0.22 * scale;
                    double fold = 0.22 + Math.sin(flap) * span * 0.48;
                    double out = Math.cos(flap) * span;
                    spawnQuickDust(viewers,
                            base.getX() + backX * fold + rightX * (side * out),
                            base.getY() + 1.15 + sneakOffset + dy,
                            base.getZ() + backZ * fold + rightZ * (side * out),
                            ColorUtil.lerpColor(c1, c2, t), (0.86f - pair * 0.05f) * fadeMult);
                }
            }
        }
    }

    // ==========================================
    //               2. ПЛАЩИ (CLOAKS)
    // ==========================================

    private void renderCloak(Location base, List<Player> viewers, CosmeticItem item,
                             double backX, double backZ, double rightX, double rightZ,
                             double sneakOffset, double phase, boolean isMoving, double moveSpeed,
                             double scale, float fadeMult) {
        Color mainColor = item.getPrimaryColor();
        Color trimColor = item.getSecondaryColor();
        int rows = 11;
        int cols = 8;

        double billowMultiplier = 0.20 + moveSpeed * 0.14;

        for (int r = 0; r < rows; r++) {
            double v = r / (double) (rows - 1);
            double halfWidth = (0.27 + v * 0.21) * scale;
            double yDrop = v * 1.32 * scale * (1.0 - moveSpeed * 0.05);
            double wave = Math.sin(phase * 1.25 - v * 2.6) * (0.045 * v * (1.0 + moveSpeed * 0.4));

            for (int c = 0; c < cols; c++) {
                double u = (c / (double) (cols - 1)) * 2.0 - 1.0;
                double pleat = Math.cos(u * Math.PI * 3.0) * (0.025 * v);
                double backDist = 0.20 + (v * v * billowMultiplier) + wave + pleat - (u * u * 0.04);

                double px = base.getX() + backX * backDist + rightX * (u * halfWidth);
                double py = base.getY() + 1.40 + sneakOffset - yDrop;
                double pz = base.getZ() + backZ * backDist + rightZ * (u * halfWidth);

                boolean isBorder = (r == rows - 1) || (r == 0) || (c == 0 || c == cols - 1);
                Color pointColor;
                if (item.getShape() == EffectShape.STARLIGHT_CLOAK) {
                    boolean starTwinkle = ((r * 7 + c * 13 + (int) (tickCounter / 4)) % 12 == 0);
                    pointColor = starTwinkle ? Color.WHITE : (isBorder ? trimColor : ColorUtil.lerpColor(mainColor, trimColor, v * 0.45));
                } else if (item.getShape() == EffectShape.ROYAL_CLOAK) {
                    boolean centerEmblem = (r >= rows / 3 && r <= rows * 2 / 3 && Math.abs(u) < 0.22);
                    pointColor = (r == 0) ? Color.WHITE : ((r == rows - 1 || c == 0 || c == cols - 1 || centerEmblem) ? trimColor : mainColor);
                } else {
                    pointColor = isBorder ? trimColor : ColorUtil.lerpColor(mainColor, trimColor, v * 0.65);
                }

                spawnQuickDust(viewers, px, py, pz, pointColor, 0.80f * fadeMult);

                if (!isMoving && r == rows - 1 && c % 3 == 0 && tickCounter % 5 == 0 && item.getAccentParticle() != null) {
                    spawnAccent(viewers, item.getAccentParticle(), px, py, pz, 1, 0.04, 0.03, 0.04, 0.005);
                }
            }
        }
    }

    // ==========================================
    //          3. НИМБЫ И КОРОНЫ (HALOS)
    // ==========================================

    private void renderHaloRing(Location base, List<Player> viewers, CosmeticItem item,
                                double sneakOffset, double phase, boolean isMoving, double scale,
                                boolean sakura, float fadeMult) {
        double y = base.getY() + 2.08 + sneakOffset + Math.sin(phase * 0.9) * 0.035;
        double radius = 0.38 * scale;
        int points = 20;
        for (int i = 0; i < points; i++) {
            double ang = (2.0 * Math.PI * i / points) + phase * 0.35;
            double x = base.getX() + Math.cos(ang) * radius;
            double z = base.getZ() + Math.sin(ang) * radius;
            Color col = (i % 4 == 0) ? item.getSecondaryColor() : item.getPrimaryColor();
            spawnQuickDust(viewers, x, y, z, col, 0.76f * fadeMult);
        }
        if (!isMoving && sakura && tickCounter % 6 == 0) {
            double ang = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
            spawnAccent(viewers, Particle.CHERRY_LEAVES,
                    base.getX() + Math.cos(ang) * radius, y, base.getZ() + Math.sin(ang) * radius,
                    1, 0.03, 0.02, 0.03, 0.008);
        }
    }

    private void renderCrown(Location base, List<Player> viewers, CosmeticItem item,
                             double sneakOffset, double phase, double scale, boolean tiara, float fadeMult) {
        double baseY = base.getY() + 2.02 + sneakOffset;
        double radius = 0.36 * scale;
        int spikes = tiara ? 5 : 6;
        int totalPoints = spikes * 5;

        for (int i = 0; i < totalPoints; i++) {
            double frac = i / (double) totalPoints;
            double ang = frac * Math.PI * 2.0 + phase * 0.22;
            double spike = Math.abs(Math.sin(frac * Math.PI * spikes));
            double x = base.getX() + Math.cos(ang) * radius;
            double z = base.getZ() + Math.sin(ang) * radius;

            spawnQuickDust(viewers, x, baseY, z, item.getPrimaryColor(), 0.72f * fadeMult);
            double spikeY = baseY + spike * 0.23 * scale;
            boolean isGem = spike > 0.92;
            spawnQuickDust(viewers, x, spikeY, z,
                    isGem ? item.getSecondaryColor() : item.getPrimaryColor(),
                    (isGem ? 0.86f : 0.70f) * fadeMult);
        }
    }

    private void renderHorns(Location base, List<Player> viewers, CosmeticItem item,
                             double rightX, double rightZ, double backX, double backZ,
                             double sneakOffset, boolean isMoving, double scale, float fadeMult) {
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i <= 9; i++) {
                double t = i / 9.0;
                double sideDist = (0.20 + Math.sin(t * Math.PI * 0.78) * 0.28) * scale;
                double upDist = (t * 0.46) * scale;
                double curveForward = -Math.sin(t * Math.PI * 0.55) * 0.18 * scale;

                double hx = base.getX() + rightX * (side * sideDist) + backX * curveForward;
                double hy = base.getY() + 1.84 + sneakOffset + upDist;
                double hz = base.getZ() + rightZ * (side * sideDist) + backZ * curveForward;

                spawnQuickDust(viewers, hx, hy, hz,
                        ColorUtil.lerpColor(item.getSecondaryColor(), item.getPrimaryColor(), t),
                        (0.86f - (float) (t * 0.18)) * fadeMult);
                if (!isMoving && i == 9 && tickCounter % 4 == 0 && item.getAccentParticle() != null) {
                    spawnAccent(viewers, item.getAccentParticle(), hx, hy + 0.02, hz, 1, 0.01, 0.01, 0.01, 0.004);
                }
            }
        }
    }

    // --- 4 НОВЫЕ ФОРМЫ НИМБОВ / ГОЛОВЫ ---

    private void renderDoubleHalo(Location base, List<Player> viewers, CosmeticItem item,
                                  double sneakOffset, double phase, double scale, float fadeMult) {
        double cy = base.getY() + 2.12 + sneakOffset;
        double r = 0.42 * scale;
        for (int ring = 0; ring < 2; ring++) {
            double tilt = (ring == 0) ? 0.48 : -0.48;
            Color col = (ring == 0) ? item.getPrimaryColor() : item.getSecondaryColor();
            for (int i = 0; i < 16; i++) {
                double a = (2.0 * Math.PI * i / 16.0) + phase * (ring == 0 ? 0.5 : -0.5);
                double lx = Math.cos(a) * r;
                double ly = Math.sin(a) * Math.sin(tilt) * r;
                double lz = Math.sin(a) * Math.cos(tilt) * r;
                spawnQuickDust(viewers, base.getX() + lx, cy + ly, base.getZ() + lz, col, 0.74f * fadeMult);
            }
        }
    }

    private void renderCatEars(Location base, List<Player> viewers, CosmeticItem item,
                               double rightX, double rightZ, double backX, double backZ,
                               double sneakOffset, double scale, float fadeMult) {
        for (int side = -1; side <= 1; side += 2) {
            for (int s = 0; s <= 6; s++) {
                double t = s / 6.0;
                // Внешняя и внутренняя стороны треугольного ушка
                double outerSide = (0.14 + t * 0.14) * scale;
                double outerY = (t * 0.28) * scale;
                double innerSide = (0.34 - t * 0.06) * scale;
                double innerY = (t * 0.28) * scale;

                spawnQuickDust(viewers,
                        base.getX() + rightX * (side * outerSide) - backX * 0.04,
                        base.getY() + 1.92 + sneakOffset + outerY,
                        base.getZ() + rightZ * (side * outerSide) - backZ * 0.04,
                        item.getPrimaryColor(), 0.78f * fadeMult);
                spawnQuickDust(viewers,
                        base.getX() + rightX * (side * innerSide) - backX * 0.04,
                        base.getY() + 1.92 + sneakOffset + innerY,
                        base.getZ() + rightZ * (side * innerSide) - backZ * 0.04,
                        s == 3 ? item.getSecondaryColor() : item.getPrimaryColor(), 0.76f * fadeMult);
            }
        }
    }

    private void renderFloatingCrystalCrown(Location base, List<Player> viewers, CosmeticItem item,
                                            double sneakOffset, double phase, double scale, float fadeMult) {
        double cy = base.getY() + 2.08 + sneakOffset;
        double r = 0.44 * scale;
        for (int c = 0; c < 6; c++) {
            double ang = (2.0 * Math.PI * c / 6.0) + phase * 0.45;
            double bob = Math.sin(phase * 1.6 + c * 1.1) * 0.07;
            double x = base.getX() + Math.cos(ang) * r;
            double z = base.getZ() + Math.sin(ang) * r;
            spawnQuickDust(viewers, x, cy + bob + 0.10, z, item.getSecondaryColor(), 0.72f * fadeMult);
            spawnQuickDust(viewers, x, cy + bob, z, item.getPrimaryColor(), 0.90f * fadeMult);
            spawnQuickDust(viewers, x, cy + bob - 0.10, z, item.getSecondaryColor(), 0.72f * fadeMult);
        }
    }

    private void renderFlameCrest(Location base, List<Player> viewers, CosmeticItem item,
                                  double rightX, double rightZ, double backX, double backZ,
                                  double sneakOffset, double phase, double scale, float fadeMult) {
        for (int i = -4; i <= 4; i++) {
            double frac = i / 4.0;
            double height = (0.38 - Math.abs(frac) * 0.24 + Math.sin(phase * 2.2 + i) * 0.06) * scale;
            double shift = frac * 0.34 * scale;
            for (int h = 0; h <= 3; h++) {
                double ht = h / 3.0;
                spawnQuickDust(viewers,
                        base.getX() + rightX * shift - backX * (0.08 - Math.abs(frac) * 0.06),
                        base.getY() + 1.94 + sneakOffset + ht * height,
                        base.getZ() + rightZ * shift - backZ * (0.08 - Math.abs(frac) * 0.06),
                        ColorUtil.lerpColor(item.getPrimaryColor(), item.getSecondaryColor(), ht),
                        (0.84f - (float) (ht * 0.16)) * fadeMult);
            }
        }
    }

    // ==========================================
    //               4. АУРЫ (AURAS)
    // ==========================================

    private void renderDnaHelix(Location base, List<Player> viewers, Color c1, Color c2,
                                double phase, double scale, float fadeMult) {
        double radius = 0.85 * scale;
        int steps = 20;
        for (int i = 0; i < steps; i++) {
            double t = i / (double) (steps - 1);
            double y = base.getY() + 0.10 + t * 2.05;
            double angle = t * Math.PI * 2.8 + phase * 1.1;

            double x1 = base.getX() + Math.cos(angle) * radius;
            double z1 = base.getZ() + Math.sin(angle) * radius;
            double x2 = base.getX() + Math.cos(angle + Math.PI) * radius;
            double z2 = base.getZ() + Math.sin(angle + Math.PI) * radius;

            spawnQuickDust(viewers, x1, y, z1, c1, 0.82f * fadeMult);
            spawnQuickDust(viewers, x2, y, z2, c2, 0.82f * fadeMult);

            if (i % 4 == 0) {
                for (int b = 1; b <= 3; b++) {
                    double bt = b / 4.0;
                    spawnQuickDust(viewers, x1 + (x2 - x1) * bt, y, z1 + (z2 - z1) * bt, Color.WHITE, 0.65f * fadeMult);
                }
            }
        }
    }

    private void renderArcaneRune(Location base, List<Player> viewers, Color c1, Color c2,
                                  Particle accent, double phase, boolean isMoving, double scale, float fadeMult) {
        double y = base.getY() + 0.08;
        double radius = 1.28 * scale;

        for (int i = 0; i < 28; i++) {
            double ang = (2.0 * Math.PI * i / 28.0) + phase * 0.35;
            spawnQuickDust(viewers, base.getX() + Math.cos(ang) * radius, y, base.getZ() + Math.sin(ang) * radius,
                    c1, 0.78f * fadeMult);
        }

        for (int tri = 0; tri < 2; tri++) {
            double offset = tri * (Math.PI / 3.0) - phase * 0.35;
            for (int edge = 0; edge < 3; edge++) {
                double a1 = offset + edge * (2.0 * Math.PI / 3.0);
                double a2 = offset + ((edge + 1) % 3) * (2.0 * Math.PI / 3.0);
                double sx = Math.cos(a1) * radius * 0.95;
                double sz = Math.sin(a1) * radius * 0.95;
                double ex = Math.cos(a2) * radius * 0.95;
                double ez = Math.sin(a2) * radius * 0.95;
                for (int p = 0; p < 6; p++) {
                    double lt = p / 6.0;
                    spawnQuickDust(viewers,
                            base.getX() + sx + (ex - sx) * lt,
                            y + 0.02,
                            base.getZ() + sz + (ez - sz) * lt,
                            p == 0 ? Color.WHITE : c2, 0.74f * fadeMult);
                }
            }
        }
        if (!isMoving && accent != null && tickCounter % 4 == 0) {
            spawnAccent(viewers, accent, base.getX(), base.getY() + 0.9, base.getZ(), 2, 0.5, 0.4, 0.5, 0.15);
        }
    }

    private void renderVortexAura(Location base, List<Player> viewers, Color c1, Color c2,
                                  Particle accent, double phase, boolean isMoving, double scale,
                                  boolean tornado, float fadeMult) {
        for (int arm = 0; arm < 3; arm++) {
            double armOffset = arm * (2.0 * Math.PI / 3.0);
            for (int i = 0; i < 10; i++) {
                double t = ((i / 10.0) + (phase * 0.12)) % 1.0;
                double r = (tornado ? (0.35 + t * 0.98) : (0.98 - t * 0.35)) * scale;
                double ang = armOffset + t * Math.PI * 3.0 + phase * 0.8;
                double x = base.getX() + Math.cos(ang) * r;
                double y = base.getY() + 0.10 + t * 2.0;
                double z = base.getZ() + Math.sin(ang) * r;
                spawnQuickDust(viewers, x, y, z, ColorUtil.lerpColor(c1, c2, t), 0.82f * fadeMult);
                if (!isMoving && i == 5 && tickCounter % 4 == 0 && accent != null) {
                    spawnAccent(viewers, accent, x, y, z, 1, 0.04, 0.04, 0.04, 0.008);
                }
            }
        }
    }

    private void renderSoulAura(Location base, List<Player> viewers, Color c1, Color c2,
                                double phase, boolean isMoving, double scale, float fadeMult) {
        for (int i = 0; i < 4; i++) {
            double ang = phase * 0.75 + i * (Math.PI / 2.0);
            double r = (0.86 + Math.sin(phase + i) * 0.16) * scale;
            double y = base.getY() + 0.92 + Math.sin(phase * 1.3 + i * 1.5) * 0.52;
            double x = base.getX() + Math.cos(ang) * r;
            double z = base.getZ() + Math.sin(ang) * r;
            spawnQuickDust(viewers, x, y, z, c1, 0.92f * fadeMult);
            if (!isMoving && tickCounter % 2 == 0) {
                spawnAccent(viewers, Particle.SOUL_FIRE_FLAME, x, y + 0.04, z, 1, 0.02, 0.03, 0.02, 0.004);
            }
        }
    }

    // --- 3 НОВЫЕ ФОРМЫ АУР ---

    private void renderPentagramCircle(Location base, List<Player> viewers, Color c1, Color c2,
                                       double phase, double scale, float fadeMult) {
        double y = base.getY() + 0.08;
        double r = 1.25 * scale;
        for (int i = 0; i < 24; i++) {
            double ang = (2.0 * Math.PI * i / 24.0) + phase * 0.3;
            spawnQuickDust(viewers, base.getX() + Math.cos(ang) * r, y, base.getZ() + Math.sin(ang) * r, c1, 0.78f * fadeMult);
        }
        // Пятиконечная звезда внутри круга
        for (int v = 0; v < 5; v++) {
            double a1 = phase * 0.3 + v * (2.0 * Math.PI / 5.0);
            double a2 = phase * 0.3 + ((v + 2) % 5) * (2.0 * Math.PI / 5.0);
            double x1 = Math.cos(a1) * r * 0.94, z1 = Math.sin(a1) * r * 0.94;
            double x2 = Math.cos(a2) * r * 0.94, z2 = Math.sin(a2) * r * 0.94;
            for (int p = 0; p < 6; p++) {
                double t = p / 6.0;
                spawnQuickDust(viewers, base.getX() + x1 + (x2 - x1) * t, y + 0.02, base.getZ() + z1 + (z2 - z1) * t, c2, 0.74f * fadeMult);
            }
        }
    }

    private void renderGalaxySpiral(Location base, List<Player> viewers, Color c1, Color c2,
                                    double phase, double scale, float fadeMult) {
        double y = base.getY() + 0.14;
        for (int arm = 0; arm < 4; arm++) {
            double armOff = arm * (Math.PI / 2.0);
            for (int i = 1; i <= 8; i++) {
                double t = i / 8.0;
                double r = (0.25 + t * 1.20) * scale;
                double ang = armOff + t * 2.2 + phase * 0.65;
                spawnQuickDust(viewers,
                        base.getX() + Math.cos(ang) * r,
                        y + Math.sin(t * Math.PI) * 0.18,
                        base.getZ() + Math.sin(ang) * r,
                        ColorUtil.lerpColor(c1, c2, t), (0.86f - (float) (t * 0.2)) * fadeMult);
            }
        }
    }

    private void renderPulseRings(Location base, List<Player> viewers, Color c1, Color c2,
                                  double phase, double scale, float fadeMult) {
        for (int ring = 0; ring < 2; ring++) {
            double t = ((phase * 0.28) + ring * 0.5) % 1.0;
            double y = base.getY() + 0.12 + t * 1.95;
            double r = (0.55 + Math.sin(t * Math.PI) * 0.58) * scale;
            Color col = ColorUtil.lerpColor(c1, c2, t);
            for (int i = 0; i < 16; i++) {
                double ang = (2.0 * Math.PI * i / 16.0) + phase * 0.4;
                spawnQuickDust(viewers, base.getX() + Math.cos(ang) * r, y, base.getZ() + Math.sin(ang) * r, col, 0.76f * fadeMult);
            }
        }
    }

    // ==========================================
    //          5. ОРБИТЫ И СПУТНИКИ (ORBITS)
    // ==========================================

    private void renderAtomicRings(Location base, List<Player> viewers, Color c1, Color c2,
                                   Particle accent, double phase, boolean isMoving, double scale, float fadeMult) {
        double centerY = base.getY() + 1.06;
        double radius = 1.16 * scale;
        double[][] tilts = {
                {1.05, 0.0},
                {-1.05, Math.PI / 3.0},
                {0.25, 2.0 * Math.PI / 3.0}
        };

        for (int ring = 0; ring < tilts.length; ring++) {
            double tiltX = tilts[ring][0];
            double rotY = tilts[ring][1] + phase * 0.25;

            for (int p = 0; p < 16; p++) {
                double theta = (2.0 * Math.PI * p / 16.0) + phase * (1.2 + ring * 0.2);
                double lx = Math.cos(theta) * radius;
                double ly = Math.sin(theta) * Math.sin(tiltX) * radius * 0.75;
                double lz = Math.sin(theta) * Math.cos(tiltX) * radius;

                double rx = lx * Math.cos(rotY) - lz * Math.sin(rotY);
                double rz = lx * Math.sin(rotY) + lz * Math.cos(rotY);

                boolean isElectron = (p == 0);
                spawnQuickDust(viewers, base.getX() + rx, centerY + ly, base.getZ() + rz,
                        isElectron ? c2 : c1, (isElectron ? 1.10f : 0.68f) * fadeMult);
                if (!isMoving && isElectron && accent != null && tickCounter % 3 == 0) {
                    spawnAccent(viewers, accent, base.getX() + rx, centerY + ly, base.getZ() + rz, 1, 0.02, 0.02, 0.02, 0.008);
                }
            }
        }
    }

    private void renderFairyWisps(Location base, List<Player> viewers, Color c1, Color c2,
                                  Particle accent, double phase, boolean isMoving, double scale, float fadeMult) {
        for (int w = 0; w < 3; w++) {
            double offset = w * (2.0 * Math.PI / 3.0);
            for (int tail = 0; tail < 6; tail++) {
                double tp = phase * 1.15 - tail * 0.12;
                double r = (0.92 + Math.sin(tp * 1.5 + w) * 0.22) * scale;
                double x = base.getX() + Math.cos(tp + offset) * r;
                double y = base.getY() + 1.10 + Math.sin(tp * 2.1 + offset) * 0.52;
                double z = base.getZ() + Math.sin(tp + offset) * r;
                Color col = (w % 2 == 0) ? ColorUtil.lerpColor(c1, Color.WHITE, tail / 6.0) : c2;
                spawnQuickDust(viewers, x, y, z, col, (0.98f - tail * 0.12f) * fadeMult);
                if (!isMoving && tail == 0 && accent != null && tickCounter % 4 == 0) {
                    spawnAccent(viewers, accent, x, y, z, 1, 0.01, 0.01, 0.01, 0.0);
                }
            }
        }
    }

    // --- 2 НОВЫЕ ФОРМЫ ОРБИТ ---

    private void renderGuardianShields(Location base, List<Player> viewers, Color c1, Color c2,
                                       double phase, double scale, float fadeMult) {
        double r = 1.08 * scale;
        double cy = base.getY() + 1.05;
        for (int s = 0; s < 3; s++) {
            double ang = phase * 0.65 + s * (2.0 * Math.PI / 3.0);
            double cx = base.getX() + Math.cos(ang) * r;
            double cz = base.getZ() + Math.sin(ang) * r;
            double tanX = -Math.sin(ang);
            double tanZ = Math.cos(ang);
            // Ромбовидный энерго-щит
            double[][] pts = {{0, 0.28}, {0.20, 0}, {0, -0.28}, {-0.20, 0}, {0, 0}};
            for (int p = 0; p < pts.length; p++) {
                double dx = tanX * pts[p][0] * scale;
                double dz = tanZ * pts[p][0] * scale;
                double dy = pts[p][1] * scale;
                spawnQuickDust(viewers, cx + dx, cy + dy, cz + dz, p == 4 ? c2 : c1, (p == 4 ? 0.92f : 0.78f) * fadeMult);
            }
        }
    }

    private void renderMiniMeteors(Location base, List<Player> viewers, Color c1, Color c2,
                                   double phase, double scale, float fadeMult) {
        double r = 1.18 * scale;
        double cy = base.getY() + 1.12;
        for (int m = 0; m < 2; m++) {
            double tilt = (m == 0) ? 0.55 : -0.55;
            for (int tail = 0; tail < 7; tail++) {
                double a = phase * (m == 0 ? 1.25 : -1.15) - tail * 0.16 + m * Math.PI;
                double lx = Math.cos(a) * r;
                double ly = Math.sin(a) * Math.sin(tilt) * r;
                double lz = Math.sin(a) * Math.cos(tilt) * r;
                spawnQuickDust(viewers, base.getX() + lx, cy + ly, base.getZ() + lz,
                        ColorUtil.lerpColor(c2, c1, tail / 7.0), (1.02f - tail * 0.11f) * fadeMult);
            }
        }
    }

    private void renderYinYang(Location base, List<Player> viewers, Color c1, Color c2,
                               double phase, double scale, float fadeMult) {
        double r = 1.0 * scale;
        for (int orb = 0; orb < 2; orb++) {
            Color col = orb == 0 ? c1 : c2;
            double sideShift = orb * Math.PI;
            for (int tail = 0; tail < 8; tail++) {
                double tp = phase * 1.35 - tail * 0.10;
                double x = base.getX() + Math.cos(tp + sideShift) * r;
                double y = base.getY() + 1.05 + Math.sin(tp * 2.0 + sideShift) * 0.42;
                double z = base.getZ() + Math.sin(tp + sideShift) * r;
                spawnQuickDust(viewers, x, y, z, col, (1.02f - tail * 0.09f) * fadeMult);
            }
        }
    }

    private void renderPlanetaryOrbit(Location base, List<Player> viewers, Color c1, Color c2,
                                      double phase, double scale, float fadeMult) {
        double[] radii = {0.65 * scale, 1.05 * scale, 1.45 * scale};
        double[] speeds = {1.5, -1.0, 0.65};
        double[] heights = {1.35, 1.05, 0.75};
        Color[] cols = {c1, c2, Color.fromRGB(167, 139, 250)};

        for (int p = 0; p < 3; p++) {
            double ang = phase * speeds[p] + p * 2.1;
            double px = base.getX() + Math.cos(ang) * radii[p];
            double py = base.getY() + heights[p];
            double pz = base.getZ() + Math.sin(ang) * radii[p];

            spawnQuickDust(viewers, px, py, pz, cols[p], 1.12f * fadeMult);
            spawnQuickDust(viewers, px + 0.06, py + 0.05, pz, Color.WHITE, 0.68f * fadeMult);
            for (int t = 1; t <= 4; t++) {
                double ta = ang - Math.signum(speeds[p]) * t * 0.20;
                spawnQuickDust(viewers, base.getX() + Math.cos(ta) * radii[p], py, base.getZ() + Math.sin(ta) * radii[p],
                        cols[p], 0.62f * fadeMult);
            }
        }
    }

    // ==========================================
    //            6. СЛЕДЫ ШАГОВ (TRAILS)
    // ==========================================

    private void renderFootTrail(Location base, List<Player> viewers, CosmeticItem item,
                                 double backX, double backZ, double rightX, double rightZ,
                                 double phase, boolean isMoving) {
        if (!isMoving) {
            return;
        }
        double y = base.getY() + 0.12;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();

        switch (item.getShape()) {
            case TRAIL_RAINBOW -> {
                for (int b = -2; b <= 2; b++) {
                    float hue = (float) (((phase * 0.08) + (b + 2) * 0.14) % 1.0);
                    Color rainbow = ColorUtil.hsbColor(hue, 0.85f, 1.0f);
                    double sx = base.getX() + backX * 0.32 + rightX * (b * 0.15);
                    double sz = base.getZ() + backZ * 0.32 + rightZ * (b * 0.15);
                    spawnQuickDust(viewers, sx, y, sz, rainbow, 0.85f);
                }
            }
            case TRAIL_NOTES -> {
                double sx = base.getX() + backX * 0.25 + rnd.nextDouble(-0.28, 0.28);
                double sz = base.getZ() + backZ * 0.25 + rnd.nextDouble(-0.28, 0.28);
                spawnQuickDust(viewers, sx, y, sz, item.getPrimaryColor(), 0.82f);
                spawnAccent(viewers, Particle.NOTE, sx, y + 0.25, sz, 1, 0.18, 0.12, 0.18, 1.0);
            }
            case TRAIL_HEARTS -> {
                double sx = base.getX() + backX * 0.28 + rnd.nextDouble(-0.24, 0.24);
                double sz = base.getZ() + backZ * 0.28 + rnd.nextDouble(-0.24, 0.24);
                spawnQuickDust(viewers, sx, y, sz, item.getPrimaryColor(), 0.85f);
                if (tickCounter % 2 == 0) {
                    spawnAccent(viewers, Particle.HEART, sx, y + 0.22, sz, 1, 0.14, 0.1, 0.14, 0.01);
                }
            }
            default -> {
                for (int i = 0; i < 2; i++) {
                    double sx = base.getX() + backX * 0.25 + rnd.nextDouble(-0.26, 0.26);
                    double sz = base.getZ() + backZ * 0.25 + rnd.nextDouble(-0.26, 0.26);
                    spawnQuickDust(viewers, sx, y, sz, (i == 0) ? item.getSecondaryColor() : item.getPrimaryColor(), 0.85f);
                }
                if (item.getAccentParticle() != null) {
                    spawnAccent(viewers, item.getAccentParticle(),
                            base.getX() + backX * 0.25, y + 0.10, base.getZ() + backZ * 0.25,
                            1, 0.20, 0.06, 0.20, 0.015);
                }
            }
        }
    }

    // ==========================================
    //       7. ЭФФЕКТЫ УБИЙСТВА (KILL_EFFECTS)
    // ==========================================

    public void triggerKillEffect(Player killer, Location victimLocation) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(killer);
        if (profile.isPaused()) {
            return;
        }
        String killId = profile.getEquippedId(CosmeticCategory.KILL_EFFECTS);
        if (killId == null) {
            return;
        }
        CosmeticItem item = plugin.getCosmeticManager().getById(killId);
        if (item == null || !plugin.getCosmeticManager().hasAccess(killer, item)) {
            return;
        }
        playKillEffect(killer, victimLocation.clone(), item, false);
    }

    public void playKillEffect(Player owner, Location center, CosmeticItem item, boolean previewSelfOnly) {
        World world = center.getWorld();
        if (world == null) return;

        double maxDist = plugin.getConfig().getDouble("settings.view-distance", 48.0);
        List<Player> viewers = previewSelfOnly
                ? List.of(owner)
                : collectViewers(owner, plugin.getProfileManager().getOrCreate(owner), maxDist * maxDist, true);
        if (viewers.isEmpty()) return;

        switch (item.getShape()) {
            case KILL_LIGHTNING -> {
                if (!previewSelfOnly) {
                    world.strikeLightningEffect(center);
                } else {
                    owner.playSound(center, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.2f);
                }
                new BukkitRunnable() {
                    int step = 0;

                    @Override
                    public void run() {
                        if (step >= 9) {
                            cancel();
                            return;
                        }
                        double r = 0.4 + step * 0.44;
                        for (int i = 0; i < 22; i++) {
                            double ang = 2.0 * Math.PI * i / 22.0;
                            double x = center.getX() + Math.cos(ang) * r;
                            double z = center.getZ() + Math.sin(ang) * r;
                            spawnQuickDust(viewers, x, center.getY() + 0.15, z, item.getPrimaryColor(), 1.05f);
                            if (i % 3 == 0) {
                                spawnAccent(viewers, Particle.ELECTRIC_SPARK, x, center.getY() + 0.25, z, 2, 0.05, 0.1, 0.05, 0.05);
                            }
                        }
                        step++;
                    }
                }.runTaskTimer(plugin, 0L, 2L);
            }
            case KILL_SOUL_ASCEND -> {
                for (Player v : viewers) {
                    v.playSound(center, Sound.PARTICLE_SOUL_ESCAPE, 1.0f, 0.8f);
                }
                new BukkitRunnable() {
                    int step = 0;

                    @Override
                    public void run() {
                        if (step >= 16) {
                            cancel();
                            return;
                        }
                        double t = step / 15.0;
                        double y = center.getY() + 0.2 + t * 3.8;
                        double r = (1.0 - t * 0.7) * 0.95;
                        for (int arm = 0; arm < 3; arm++) {
                            double ang = step * 0.65 + arm * (2.0 * Math.PI / 3.0);
                            double x = center.getX() + Math.cos(ang) * r;
                            double z = center.getZ() + Math.sin(ang) * r;
                            spawnQuickDust(viewers, x, y, z, item.getPrimaryColor(), 1.05f);
                            spawnAccent(viewers, Particle.SOUL_FIRE_FLAME, x, y, z, 2, 0.03, 0.03, 0.03, 0.01);
                        }
                        if (step == 15) {
                            spawnAccent(viewers, Particle.END_ROD, center.getX(), y, center.getZ(), 18, 0.2, 0.2, 0.2, 0.08);
                        }
                        step++;
                    }
                }.runTaskTimer(plugin, 0L, 2L);
            }
            case KILL_SUPERNOVA -> {
                for (Player v : viewers) {
                    v.playSound(center, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.9f, 1.35f);
                }
                new BukkitRunnable() {
                    int step = 0;

                    @Override
                    public void run() {
                        if (step >= 10) {
                            cancel();
                            return;
                        }
                        double radius = 0.35 + step * 0.32;
                        for (int i = 0; i < 28; i++) {
                            double phi = Math.acos(1 - 2.0 * (i + 0.5) / 28.0);
                            double theta = Math.PI * (1 + Math.sqrt(5)) * i + step * 0.4;
                            double sx = center.getX() + radius * Math.sin(phi) * Math.cos(theta);
                            double sy = center.getY() + 1.0 + radius * Math.cos(phi);
                            double sz = center.getZ() + radius * Math.sin(phi) * Math.sin(theta);
                            spawnQuickDust(viewers, sx, sy, sz,
                                    (i % 2 == 0) ? item.getPrimaryColor() : item.getSecondaryColor(), 1.05f);
                        }
                        step++;
                    }
                }.runTaskTimer(plugin, 0L, 2L);
            }
            default -> {
                for (Player v : viewers) {
                    v.playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 1.15f);
                }
                new BukkitRunnable() {
                    int step = 0;

                    @Override
                    public void run() {
                        if (step >= 12) {
                            cancel();
                            return;
                        }
                        double r = 0.3 + step * 0.28;
                        double y = center.getY() + 0.3 + Math.sin(step * 0.25) * 1.2;
                        for (int i = 0; i < 18; i++) {
                            double ang = (2.0 * Math.PI * i / 18.0) + step * 0.3;
                            double x = center.getX() + Math.cos(ang) * r;
                            double z = center.getZ() + Math.sin(ang) * r;
                            spawnQuickDust(viewers, x, y, z, item.getPrimaryColor(), 1.0f);
                            if (i % 4 == 0) {
                                spawnAccent(viewers, Particle.CHERRY_LEAVES, x, y + 0.2, z, 2, 0.15, 0.15, 0.15, 0.02);
                            }
                        }
                        step++;
                    }
                }.runTaskTimer(plugin, 0L, 2L);
            }
        }
    }

    /**
     * В клиенте Minecraft (DustParticleBase) время жизни частицы умножается на её scale!
     * При компактном scale (0.42f .. 0.85f) и переходе DUST_COLOR_TRANSITION частица испаряется
     * в ~2.5 раза быстрее обычной крупной пыли, сохраняя сочный оригинальный партикловый стиль без грязного шлейфа!
     */
    private void spawnQuickDust(List<Player> viewers, double x, double y, double z, Color color, float size) {
        float clampedSize = Math.max(0.24f, Math.min(1.05f, size));
        Particle.DustTransition dust = new Particle.DustTransition(color, color, clampedSize);
        for (Player viewer : viewers) {
            viewer.spawnParticle(Particle.DUST_COLOR_TRANSITION, x, y, z, 1, 0.0, 0.0, 0.0, 0.0, dust);
        }
    }

    private void spawnAccent(List<Player> viewers, Particle particle,
                             double x, double y, double z,
                             int count, double ox, double oy, double oz, double extra) {
        if (particle == Particle.REDSTONE || particle == Particle.DUST_COLOR_TRANSITION) {
            spawnQuickDust(viewers, x, y, z, Color.WHITE, 0.75f);
            return;
        }
        // Сдерживаем лишний разлёт искр, чтобы эффекты не рассеивались по округе
        double clampedExtra = Math.min(extra, 0.008);
        double clampedOx = Math.min(ox, 0.06);
        double clampedOy = Math.min(oy, 0.06);
        double clampedOz = Math.min(oz, 0.06);
        for (Player viewer : viewers) {
            viewer.spawnParticle(particle, x, y, z, count, clampedOx, clampedOy, clampedOz, clampedExtra);
        }
    }
}
