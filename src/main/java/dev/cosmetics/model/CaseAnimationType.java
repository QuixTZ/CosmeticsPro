package dev.cosmetics.model;

import org.bukkit.Material;

public enum CaseAnimationType {

    ROULETTE_RISE(
            "&#FFD980&lКлассическая рулетка",
            Material.NETHER_STAR,
            "&7Предмет крутится над блоком с шансом сверху,",
            "&7затем подсвечивается, поднимается и летит к вам!"
    ),
    MYSTERY_BOXES(
            "&#F4A7B9&l🎁 Выбор коробочки (?)",
            Material.ENDER_CHEST,
            "&7Вас ставит перед кейсом (никто не мешает!),",
            "&7крутятся 5 коробок с «?», выбираете любую —",
            "&7и из неё вылетает ваш приз!"
    ),
    WHEEL_CIRCLE(
            "&#FACC15&l🎡 Колесо фортуны (в кругу)",
            Material.COMPASS,
            "&78 разных предметов крутятся большим кольцом",
            "&7вокруг кейса, пока стрелка не укажет на приз!"
    ),
    METEOR_DROP(
            "&#FF5E1A&l☄ Падение метеора",
            Material.FIRE_CHARGE,
            "&7С неба на кейс обрушивается пылающий метеор,",
            "&7ударной волной раскалывается и открывает приз!"
    ),
    RISING_PILLARS(
            "&#C4B5FD&l🏛 3 мистические колонны",
            Material.END_CRYSTAL,
            "&7Вокруг кейса поднимаются 3 колонны с призами,",
            "&7меняются местами — и победная взмывает вверх!"
    ),
    LIGHTNING_FORGE(
            "&#38BDF8&l⚡ Кузница молний",
            Material.LIGHTNING_ROD,
            "&7Энергия стекается в центр, бьют молнии",
            "&7и выковывают ваш приз прямо в воздухе!"
    ),
    CAROUSEL_ORBIT(
            "&#8EDCE8&lКарусель орбиты",
            Material.HEART_OF_THE_SEA,
            "&7Предметы вращаются кольцом вокруг кейса,",
            "&7сужаются к победителю, взлетают и летят к вам!"
    ),
    FOUNTAIN_VORTEX(
            "&#A8E6CF&lВихрь-фонтан",
            Material.FIREWORK_ROCKET,
            "&7Спиральный вихрь частиц поднимает предмет,",
            "&7подсвечивает награду и запускает её в вас!"
    ),
    MYSTIC_FLASH(
            "&#FB923C&lМистическая вспышка",
            Material.SOUL_LANTERN,
            "&7Тёмная воронка с пламенем душ и яркой вспышкой",
            "&7— идеально для Хэллоуина и секретных кейсов!"
    ),
    ICE_BLIZZARD(
            "&#7DD3FC&l❄ Ледяная буря",
            Material.BLUE_ICE,
            "&7Вокруг кейса клубится морозный пар, летят",
            "&7снежинки и звенят ледяные кристаллы!"
    ),
    INFERNO_FLAME(
            "&#FF6B35&l🔥 Огненный вихрь",
            Material.BLAZE_POWDER,
            "&7Языки пламени, раскалённые искры и огненное",
            "&7кольцо взвиваются вокруг кейса!"
    ),
    SAKURA_BLOOM(
            "&#F4A7B9&l🌸 Цветение сакуры",
            Material.PINK_PETALS,
            "&7Нежный вихрь лепестков сакуры и розового",
            "&7сияния кружится вокруг награды!"
    ),
    CYBER_MATRIX(
            "&#22D3EE&l⚡ Кибер-матрица",
            Material.PRISMARINE_CRYSTALS,
            "&7Неоновые энерго-кольца и электрические",
            "&7разряды пульсируют вокруг кейса!"
    );

    private final String displayName;
    private final Material icon;
    private final String[] description;

    CaseAnimationType(String displayName, Material icon, String... description) {
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getIcon() {
        return icon;
    }

    public String[] getDescription() {
        return description;
    }

    public CaseAnimationType next() {
        CaseAnimationType[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static CaseAnimationType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return ROULETTE_RISE;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ROULETTE_RISE;
        }
    }
}
