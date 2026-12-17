package dev.cosmetics.manager;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.PlayerCosmeticProfile;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ProfileManager {

    private final CosmeticsPlugin plugin;
    private final Map<UUID, PlayerCosmeticProfile> profiles = new ConcurrentHashMap<>();
    private File dataFile;
    private FileConfiguration dataConfig;

    public ProfileManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
        loadAll();
    }

    public void loadAll() {
        profiles.clear();
        dataFile = new File(plugin.getDataFolder(), "players.yml");
        if (!dataFile.exists()) {
            try {
                plugin.getDataFolder().mkdirs();
                dataFile.createNewFile();
            } catch (IOException ignored) {
            }
        }
        dataConfig = YamlConfiguration.loadConfiguration(dataFile);

        boolean defSelf = plugin.getConfig().getBoolean("settings.default-self-view", false);
        boolean defOthers = plugin.getConfig().getBoolean("settings.default-see-others", true);
        long startingCoins = plugin.getConfig().getLong("coins.starting-balance", 0L);

        ConfigurationSection root = dataConfig.getConfigurationSection("players");
        if (root == null) {
            return;
        }
        for (String uuidKey : root.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidKey);
                ConfigurationSection sec = root.getConfigurationSection(uuidKey);
                if (sec == null) continue;

                String name = sec.getString("name", "Player");
                long coins = sec.getLong("coins", startingCoins);
                PlayerCosmeticProfile profile = new PlayerCosmeticProfile(
                        uuid,
                        name,
                        coins,
                        sec.getBoolean("first-person-view", defSelf),
                        sec.getBoolean("see-others", defOthers)
                );
                profile.setPaused(sec.getBoolean("paused", false));
                profile.setPetName(sec.getString("pet-name", null));
                profile.setPetNameColorId(sec.getString("pet-color", "white"));
                for (String cId : sec.getStringList("unlocked-pet-colors")) {
                    profile.getUnlockedPetColors().add(cId);
                }
                for (String cosmId : sec.getStringList("unlocked-cosmetics")) {
                    profile.unlockCosmetic(cosmId);
                }

                ConfigurationSection eqSec = sec.getConfigurationSection("equipped");
                if (eqSec != null) {
                    for (CosmeticCategory cat : CosmeticCategory.values()) {
                        String cosmId = eqSec.getString(cat.name());
                        if (cosmId != null && !cosmId.isBlank()) {
                            profile.setEquipped(cat, cosmId.toLowerCase());
                        }
                    }
                }
                profiles.put(uuid, profile);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public PlayerCosmeticProfile getOrCreate(Player player) {
        PlayerCosmeticProfile profile = getOrCreate(player.getUniqueId(), player.getName());
        profile.setName(player.getName());
        validatePermissions(player, profile);
        return profile;
    }

    public PlayerCosmeticProfile getProfileIfLoaded(UUID uuid) {
        return uuid != null ? profiles.get(uuid) : null;
    }

    public PlayerCosmeticProfile getOrCreate(UUID uuid, String fallbackName) {
        return profiles.computeIfAbsent(uuid, id -> new PlayerCosmeticProfile(
                id,
                fallbackName != null ? fallbackName : "Player",
                plugin.getConfig().getLong("coins.starting-balance", 0L),
                plugin.getConfig().getBoolean("settings.default-self-view", false),
                plugin.getConfig().getBoolean("settings.default-see-others", true)
        ));
    }

    /**
     * Снимает с игрока косметику, если право на неё было забрано или предмет удалён из конфига.
     */
    public void validatePermissions(Player player, PlayerCosmeticProfile profile) {
        boolean changed = false;
        for (CosmeticCategory cat : CosmeticCategory.values()) {
            String equippedId = profile.getEquippedId(cat);
            if (equippedId == null) continue;
            CosmeticItem item = plugin.getCosmeticManager().getById(equippedId);
            if (item == null || item.getCategory() != cat || !plugin.getCosmeticManager().hasAccess(player, item)) {
                profile.unequip(cat);
                changed = true;
            }
        }
        if (changed) {
            saveProfile(profile);
            if (plugin.getTitleManager() != null) {
                plugin.getTitleManager().updatePlayer(player);
            }
        }
    }

    public void saveProfile(PlayerCosmeticProfile profile) {
        if (dataConfig == null || profile == null) {
            return;
        }
        writeProfileSection(profile);
        saveFile();
    }

    public void saveAll() {
        if (dataConfig == null) {
            return;
        }
        for (PlayerCosmeticProfile profile : profiles.values()) {
            writeProfileSection(profile);
        }
        saveFile();
    }

    private void writeProfileSection(PlayerCosmeticProfile profile) {
        String base = "players." + profile.getUuid();
        dataConfig.set(base + ".name", profile.getName());
        dataConfig.set(base + ".coins", profile.getCoins());
        dataConfig.set(base + ".paused", profile.isPaused());
        dataConfig.set(base + ".pet-name", profile.getPetName());
        dataConfig.set(base + ".pet-color", profile.getPetNameColorId());
        dataConfig.set(base + ".unlocked-pet-colors", new java.util.ArrayList<>(profile.getUnlockedPetColors()));
        dataConfig.set(base + ".unlocked-cosmetics", new java.util.ArrayList<>(profile.getUnlockedCosmetics()));
        dataConfig.set(base + ".first-person-view", profile.isSelfView());
        dataConfig.set(base + ".see-others", profile.isSeeOthers());
        dataConfig.set(base + ".equipped", null);
        for (Map.Entry<CosmeticCategory, String> entry : profile.getAllEquipped().entrySet()) {
            dataConfig.set(base + ".equipped." + entry.getKey().name(), entry.getValue());
        }
    }

    private void saveFile() {
        try {
            dataConfig.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Не удалось сохранить players.yml: " + e.getMessage());
        }
    }
}
