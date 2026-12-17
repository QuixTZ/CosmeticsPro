package dev.cosmetics.listener;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.hook.PlaceholderHook;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.PlayerCosmeticProfile;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityEnterBlockEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerUnleashEntityEvent;
import org.bukkit.event.server.PluginEnableEvent;

public class CosmeticsListener implements Listener {

    private final CosmeticsPlugin plugin;

    public CosmeticsListener(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPluginEnable(PluginEnableEvent event) {
        if ("PlaceholderAPI".equalsIgnoreCase(event.getPlugin().getName())) {
            PlaceholderHook.tryRegister(plugin);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        plugin.getArmorManager().clearCosmeticArmor(player);
        if (!profile.isPaused()) {
            String armorId = profile.getEquippedId(CosmeticCategory.ARMOR);
            if (armorId != null) {
                CosmeticItem item = plugin.getCosmeticManager().getById(armorId);
                if (item != null) {
                    plugin.getArmorManager().applyArmor(player, item);
                }
            }
        }
        plugin.getTitleManager().updatePlayer(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        plugin.getArmorManager().clearCosmeticArmor(player);
        plugin.getArmorManager().removePlayerCache(player.getUniqueId());
        plugin.getPetManager().despawnPet(player.getUniqueId());
        plugin.getTitleManager().handlePlayerQuit(player);
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player.getUniqueId(), player.getName());
        plugin.getProfileManager().saveProfile(profile);
        plugin.getParticleRenderer().removePlayerCache(player.getUniqueId());
        plugin.getGuiManager().clearFilter(player.getUniqueId());
        plugin.getCaseGuiManager().clearPending(player.getUniqueId());
        plugin.getCaseManager().handlePlayerQuit(player.getUniqueId());
    }

    @EventHandler
    public void onArmorClick(InventoryClickEvent event) {
        if (plugin.getArmorManager().isCosmeticArmor(event.getCurrentItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onArmorDrop(PlayerDropItemEvent event) {
        if (plugin.getArmorManager().isCosmeticArmor(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    // =========================================================
    //        ПОЛНАЯ ЗАЩИТА КОСМЕТИЧЕСКИХ МИНИ-ПИТОМЦЕВ
    // =========================================================

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPetDamage(EntityDamageEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPetInteract(PlayerInteractEntityEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getRightClicked())) {
            // Не даём кормить, доить коровку, сажать на поводок или менять возраст!
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPetShear(PlayerShearEntityEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPetTarget(EntityTargetEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())
                || (event.getTarget() != null && plugin.getPetManager().isCosmeticPet(event.getTarget()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBeeEnterBlock(EntityEnterBlockEvent event) {
        // Чтобы мини-пчёлка не залезала в ульи на спавне!
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPetBreed(EntityBreedEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPetTransform(EntityTransformEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPetCombust(EntityCombustEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPetUnleash(PlayerUnleashEntityEvent event) {
        if (plugin.getPetManager().isCosmeticPet(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerKill(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            plugin.getParticleRenderer().triggerKillEffect(killer, victim.getLocation());
        }
    }
}
