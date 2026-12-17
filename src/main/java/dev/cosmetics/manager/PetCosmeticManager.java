package dev.cosmetics.manager;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.PetNameColor;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Axolotl;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Cat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fox;
import org.bukkit.entity.Frog;
import org.bukkit.entity.Goat;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mob;
import org.bukkit.entity.MushroomCow;
import org.bukkit.entity.Panda;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Player;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Wolf;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Менеджер маленьких (baby/mini) питомцев:
 * - Все возрастные животные (коровка, пчёлка, грибная коровка, лисичка, волчонок, котёнок,
 *   аксолотль, панда, овечка, кролик, козочка, черепашка, нюхач, белый медвежонок) спавнятся
 *   СТРОГО маленькими детёнышами (setBaby() + setAgeLock(true)), а слаймы/магма-кубики — размера 1!
 * - Не имеют коллизий (не толкают игроков и не мешают ударам), бессмертны, бесшумны и плавно бегут/порхают рядом.
 * - Всегда видны окружающим (даже во время боёв), а для самого игрока скрываются при выключенном виде от 1-го лица.
 */
public class PetCosmeticManager {

    public static final String PET_TAG = "cosmetics_pro_mini_pet";

    private record PreviewPet(CosmeticItem item, long expiresAt) {}

    private static final class ActivePet {
        private final String cosmeticId;
        private Entity entity;
        private final Set<UUID> hiddenFrom = new HashSet<>();

        private ActivePet(String cosmeticId, Entity entity) {
            this.cosmeticId = cosmeticId;
            this.entity = entity;
        }

        private void remove() {
            if (entity != null) {
                entity.remove();
                entity = null;
            }
            hiddenFrom.clear();
        }
    }

    private final CosmeticsPlugin plugin;
    private final Map<UUID, ActivePet> activePets = new ConcurrentHashMap<>();
    private final Map<UUID, PreviewPet> previewPets = new ConcurrentHashMap<>();
    private BukkitTask petTask;
    private long tickCounter = 0;

