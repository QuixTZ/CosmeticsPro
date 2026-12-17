package dev.cosmetics.manager;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.CosmeticRarity;
import dev.cosmetics.model.EffectShape;
import dev.cosmetics.model.ObtainType;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CosmeticManager {

    private final CosmeticsPlugin plugin;
    private final Map<String, CosmeticItem> itemsById = new LinkedHashMap<>();
    private final Map<CosmeticCategory, List<CosmeticItem>> itemsByCategory = new EnumMap<>(CosmeticCategory.class);
    private File cosmeticsFile;
    private FileConfiguration cosmeticsConfig;

    public CosmeticManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
        loadCosmetics();
    }

    public void loadCosmetics() {
        itemsById.clear();
        for (CosmeticCategory cat : CosmeticCategory.values()) {
            itemsByCategory.put(cat, new ArrayList<>());
        }

        cosmeticsFile = new File(plugin.getDataFolder(), "cosmetics.yml");
        if (!cosmeticsFile.exists()) {
            plugin.saveResource("cosmetics.yml", false);
        }
        cosmeticsConfig = YamlConfiguration.loadConfiguration(cosmeticsFile);

        ConfigurationSection root = cosmeticsConfig.getConfigurationSection("cosmetics");
        if (root == null) {
            plugin.getLogger().warning("Секция 'cosmetics' в cosmetics.yml не найдена!");
            return;
        }

        for (String id : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(id);
            if (sec == null) {
                continue;
            }
            CosmeticCategory category = CosmeticCategory.fromString(sec.getString("category"));
            if (category == null) {
                plugin.getLogger().warning("Неизвестная категория у косметики '" + id + "': " + sec.getString("category"));
                continue;
            }

            String display = sec.getString("display", "&f" + id);
            Material icon = parseMaterial(sec.getString("icon"), category.getIcon());
            String permission = sec.getString("permission", "cosmetics." + category.getKey() + "." + id.toLowerCase());
            CosmeticRarity rarity = CosmeticRarity.fromString(sec.getString("rarity"));
            ObtainType obtainType = ObtainType.fromString(sec.getString("obtain-type"));
            int price = Math.max(0, sec.getInt("price", 0));
            String obtainNote = sec.getString("obtain-note", "");
            EffectShape defaultShape = getDefaultShape(category);
            EffectShape shape = EffectShape.fromString(sec.getString("shape"), defaultShape);
            Color primary = ColorUtil.parseBukkitColor(sec.getString("primary-color"), Color.fromRGB(244, 167, 185));
            Color secondary = ColorUtil.parseBukkitColor(sec.getString("secondary-color"), Color.WHITE);
            Particle accent = parseParticle(sec.getString("accent-particle"));
            double scale = Math.max(0.4, Math.min(2.5, sec.getDouble("scale", 1.0)));

            Material helmet = parseOptionalMaterial(sec.getString("helmet"));
            Material chestplate = parseOptionalMaterial(sec.getString("chestplate"));
            Material leggings = parseOptionalMaterial(sec.getString("leggings"));
            Material boots = parseOptionalMaterial(sec.getString("boots"));
            boolean rainbowArmor = sec.getBoolean("rainbow-armor", false);

            EntityType petEntityType = parseEntityType(sec.getString("pet-entity"));
            String petVariant = sec.getString("pet-variant", "");
            boolean petFlying = sec.getBoolean("pet-flying", petEntityType == EntityType.BEE || petEntityType == EntityType.ALLAY || petEntityType == EntityType.PARROT);
            String titleSuffix = sec.getString("title-suffix", "");
            if (category == CosmeticCategory.TITLES && (titleSuffix == null || titleSuffix.isBlank())) {
                titleSuffix = "&8[" + display + "&8]";
            }

            CosmeticItem item = new CosmeticItem(
                    id.toLowerCase(),
                    category,
                    display,
                    icon,
                    permission,
                    rarity,
                    obtainType,
                    price,
                    obtainNote,
                    shape,
                    primary,
                    secondary,
                    accent,
                    scale,
                    helmet,
                    chestplate,
                    leggings,
                    boots,
                    rainbowArmor,
                    petEntityType,
                    petVariant,
                    petFlying,
                    titleSuffix
            );
            itemsById.put(item.getId(), item);
            itemsByCategory.get(category).add(item);
        }
    }

    public boolean hasAccess(Player player, CosmeticItem item) {
        if (player == null || item == null) {
            return false;
        }
        if (player.isOp() || player.hasPermission("cosmetics.all") || player.hasPermission("cosmetics.admin")) {
            return true;
        }
        if (player.hasPermission(item.getCategory().getWildcardPermission())) {
            return true;
        }
        if (player.hasPermission(item.getPermission())) {
            return true;
        }
        PlayerCosmeticProfile profile = plugin.getProfileManager() != null
                ? plugin.getProfileManager().getProfileIfLoaded(player.getUniqueId())
                : null;
        return profile != null && profile.hasUnlockedCosmetic(item.getId());
    }

    public int countUnlocked(Player player, CosmeticCategory category) {
        int unlocked = 0;
        for (CosmeticItem item : getByCategory(category)) {
            if (hasAccess(player, item)) {
                unlocked++;
            }
        }
        return unlocked;
    }

    public int countUnlocked(Player player, CosmeticRarity rarity) {
        int unlocked = 0;
        for (CosmeticItem item : getByRarity(rarity)) {
            if (hasAccess(player, item)) {
                unlocked++;
            }
        }
        return unlocked;
    }

    public List<CosmeticItem> getByRarity(CosmeticRarity rarity) {
        List<CosmeticItem> result = new ArrayList<>();
        if (rarity == null) {
            return result;
        }
        for (CosmeticItem item : itemsById.values()) {
            if (item.getRarity() == rarity) {
                result.add(item);
            }
        }
        return result;
    }

    public int countTotalUnlocked(Player player) {
        int unlocked = 0;
        for (CosmeticItem item : itemsById.values()) {
            if (hasAccess(player, item)) {
                unlocked++;
            }
        }
        return unlocked;
    }

    public CosmeticItem getById(String id) {
        if (id == null) {
            return null;
        }
        return itemsById.get(id.toLowerCase());
    }

    public Collection<CosmeticItem> getAllCosmetics() {
        return Collections.unmodifiableCollection(itemsById.values());
    }

    public List<CosmeticItem> getByCategory(CosmeticCategory category) {
        return Collections.unmodifiableList(itemsByCategory.getOrDefault(category, Collections.emptyList()));
    }

    public String getRarityDisplay(CosmeticRarity rarity) {
        return plugin.getConfig().getString("rarities." + rarity.name() + ".display", rarity.getDefaultDisplay());
    }

    public String getObtainBadge(ObtainType type) {
        return plugin.getConfig().getString("obtain-sources." + type.name() + ".badge", type.getDefaultBadge());
    }

    public String getObtainLockedHint(ObtainType type) {
        return plugin.getConfig().getString("obtain-sources." + type.name() + ".locked-hint", type.getDefaultLockedHint());
    }

    private Material parseMaterial(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material mat = Material.matchMaterial(name.trim());
        return mat != null && mat.isItem() ? mat : fallback;
    }

    private Material parseOptionalMaterial(String name) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("NONE")) {
            return null;
        }
        Material mat = Material.matchMaterial(name.trim());
        return mat != null && mat.isItem() ? mat : null;
    }

    private EntityType parseEntityType(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return EntityType.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return EntityType.COW;
        }
    }

    private Particle parseParticle(String name) {
        if (name == null || name.isBlank() || name.equalsIgnoreCase("NONE")) {
            return null;
        }
        try {
            return Particle.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return Particle.END_ROD;
        }
    }

    private EffectShape getDefaultShape(CosmeticCategory category) {
        return switch (category) {
            case WINGS -> EffectShape.ANGEL_WINGS;
            case CLOAKS -> EffectShape.ROYAL_CLOAK;
            case HALOS -> EffectShape.GOLDEN_HALO;
            case AURAS -> EffectShape.DNA_HELIX;
            case ORBITS -> EffectShape.ATOMIC_RINGS;
            case TRAILS -> EffectShape.TRAIL_SAKURA;
            case PETS -> EffectShape.MINI_PET;
            case ARMOR -> EffectShape.ARMOR_SET;
            case KILL_EFFECTS -> EffectShape.KILL_SAKURA_BURST;
            case TITLES -> EffectShape.TAB_TITLE;
        };
    }
}
