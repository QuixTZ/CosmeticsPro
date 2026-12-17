package dev.cosmetics.model;

import org.bukkit.Material;

public enum CosmeticCategory {

    WINGS(
            "wings",
            "&#F4A7B9&lКрылья",
            "Крылья",
            Material.ELYTRA,
            "cosmetics.category.wings",
            20,
            "&7Величественные крылья из партиклов за спиной."
    ),
    CLOAKS(
            "cloaks",
            "&#FF8A80&lПлащи",
            "Плащи",
            Material.PHANTOM_MEMBRANE,
            "cosmetics.category.cloaks",
            21,
            "&7Развевающиеся плащи и мантии за плечами."
    ),
    HALOS(
            "halos",
            "&#FFD980&lНимбы и Короны",
            "Нимбы и Короны",
            Material.GOLDEN_HELMET,
            "cosmetics.category.halos",
            22,
            "&7Короны, святые нимбы, рога и венки над головой."
    ),
    AURAS(
            "auras",
            "&#A8E6CF&lАуры",
            "Ауры",
            Material.END_CRYSTAL,
            "cosmetics.category.auras",
            23,
            "&7Магические спирали, руны и вихри вокруг тела."
    ),
    ORBITS(
            "orbits",
            "&#8EDCE8&lСпутники и Орбиты",
            "Орбиты",
            Material.HEART_OF_THE_SEA,
            "cosmetics.category.orbits",
            24,
            "&7Квантовые кольца, духи-светлячки и планеты."
    ),
    TRAILS(
            "trails",
            "&#C4B5FD&lСледы шагов",
            "Следы шагов",
            Material.FEATHER,
            "cosmetics.category.trails",
            29,
            "&7Красочный шлейф партиклов во время движения."
    ),
    PETS(
            "pets",
            "&#FDE047&lМини-Питомцы",
            "Мини-Питомцы",
            Material.HONEYCOMB,
            "cosmetics.category.pets",
            30,
            "&7Милые маленькие зверята бегают и порхают за вами!"
    ),
    ARMOR(
            "armor",
            "&#86EFAC&lБроня и Шлемы",
            "Броня и Шлемы",
            Material.TURTLE_HELMET,
            "cosmetics.category.armor",
            32,
            "&7Черепаший шлем, разноцветная и радужная кожаная броня."
    ),
    KILL_EFFECTS(
            "killeffects",
            "&#FFB38A&lЭффекты убийств",
            "Эффекты убийств",
            Material.BLAZE_POWDER,
            "cosmetics.category.killeffects",
            33,
            "&7Эпичные анимации при победе над соперником."
    ),
    TITLES(
            "titles",
            "&#FFE066&lТитулы",
            "Титулы",
            Material.NAME_TAG,
            "cosmetics.category.titles",
            40,
            "&7Красивые суффиксы рядом с вашим ником в Tab."
    );

    private final String key;
    private final String coloredTitle;
    private final String plainTitle;
    private final Material icon;
    private final String wildcardPermission;
    private final int mainMenuSlot;
    private final String description;

    CosmeticCategory(String key, String coloredTitle, String plainTitle, Material icon,
                     String wildcardPermission, int mainMenuSlot, String description) {
        this.key = key;
        this.coloredTitle = coloredTitle;
        this.plainTitle = plainTitle;
        this.icon = icon;
        this.wildcardPermission = wildcardPermission;
        this.mainMenuSlot = mainMenuSlot;
        this.description = description;
    }

    public String getKey() {
        return key;
    }

    public String getColoredTitle() {
        return coloredTitle;
    }

    public String getPlainTitle() {
        return plainTitle;
    }

    public Material getIcon() {
        return icon;
    }

    public String getWildcardPermission() {
        return wildcardPermission;
    }

    public int getMainMenuSlot() {
        return mainMenuSlot;
    }

    public String getDescription() {
        return description;
    }

    public static CosmeticCategory fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase().replace("-", "_");
        for (CosmeticCategory cat : values()) {
            if (cat.name().equalsIgnoreCase(norm) || cat.key.equalsIgnoreCase(raw.trim())) {
                return cat;
            }
        }
        return null;
    }
}
