package dev.cosmetics.model;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;

public class CosmeticItem {

    private final String id;
    private final CosmeticCategory category;
    private final String displayName;
    private final Material icon;
    private final String permission;
    private final CosmeticRarity rarity;
    private final ObtainType obtainType;
    private final int price;
    private final String obtainNote;
    private final EffectShape shape;
    private final Color primaryColor;
    private final Color secondaryColor;
    private final Particle accentParticle;
    private final double scale;
    private final Material helmet;
    private final Material chestplate;
    private final Material leggings;
    private final Material boots;
    private final boolean rainbowArmor;
    private final EntityType petEntityType;
    private final String petVariant;
    private final boolean petFlying;
    private final String titleSuffix;

    public CosmeticItem(String id,
                        CosmeticCategory category,
                        String displayName,
                        Material icon,
                        String permission,
                        CosmeticRarity rarity,
                        ObtainType obtainType,
                        int price,
                        String obtainNote,
                        EffectShape shape,
                        Color primaryColor,
                        Color secondaryColor,
                        Particle accentParticle,
                        double scale,
                        Material helmet,
                        Material chestplate,
                        Material leggings,
                        Material boots,
                        boolean rainbowArmor,
                        EntityType petEntityType,
                        String petVariant,
                        boolean petFlying,
                        String titleSuffix) {
        this.id = id;
        this.category = category;
        this.displayName = displayName;
        this.icon = icon;
        this.permission = permission;
        this.rarity = rarity;
        this.obtainType = obtainType;
        this.price = price;
        this.obtainNote = obtainNote;
        this.shape = shape;
        this.primaryColor = primaryColor;
        this.secondaryColor = secondaryColor;
        this.accentParticle = accentParticle;
        this.scale = scale;
        this.helmet = helmet;
        this.chestplate = chestplate;
        this.leggings = leggings;
        this.boots = boots;
        this.rainbowArmor = rainbowArmor;
        this.petEntityType = petEntityType;
        this.petVariant = petVariant;
        this.petFlying = petFlying;
        this.titleSuffix = titleSuffix;
    }

    public String getId() {
        return id;
    }

    public CosmeticCategory getCategory() {
        return category;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getIcon() {
        return icon;
    }

    public String getPermission() {
        return permission;
    }

    public CosmeticRarity getRarity() {
        return rarity;
    }

    public ObtainType getObtainType() {
        return obtainType;
    }

    public int getPrice() {
        return price;
    }

    public String getObtainNote() {
        return obtainNote;
    }

    public EffectShape getShape() {
        return shape;
    }

    public Color getPrimaryColor() {
        return primaryColor;
    }

    public Color getSecondaryColor() {
        return secondaryColor;
    }

    public Particle getAccentParticle() {
        return accentParticle;
    }

    public double getScale() {
        return scale;
    }

    public Material getHelmet() {
        return helmet;
    }

    public Material getChestplate() {
        return chestplate;
    }

    public Material getLeggings() {
        return leggings;
    }

    public Material getBoots() {
        return boots;
    }

    public boolean isRainbowArmor() {
        return rainbowArmor;
    }

    public EntityType getPetEntityType() {
        return petEntityType;
    }

    public String getPetVariant() {
        return petVariant;
    }

    public boolean isPetFlying() {
        return petFlying;
    }

    public String getTitleSuffix() {
        return titleSuffix;
    }

    public ItemStack createDisplayStack() {
        ItemStack stack = new ItemStack(icon != null ? icon : Material.NETHER_STAR);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && primaryColor != null) {
            if (meta instanceof PotionMeta pm) {
                pm.setColor(primaryColor);
                pm.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
            } else if (meta instanceof LeatherArmorMeta lm) {
                lm.setColor(primaryColor);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
