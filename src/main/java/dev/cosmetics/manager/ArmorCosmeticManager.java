package dev.cosmetics.manager;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Визуальная пакетная броня (sendEquipmentChange):
 * - Броня НЕ надевается в реальный инвентарь игрока!
 * - Не даёт достижений, не даёт защиты и НЕ перекрывает экран оверлеем тыквы от 1-го лица.
 * - Всегда видна окружающим (и скрыта для себя от 1-го лица по умолчанию).
 */
public class ArmorCosmeticManager {

    private final CosmeticsPlugin plugin;
    private final Set<UUID> activeVisualOwners = ConcurrentHashMap.newKeySet();
    private long tickCount = 0;

    public ArmorCosmeticManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isCosmeticArmor(ItemStack item) {
        return false;
    }

    public void applyArmor(Player player, CosmeticItem item) {
        if (player == null || !player.isOnline()) return;
        if (item == null || item.getCategory() != CosmeticCategory.ARMOR) {
            clearCosmeticArmor(player);
            return;
        }
        activeVisualOwners.add(player.getUniqueId());
        sendEquipmentPackets(player, item, System.currentTimeMillis() / 90.0);
    }

    public void clearCosmeticArmor(Player player) {
        if (player == null || !player.isOnline()) return;
        if (!activeVisualOwners.remove(player.getUniqueId())) {
            return;
        }
        // Возвращаем всем зрителям реальную экипировку игрока (обычно пустые слоты в лобби)
        Map<EquipmentSlot, ItemStack> realEquip = captureRealArmor(player);
        for (Player viewer : player.getWorld().getPlayers()) {
            viewer.sendEquipmentChange(player, realEquip);
        }
    }

    public void removePlayerCache(UUID uuid) {
        activeVisualOwners.remove(uuid);
    }

    public void updateArmorTick(Player player, double phase) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        if (profile.isPaused()) {
            clearCosmeticArmor(player);
            return;
        }

        String eqId = profile.getEquippedId(CosmeticCategory.ARMOR);
        if (eqId == null) {
            clearCosmeticArmor(player);
            return;
        }

        CosmeticItem item = plugin.getCosmeticManager().getById(eqId);
        if (item == null || item.getCategory() != CosmeticCategory.ARMOR) {
            clearCosmeticArmor(player);
            return;
        }

        activeVisualOwners.add(player.getUniqueId());
        tickCount++;
        // Для радужной брони обновляем каждый тик, для обычной — периодически для новых зрителей
        if (item.isRainbowArmor() || (tickCount % 10 == 0)) {
            sendEquipmentPackets(player, item, phase);
        }
    }

    private void sendEquipmentPackets(Player owner, CosmeticItem item, double phase) {
        Color color = item.isRainbowArmor()
                ? ColorUtil.hsbColor((float) ((phase * 0.05) % 1.0), 0.88f, 1.0f)
                : item.getPrimaryColor();

        Map<EquipmentSlot, ItemStack> visualMap = captureRealArmor(owner);
        if (item.getHelmet() != null) {
            visualMap.put(EquipmentSlot.HEAD, buildVisualPiece(item.getHelmet(), item.getDisplayName(), color));
        }
        if (item.getChestplate() != null) {
            visualMap.put(EquipmentSlot.CHEST, buildVisualPiece(item.getChestplate(), item.getDisplayName(), color));
        }
        if (item.getLeggings() != null) {
            visualMap.put(EquipmentSlot.LEGS, buildVisualPiece(item.getLeggings(), item.getDisplayName(), color));
        }
        if (item.getBoots() != null) {
            visualMap.put(EquipmentSlot.FEET, buildVisualPiece(item.getBoots(), item.getDisplayName(), color));
        }

        PlayerCosmeticProfile ownerProf = plugin.getProfileManager().getOrCreate(owner);
        double maxDistSq = Math.pow(plugin.getConfig().getDouble("settings.view-distance", 48.0), 2);

        for (Player viewer : owner.getWorld().getPlayers()) {
            if (viewer.getUniqueId().equals(owner.getUniqueId())) {
                if (ownerProf.isSelfView()) {
                    viewer.sendEquipmentChange(owner, visualMap);
                } else {
                    viewer.sendEquipmentChange(owner, captureRealArmor(owner));
                }
                continue;
            }
            if (!viewer.canSee(owner) || viewer.getLocation().distanceSquared(owner.getLocation()) > maxDistSq) {
                continue;
            }
            PlayerCosmeticProfile vProf = plugin.getProfileManager().getOrCreate(viewer);
            if (vProf.isSeeOthers()) {
                viewer.sendEquipmentChange(owner, visualMap);
            } else {
                viewer.sendEquipmentChange(owner, captureRealArmor(owner));
            }
        }
    }

    private Map<EquipmentSlot, ItemStack> captureRealArmor(Player player) {
        Map<EquipmentSlot, ItemStack> map = new EnumMap<>(EquipmentSlot.class);
        EntityEquipment eq = player.getEquipment();
        if (eq != null) {
            map.put(EquipmentSlot.HEAD, eq.getHelmet());
            map.put(EquipmentSlot.CHEST, eq.getChestplate());
            map.put(EquipmentSlot.LEGS, eq.getLeggings());
            map.put(EquipmentSlot.FEET, eq.getBoots());
        }
        return map;
    }

    private ItemStack buildVisualPiece(Material mat, String displayName, Color color) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtil.color(displayName));
            meta.addItemFlags(ItemFlag.values());
            if (meta instanceof LeatherArmorMeta leatherMeta && color != null) {
                leatherMeta.setColor(color);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
