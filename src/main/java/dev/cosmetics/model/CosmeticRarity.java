package dev.cosmetics.model;

import org.bukkit.Material;

public enum CosmeticRarity {

    COMMON("&#B8C4D0Обычная", "Обычная", "&#B8C4D0", Material.IRON_INGOT),
    RARE("&#8EDCE8Редкая", "Редкая", "&#8EDCE8", Material.LAPIS_LAZULI),
    EPIC("&#C4B5FDЭпическая", "Эпическая", "&#C4B5FD", Material.AMETHYST_SHARD),
    LEGENDARY("&#FFD980Легендарная", "Легендарная", "&#FFD980", Material.GOLD_INGOT),
    MYTHIC("&#F4A7B9Мифическая", "Мифическая", "&#F4A7B9", Material.NETHER_STAR),
    SECRET("&#F43F5E&l✦ Секретная", "Секретная", "&#F43F5E", Material.ECHO_SHARD),
    FORBIDDEN("&#DC2626&l☠ Запретная", "Запретная", "&#DC2626", Material.WITHER_ROSE),
    HALLOWEEN("&#FB923C🎃 Хэллоуин", "Хэллоуин", "&#FB923C", Material.CARVED_PUMPKIN),
    WINTER("&#7DD3FC❄ Зимняя", "Зимняя", "&#7DD3FC", Material.BLUE_ICE),
    SAKURA("&#F4A7B9🌸 Сакура", "Сакура", "&#F4A7B9", Material.PINK_PETALS),
    CYBER("&#22D3EE⚡ Киберпанк", "Киберпанк", "&#22D3EE", Material.PRISMARINE_CRYSTALS),
    VOLCANIC("&#FF4500🔥 Вулканическая", "Вулканическая", "&#FF4500", Material.MAGMA_BLOCK),
    COSMIC("&#818CF8🌌 Космическая", "Космическая", "&#818CF8", Material.ENDER_EYE),
    ABYSSAL("&#0EA5E9🌊 Глубинная", "Глубинная", "&#0EA5E9", Material.NAUTILUS_SHELL),
    TOXIC("&#84CC16☣ Токсичная", "Токсичная", "&#84CC16", Material.SLIME_BALL),
    CELESTIAL("&#FEF08A☀ Небесная", "Небесная", "&#FEF08A", Material.SUNFLOWER);

    private final String defaultDisplay;
    private final String plainName;
    private final String colorCode;
    private final Material icon;

    CosmeticRarity(String defaultDisplay, String plainName, String colorCode, Material icon) {
        this.defaultDisplay = defaultDisplay;
        this.plainName = plainName;
        this.colorCode = colorCode;
        this.icon = icon;
    }

    public String getDefaultDisplay() {
        return defaultDisplay;
    }

    public String getPlainName() {
        return plainName;
    }

    public String getColorCode() {
        return colorCode;
    }

    public Material getIcon() {
        return icon;
    }

    public static CosmeticRarity fromString(String raw) {
        CosmeticRarity parsed = fromStringOrNull(raw);
        return parsed != null ? parsed : COMMON;
    }

    public static CosmeticRarity fromStringOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
