package dev.cosmetics.model;

import org.bukkit.Material;

public enum CaseIdleEffect {

    NONE(
            "&7Без декора",
            Material.BARRIER,
            Material.AIR,
            "&7Только голограмма над кейсом."
    ),
    DEMON_HORNS(
            "&#EF4444&l😈 Огненные рога",
            Material.BLAZE_ROD,
            Material.REDSTONE_BLOCK,
            "&7Изогнутые огненные рога из партиклов",
            "&7и парящие рубиновые мини-кристаллы!"
    ),
    ICE_CRYSTALS(
            "&#7DD3FC&l❄ Ледяной трон",
            Material.BLUE_ICE,
            Material.BLUE_ICE,
            "&7Вокруг кейса вращаются мини-блоки льда,",
            "&7стелется морозный пар и падают снежинки!"
    ),
    FLOATING_CROWN(
            "&#FFD980&l👑 Золотая корона",
            Material.GOLD_BLOCK,
            Material.GOLD_BLOCK,
            "&7Вращающиеся золотые мини-кубы над кейсом",
            "&7и сияющие звёздные искры!"
    ),
    AMETHYST_SHARDS(
            "&#C084FC&l💎 Магические кристаллы",
            Material.AMETHYST_CLUSTER,
            Material.AMETHYST_BLOCK,
            "&7Парящие вверх-вниз мини-кристаллы аметиста",
            "&7и магическая фиолетовая аура!"
    ),
    HALLOWEEN_PUMPKINS(
            "&#FB923C&l🎃 Хэллоуинские духи",
            Material.JACK_O_LANTERN,
            Material.JACK_O_LANTERN,
            "&7Вокруг кейса летают мини-тыквы Джека",
            "&7и вьются огоньки душ!"
    ),
    CYBER_CUBES(
            "&#22D3EE&l⚡ Кибер-кубы",
            Material.SEA_LANTERN,
            Material.SEA_LANTERN,
            "&7Неоновые мини-кубы вращаются вокруг кейса",
            "&7с электрическими разрядами!"
    ),
    SAKURA_RING(
            "&#F4A7B9&l🌸 Аура сакуры",
            Material.CHERRY_SAPLING,
            Material.CHERRY_LEAVES,
            "&7Вращающиеся мини-блоки сакуры",
            "&7и кружащиеся розовые лепестки!"
    );

    private final String displayName;
    private final Material icon;
    private final Material blockMaterial;
    private final String[] description;

    CaseIdleEffect(String displayName, Material icon, Material blockMaterial, String... description) {
        this.displayName = displayName;
        this.icon = icon;
        this.blockMaterial = blockMaterial;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getIcon() {
        return icon;
    }

    public Material getBlockMaterial() {
        return blockMaterial;
    }

    public String[] getDescription() {
        return description;
    }

    public CaseIdleEffect next() {
        CaseIdleEffect[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static CaseIdleEffect fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return NONE;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return NONE;
        }
    }
}