    public PetCosmeticManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
        cleanupOrphanPets();
        startTicker();
    }

    public void startTicker() {
        if (petTask != null) {
            petTask.cancel();
            petTask = null;
        }
        petTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllPets, 2L, 2L);
    }

    public void shutdown() {
        if (petTask != null) {
            petTask.cancel();
            petTask = null;
        }
        for (ActivePet pet : activePets.values()) {
            pet.remove();
        }
        activePets.clear();
        previewPets.clear();
        cleanupOrphanPets();
    }

    public void cleanupOrphanPets() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getScoreboardTags().contains(PET_TAG)) {
                    entity.remove();
                }
            }
        }
    }

    public boolean isCosmeticPet(Entity entity) {
        return entity != null && entity.getScoreboardTags().contains(PET_TAG);
    }

    public void startPreview(Player player, CosmeticItem item) {
        previewPets.put(player.getUniqueId(), new PreviewPet(item, System.currentTimeMillis() + 6000L));
    }

    public void despawnPet(UUID ownerUuid) {
        previewPets.remove(ownerUuid);
        ActivePet removed = activePets.remove(ownerUuid);
        if (removed != null) {
            removed.remove();
        }
    }

    private void tickAllPets() {
        tickCounter++;
        double phase = tickCounter * 0.14;
        boolean hideInvisible = plugin.getConfig().getBoolean("settings.hide-when-invisible", true);
        long now = System.currentTimeMillis();

        for (Player owner : Bukkit.getOnlinePlayers()) {
            UUID uuid = owner.getUniqueId();

            // Отключение питомцев в режиме спектатора или невидимости
            if (!owner.isValid() || owner.isDead()
                    || (hideInvisible && (owner.getGameMode() == GameMode.SPECTATOR
                    || owner.hasPotionEffect(PotionEffectType.INVISIBILITY)))) {
                ActivePet active = activePets.remove(uuid);
                if (active != null) {
                    active.remove();
                }
                continue;
            }

            PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(owner);
            PreviewPet preview = previewPets.get(uuid);
            CosmeticItem targetItem = null;
            boolean previewOnly = false;

            if (preview != null) {
                if (now > preview.expiresAt()) {
                    previewPets.remove(uuid);
                } else {
                    targetItem = preview.item();
                    previewOnly = true;
                }
            }

            if (targetItem == null && !profile.isPaused()) {
                String eqId = profile.getEquippedId(CosmeticCategory.PETS);
                if (eqId != null) {
                    CosmeticItem candidate = plugin.getCosmeticManager().getById(eqId);
                    if (candidate != null && candidate.getCategory() == CosmeticCategory.PETS) {
                        targetItem = candidate;
                    }
                }
            }

            if (targetItem == null || targetItem.getPetEntityType() == null) {
                ActivePet active = activePets.remove(uuid);
                if (active != null) {
                    active.remove();
                }
                continue;
            }

            ActivePet active = activePets.get(uuid);
            if (active == null || active.entity == null || !active.entity.isValid()
                    || active.entity.getWorld() != owner.getWorld()
                    || !active.cosmeticId.equalsIgnoreCase(targetItem.getId())) {
                if (active != null) {
                    active.remove();
                }
                Location spawnLoc = computeDesiredPetLocation(owner, targetItem, phase);
                Entity spawned = spawnMiniPetEntity(owner, spawnLoc, targetItem);
                if (spawned == null) {
                    continue;
                }
                active = new ActivePet(targetItem.getId(), spawned);
                activePets.put(uuid, active);
            }

            updatePetVisibility(owner, profile, active, previewOnly);
            updatePetDisplayName(owner, profile, active.entity, targetItem, phase);
            movePetSmoothly(owner, active.entity, targetItem, phase);

            // Милые редкие частицы у питомца (пыльца у пчёлки, сердечки/звёздочки)
            if (targetItem.getAccentParticle() != null && tickCounter % 12 == 0) {
                Location pLoc = active.entity.getLocation().add(0, 0.35, 0);
                owner.spawnParticle(targetItem.getAccentParticle(), pLoc, 1, 0.12, 0.12, 0.12, 0.01);
            }
        }
    }

    private void updatePetDisplayName(Player owner, PlayerCosmeticProfile profile,
                                      Entity pet, CosmeticItem item, double phase) {
        String custom = profile.getPetName();
        String baseName = (custom != null && !custom.isBlank())
                ? custom
                : org.bukkit.ChatColor.stripColor(ColorUtil.color(item.getDisplayName()));
        PetNameColor colorPreset = PetNameColor.fromId(profile.getPetNameColorId());
        String formatted = colorPreset.formatName(baseName, phase);
        if (!formatted.equals(pet.getCustomName())) {
            pet.setCustomName(formatted);
        }
    }

    private void updatePetVisibility(Player owner, PlayerCosmeticProfile ownerProfile,
                                     ActivePet active, boolean previewOnly) {
        Entity pet = active.entity;
        for (Player viewer : pet.getWorld().getPlayers()) {
            UUID vid = viewer.getUniqueId();
            boolean shouldSee;
            if (vid.equals(owner.getUniqueId())) {
                shouldSee = previewOnly || ownerProfile.isSelfView();
            } else if (previewOnly) {
                shouldSee = false;
            } else {
                PlayerCosmeticProfile vProf = plugin.getProfileManager().getOrCreate(viewer);
                shouldSee = vProf.isSeeOthers() && viewer.canSee(owner);
            }

            if (shouldSee) {
                if (active.hiddenFrom.remove(vid)) {
                    viewer.showEntity(plugin, pet);
                }
            } else {
                if (active.hiddenFrom.add(vid)) {
                    viewer.hideEntity(plugin, pet);
                }
            }
        }
    }

    private Location computeDesiredPetLocation(Player owner, CosmeticItem item, double phase) {
        Location ownerLoc = owner.getLocation();
        double yawRad = Math.toRadians(ownerLoc.getYaw());
        // Позиция справа-сзади от хозяина на комфортной дистанции ~1.25 блока
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double backX = Math.sin(yawRad);
        double backZ = -Math.cos(yawRad);

        double targetX = ownerLoc.getX() + rightX * 1.05 + backX * 0.65;
        double targetZ = ownerLoc.getZ() + rightZ * 1.05 + backZ * 0.65;
        double targetY;

        if (item.isPetFlying()) {
            targetY = ownerLoc.getY() + 1.15 + Math.sin(phase * 1.4) * 0.18;
        } else {
            targetY = resolveGroundY(ownerLoc.getWorld(), targetX, ownerLoc.getY(), targetZ);
        }

        Location loc = new Location(ownerLoc.getWorld(), targetX, targetY, targetZ);
        loc.setYaw(ownerLoc.getYaw());
        loc.setPitch(0f);
        return loc;
    }

    private double resolveGroundY(World world, double x, double refY, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int startY = (int) Math.floor(refY + 1.2);
        for (int y = startY; y >= startY - 3; y--) {
            Block block = world.getBlockAt(bx, y, bz);
            if (block.getType().isSolid()) {
                Block above = world.getBlockAt(bx, y + 1, bz);
                if (!above.getType().isSolid()) {
                    return y + 1.0;
                }
            }
        }
        return refY;
    }

    private void movePetSmoothly(Player owner, Entity pet, CosmeticItem item, double phase) {
        Location target = computeDesiredPetLocation(owner, item, phase);
        Location cur = pet.getLocation();

        double distSq = cur.distanceSquared(target);
        if (distSq > 100.0) {
            pet.teleport(target);
            return;
        }

        if (distSq > 0.025) {
            double stepFactor = item.isPetFlying() ? 0.36 : 0.42;
            double nx = cur.getX() + (target.getX() - cur.getX()) * stepFactor;
            double ny = cur.getY() + (target.getY() - cur.getY()) * (item.isPetFlying() ? 0.32 : 0.55);
            double nz = cur.getZ() + (target.getZ() - cur.getZ()) * stepFactor;

            // Малыш поворачивает мордочку по направлению движения!
            float lookYaw = (float) Math.toDegrees(Math.atan2(-(target.getX() - cur.getX()), target.getZ() - cur.getZ()));
            Location stepLoc = new Location(cur.getWorld(), nx, ny, nz, lookYaw, 0f);
            pet.teleport(stepLoc);
        } else {
            // Когда стоит рядом — смотрит на своего хозяина!
            double dx = owner.getLocation().getX() - cur.getX();
            double dz = owner.getLocation().getZ() - cur.getZ();
            float yawToOwner = (float) Math.toDegrees(Math.atan2(-dx, dz));
            if (item.isPetFlying()) {
                Location hover = cur.clone();
                hover.setY(target.getY());
                hover.setYaw(yawToOwner);
                pet.teleport(hover);
            } else {
                pet.setRotation(yawToOwner, 0f);
            }
        }
        pet.setVelocity(new Vector(0, 0, 0));
    }

    private Entity spawnMiniPetEntity(Player owner, Location loc, CosmeticItem item) {
        World world = loc.getWorld();
        if (world == null || item.getPetEntityType() == null || item.getPetEntityType().getEntityClass() == null) {
            return null;
        }

        // На сложности Peaceful моб Slime не спавнится сервером — рендерим его через мини-стойку со Slime Block!
        if ((item.getPetEntityType() == EntityType.SLIME || item.getPetEntityType() == EntityType.MAGMA_CUBE)
                && world.getDifficulty() == Difficulty.PEACEFUL) {
            Material headMat = item.getPetEntityType() == EntityType.MAGMA_CUBE ? Material.MAGMA_BLOCK : Material.SLIME_BLOCK;
            return world.spawn(loc, ArmorStand.class, stand -> {
                stand.setPersistent(false);
                stand.addScoreboardTag(PET_TAG);
                stand.setInvulnerable(true);
                stand.setSilent(true);
                stand.setGravity(false);
                stand.setInvisible(true);
                stand.setSmall(true);
                stand.setMarker(true);
                stand.setBasePlate(false);
                stand.setCustomName(ColorUtil.color(item.getDisplayName()));
                stand.setCustomNameVisible(true);
                if (stand.getEquipment() != null) {
                    stand.getEquipment().setHelmet(new org.bukkit.inventory.ItemStack(headMat));
                }
            });
        }

        Class<? extends Entity> clazz = item.getPetEntityType().getEntityClass();
        return world.spawn(loc, clazz, entity -> {
            entity.setPersistent(false);
            entity.addScoreboardTag(PET_TAG);
            entity.setInvulnerable(true);
            entity.setSilent(true);
            entity.setGravity(false);
            entity.setCustomName(ColorUtil.color(item.getDisplayName()));
            entity.setCustomNameVisible(true);

            if (entity instanceof LivingEntity living) {
                living.setCollidable(false);
                living.setRemoveWhenFarAway(false);
                living.setCanPickupItems(false);
            }
            if (entity instanceof Mob mob) {
                mob.setAware(false);
                mob.setTarget(null);
            }

            // ГЛАВНОЕ ТРЕБОВАНИЕ: обязательно маленькие (baby / size 1)!
            if (entity instanceof Ageable ageable) {
                ageable.setBaby();
                ageable.setAge(-24000);
                ageable.setAgeLock(true);
            }
            if (entity instanceof Slime slime) {
                slime.setSize(1);
            }
            if (entity instanceof MagmaCube cube) {
                cube.setSize(1);
            }

            applyVariantCustomization(entity, item.getPetVariant());
        });
    }

    private void applyVariantCustomization(Entity entity, String rawVariant) {
        String v = rawVariant != null ? rawVariant.trim().toUpperCase() : "";

        if (entity instanceof Bee bee) {
            bee.setAnger(0);
            bee.setHasStung(false);
            bee.setHasNectar(v.equals("NECTAR") || v.isEmpty());
        } else if (entity instanceof MushroomCow mooshroom && !v.isEmpty()) {
            try {
                mooshroom.setVariant(MushroomCow.Variant.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Fox fox && !v.isEmpty()) {
            try {
                fox.setFoxType(Fox.Type.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Axolotl axolotl && !v.isEmpty()) {
            try {
                axolotl.setVariant(Axolotl.Variant.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Sheep sheep && !v.isEmpty()) {
            try {
                sheep.setColor(DyeColor.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Wolf wolf) {
            wolf.setAngry(false);
            if (!v.isEmpty()) {
                try {
                    wolf.setCollarColor(DyeColor.valueOf(v));
                } catch (IllegalArgumentException ignored) {}
            }
        } else if (entity instanceof Cat cat && !v.isEmpty()) {
            try {
                cat.setCatType(Cat.Type.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Rabbit rabbit && !v.isEmpty()) {
            try {
                rabbit.setRabbitType(Rabbit.Type.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Frog frog && !v.isEmpty()) {
            try {
                frog.setVariant(Frog.Variant.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Parrot parrot && !v.isEmpty()) {
            try {
                parrot.setVariant(Parrot.Variant.valueOf(v));
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Panda panda && !v.isEmpty()) {
            try {
                Panda.Gene gene = Panda.Gene.valueOf(v);
                panda.setMainGene(gene);
                panda.setHiddenGene(gene);
            } catch (IllegalArgumentException ignored) {}
        } else if (entity instanceof Goat goat) {
            goat.setLeftHorn(true);
            goat.setRightHorn(true);
        } else if (entity instanceof Allay allay) {
            allay.setCanDuplicate(false);
        }
    }
}
