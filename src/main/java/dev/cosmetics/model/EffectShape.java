package dev.cosmetics.model;

public enum EffectShape {
    // Крылья (12 уникальных форм!)
    ANGEL_WINGS,
    PHOENIX_WINGS,
    DEMON_WINGS,
    BUTTERFLY_WINGS,
    DRAGON_WINGS,
    VALKYRIE_WINGS,
    FAIRY_WINGS,
    CRYSTAL_WINGS,
    CYBER_MECHA_WINGS,
    BONE_SKELETON_WINGS,
    TENTACLE_WINGS,
    SOLAR_SERAPH_WINGS,

    // Плащи
    ROYAL_CLOAK,
    STARLIGHT_CLOAK,
    FLAME_CLOAK,
    FROST_CLOAK,
    SAKURA_CLOAK,
    SHADOW_CLOAK,

    // Нимбы, короны и аксессуары головы (9 уникальных форм!)
    GOLDEN_HALO,
    ROYAL_CROWN,
    DEMON_HORNS,
    SAKURA_WREATH,
    FROST_TIARA,
    DOUBLE_HALO,
    CAT_EARS,
    FLOATING_CRYSTAL_CROWN,
    FLAME_CREST,

    // Ауры (8 уникальных форм!)
    DNA_HELIX,
    ARCANE_RUNE,
    CHERRY_VORTEX,
    FLAME_TORNADO,
    SOUL_AURA,
    PENTAGRAM_CIRCLE,
    GALAXY_SPIRAL,
    PULSE_RINGS,

    // Орбиты и спутники (6 уникальных форм!)
    ATOMIC_RINGS,
    FAIRY_WISPS,
    YIN_YANG_ORBIT,
    PLANETARY_ORBIT,
    GUARDIAN_SHIELDS,
    MINI_METEORS,

    // Следы шагов
    TRAIL_RAINBOW,
    TRAIL_SAKURA,
    TRAIL_FLAME,
    TRAIL_FROST,
    TRAIL_NOTES,
    TRAIL_HEARTS,

    // Эффекты убийств
    KILL_LIGHTNING,
    KILL_SOUL_ASCEND,
    KILL_SAKURA_BURST,
    KILL_SUPERNOVA,

    // Броня и шлемы
    ARMOR_SET,

    // Мини-питомцы
    MINI_PET,

    // Титулы (суффиксы в Tab)
    TAB_TITLE;

    public static EffectShape fromString(String raw, EffectShape fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
