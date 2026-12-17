package dev.cosmetics.model;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PlayerCosmeticProfile {

    private final UUID uuid;
    private String name;
    private long coins;
    private String petName;
    private String petNameColorId;
    private final Set<String> unlockedPetColors = new HashSet<>();
    private final Set<String> unlockedCosmetics = new HashSet<>();
    private final Map<CosmeticCategory, String> equipped = new EnumMap<>(CosmeticCategory.class);
    private boolean paused;
    private boolean selfView;
    private boolean seeOthers;

    public PlayerCosmeticProfile(UUID uuid, String name, long coins, boolean defaultSelfView, boolean defaultSeeOthers) {
        this.uuid = uuid;
        this.name = name;
        this.coins = Math.max(0L, coins);
        this.petName = null;
        this.petNameColorId = PetNameColor.WHITE.getId();
        this.unlockedPetColors.add(PetNameColor.WHITE.getId());
        this.paused = false;
        this.selfView = defaultSelfView;
        this.seeOthers = defaultSeeOthers;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getCoins() {
        return coins;
    }

    public void setCoins(long coins) {
        this.coins = Math.max(0L, coins);
    }

    public void addCoins(long amount) {
        if (amount > 0) {
            this.coins = Math.max(0L, this.coins + amount);
        }
    }

    public boolean withdrawCoins(long amount) {
        if (amount <= 0) {
            return true;
        }
        if (this.coins < amount) {
            return false;
        }
        this.coins -= amount;
        return true;
    }

    public String getEquippedId(CosmeticCategory category) {
        return equipped.get(category);
    }

    public void setEquipped(CosmeticCategory category, String cosmeticId) {
        if (cosmeticId == null || cosmeticId.isBlank()) {
            equipped.remove(category);
        } else {
            // Строго 1 косметика на раздел: EnumMap перезаписывает старый выбор в этой категории
            equipped.put(category, cosmeticId);
        }
    }

    public void unequip(CosmeticCategory category) {
        equipped.remove(category);
    }

    public void clearAll() {
        equipped.clear();
    }

    public Map<CosmeticCategory, String> getAllEquipped() {
        return equipped;
    }

    public int getEquippedCount() {
        return equipped.size();
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public boolean isSelfView() {
        return selfView;
    }

    public void setSelfView(boolean selfView) {
        this.selfView = selfView;
    }

    public boolean isSeeOthers() {
        return seeOthers;
    }

    public void setSeeOthers(boolean seeOthers) {
        this.seeOthers = seeOthers;
    }

    public String getPetName() {
        return petName;
    }

    public void setPetName(String petName) {
        if (petName == null || petName.isBlank()) {
            this.petName = null;
        } else {
            String trimmed = petName.trim();
            this.petName = trimmed.length() > 6 ? trimmed.substring(0, 6) : trimmed;
        }
    }

    public String getPetNameColorId() {
        return petNameColorId;
    }

    public void setPetNameColorId(String petNameColorId) {
        this.petNameColorId = petNameColorId != null ? petNameColorId : PetNameColor.WHITE.getId();
    }

    public Set<String> getUnlockedPetColors() {
        return unlockedPetColors;
    }

    public boolean hasPetColor(PetNameColor color) {
        return color.getPrice() <= 0 || unlockedPetColors.contains(color.getId());
    }

    public void unlockPetColor(PetNameColor color) {
        unlockedPetColors.add(color.getId());
    }

    public Set<String> getUnlockedCosmetics() {
        return unlockedCosmetics;
    }

    public boolean hasUnlockedCosmetic(String cosmeticId) {
        return cosmeticId != null && unlockedCosmetics.contains(cosmeticId.toLowerCase());
    }

    public void unlockCosmetic(String cosmeticId) {
        if (cosmeticId != null && !cosmeticId.isBlank()) {
            unlockedCosmetics.add(cosmeticId.toLowerCase());
        }
    }
}
