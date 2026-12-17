package dev.cosmetics.model;

import dev.cosmetics.util.ColorUtil;
import org.bukkit.Color;
import org.bukkit.Material;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class CosmeticCase {

    private final String id;
    private String displayName;
    private Material icon;
    private long price;
    private CaseAnimationType animationType;
    private CaseIdleEffect idleEffect;
    private double animationSeconds;
    private String particleColorHex;
    private int duplicateRefundPercent;
    private final Map<String, Double> rewardWeights = new LinkedHashMap<>();
    private final Set<String> boundLocations = new LinkedHashSet<>();

    public CosmeticCase(String id,
                        String displayName,
                        Material icon,
                        long price,
                        CaseAnimationType animationType,
                        double animationSeconds,
                        String particleColorHex,
                        int duplicateRefundPercent) {
        this.id = id.toLowerCase();
        this.displayName = displayName;
        this.icon = icon != null && icon.isItem() ? icon : Material.CHEST;
        this.price = Math.max(0L, price);
        this.animationType = animationType != null ? animationType : CaseAnimationType.ROULETTE_RISE;
        this.idleEffect = CaseIdleEffect.NONE;
        this.animationSeconds = clampDuration(animationSeconds);
        this.particleColorHex = particleColorHex != null ? particleColorHex : "#FFD980";
        this.duplicateRefundPercent = Math.max(0, Math.min(100, duplicateRefundPercent));
    }

    private static double clampDuration(double sec) {
        return Math.max(2.0, Math.min(8.0, Math.round(sec * 2.0) / 2.0));
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        if (displayName != null && !displayName.isBlank()) {
            this.displayName = displayName;
        }
    }

    public Material getIcon() {
        return icon;
    }

    public void setIcon(Material icon) {
        if (icon != null && icon.isItem()) {
            this.icon = icon;
        }
    }

    public long getPrice() {
        return price;
    }

    public void setPrice(long price) {
        this.price = Math.max(0L, price);
    }

    public CaseAnimationType getAnimationType() {
        return animationType;
    }

    public void setAnimationType(CaseAnimationType animationType) {
        this.animationType = animationType != null ? animationType : CaseAnimationType.ROULETTE_RISE;
    }

    public CaseIdleEffect getIdleEffect() {
        return idleEffect;
    }

    public void setIdleEffect(CaseIdleEffect idleEffect) {
        this.idleEffect = idleEffect != null ? idleEffect : CaseIdleEffect.NONE;
    }

    public double getAnimationSeconds() {
        return animationSeconds;
    }

    public void setAnimationSeconds(double animationSeconds) {
        this.animationSeconds = clampDuration(animationSeconds);
    }

    public String getParticleColorHex() {
        return particleColorHex;
    }

    public void setParticleColorHex(String particleColorHex) {
        if (particleColorHex != null && !particleColorHex.isBlank()) {
            this.particleColorHex = particleColorHex;
        }
    }

    public Color getParticleColor() {
        return ColorUtil.parseBukkitColor(particleColorHex, Color.fromRGB(255, 217, 128));
    }

    public int getDuplicateRefundPercent() {
        return duplicateRefundPercent;
    }

    public void setDuplicateRefundPercent(int duplicateRefundPercent) {
        this.duplicateRefundPercent = Math.max(0, Math.min(100, duplicateRefundPercent));
    }

    public Map<String, Double> getRewardWeights() {
        return rewardWeights;
    }

    public void setRewardWeight(String cosmeticId, double weight) {
        if (cosmeticId == null || cosmeticId.isBlank()) {
            return;
        }
        String key = cosmeticId.toLowerCase();
        if (weight <= 0.0) {
            rewardWeights.remove(key);
        } else {
            rewardWeights.put(key, Math.round(weight * 100.0) / 100.0);
        }
    }

    public void removeReward(String cosmeticId) {
        if (cosmeticId != null) {
            rewardWeights.remove(cosmeticId.toLowerCase());
        }
    }

    public double getTotalWeight() {
        double sum = 0.0;
        for (double w : rewardWeights.values()) {
            if (w > 0.0) {
                sum += w;
            }
        }
        return sum;
    }

    public double getChancePercent(String cosmeticId) {
        double total = getTotalWeight();
        if (total <= 0.0 || cosmeticId == null) {
            return 0.0;
        }
        double w = rewardWeights.getOrDefault(cosmeticId.toLowerCase(), 0.0);
        return (w / total) * 100.0;
    }

    public String rollRandomRewardId() {
        double total = getTotalWeight();
        if (total <= 0.0) {
            return null;
        }
        double roll = ThreadLocalRandom.current().nextDouble(total);
        double acc = 0.0;
        String last = null;
        for (Map.Entry<String, Double> entry : rewardWeights.entrySet()) {
            double w = entry.getValue();
            if (w <= 0.0) continue;
            last = entry.getKey();
            acc += w;
            if (roll <= acc) {
                return entry.getKey();
            }
        }
        return last;
    }

    public Set<String> getBoundLocations() {
        return boundLocations;
    }

    public Set<String> getBoundLocationsReadOnly() {
        return Collections.unmodifiableSet(boundLocations);
    }

    public static double defaultWeightForRarity(CosmeticRarity rarity) {
        if (rarity == null) return 20.0;
        return switch (rarity) {
            case COMMON -> 50.0;
            case RARE -> 30.0;
            case EPIC -> 15.0;
            case LEGENDARY -> 6.0;
            case MYTHIC -> 3.0;
            case SECRET -> 1.0;
            case FORBIDDEN -> 0.5;
            case CELESTIAL, COSMIC -> 5.0;
            case VOLCANIC, ABYSSAL, TOXIC -> 10.0;
            case HALLOWEEN, WINTER, SAKURA, CYBER -> 12.0;
        };
    }
}
