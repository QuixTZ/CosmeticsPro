package dev.cosmetics.model;

import dev.cosmetics.util.ColorUtil;
import org.bukkit.Material;

/**
 * Пресеты пастельных и анимированных цветов для имени мини-питомца (покупаются за Coins).
 */
public enum PetNameColor {

    WHITE("white", "&fБелый (Базовый)", Material.WHITE_DYE, 0, false, "&f"),
    PASTEL_PINK("pastel_pink", "&#F4A7B9Пастельный Розовый", Material.PINK_DYE, 300, false, "&#F4A7B9"),
    PASTEL_MINT("pastel_mint", "&#A8E6CFПастельный Мятный", Material.LIME_DYE, 300, false, "&#A8E6CF"),
    PASTEL_LAVENDER("pastel_lavender", "&#C4B5FDПастельный Лавандовый", Material.PURPLE_DYE, 350, false, "&#C4B5FD"),
    PASTEL_PEACH("pastel_peach", "&#FFB38AПастельный Персиковый", Material.ORANGE_DYE, 350, false, "&#FFB38A"),
    PASTEL_SKY("pastel_sky", "&#8EDCE8Пастельный Небесный", Material.LIGHT_BLUE_DYE, 350, false, "&#8EDCE8"),
    PASTEL_GOLD("pastel_gold", "&#FFD980Пастельный Солнечный", Material.YELLOW_DYE, 400, false, "&#FFD980"),

    ANIM_SAKURA("anim_sakura", "<anim:#F4A7B9:#FFF1F2:#C4B5FD>Анимированная Сакура</anim>", Material.CHERRY_SAPLING, 1200, true, "<anim:#F4A7B9:#FFF1F2:#C4B5FD>"),
    ANIM_FLAME("anim_flame", "<anim:#FF5E1A:#FFD54F:#FF3355>Огненный Перелив</anim>", Material.BLAZE_POWDER, 1500, true, "<anim:#FF5E1A:#FFD54F:#FF3355>"),
    ANIM_CYBER("anim_cyber", "<anim:#22D3EE:#EC4899:#A855F7>Неоновый Кибер</anim>", Material.AMETHYST_SHARD, 1600, true, "<anim:#22D3EE:#EC4899:#A855F7>"),
    ANIM_AURORA("anim_aurora", "<anim:#34D399:#38BDF8:#A78BFA>Северное Сияние</anim>", Material.PRISMARINE_CRYSTALS, 1600, true, "<anim:#34D399:#38BDF8:#A78BFA>"),
    ANIM_RAINBOW("anim_rainbow", "<rainbow>Радужный Перелив</rainbow>", Material.NETHER_STAR, 2500, true, "<rainbow>");

    private final String id;
    private final String displayName;
    private final Material icon;
    private final int price;
    private final boolean animated;
    private final String tag;

    PetNameColor(String id, String displayName, Material icon, int price, boolean animated, String tag) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.price = price;
        this.animated = animated;
        this.tag = tag;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getIcon() {
        return icon;
    }

    public int getPrice() {
        return price;
    }

    public boolean isAnimated() {
        return animated;
    }

    public String formatName(String rawName, double phase) {
        if (tag.startsWith("<anim:")) {
            return ColorUtil.colorAnimated(tag + rawName + "</anim>", phase);
        }
        if (tag.equals("<rainbow>")) {
            return ColorUtil.colorAnimated("<rainbow>" + rawName + "</rainbow>", phase);
        }
        return ColorUtil.color(tag + rawName);
    }

    public static PetNameColor fromId(String id) {
        if (id == null || id.isBlank()) {
            return WHITE;
        }
        for (PetNameColor c : values()) {
            if (c.id.equalsIgnoreCase(id.trim())) {
                return c;
            }
        }
        return WHITE;
    }
}
