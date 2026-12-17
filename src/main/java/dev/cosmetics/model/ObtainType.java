package dev.cosmetics.model;

public enum ObtainType {

    SHOP("&#FFD980🛒 Магазин", "&7Скоро можно будет приобрести в магазине!"),
    QUEST("&#A8E6CF🏆 Достижение / Ивент", "&7Выдаётся за достижения, ранги и турниры."),
    PRIVILEGE("&#F4A7B9💎 Привилегия / Кейс", "&7Доступно с привилегией или из редких кейсов."),
    EXCLUSIVE("&#FF8A80★ Эксклюзив", "&7Уникальная сезонная или админская награда.");

    private final String defaultBadge;
    private final String defaultLockedHint;

    ObtainType(String defaultBadge, String defaultLockedHint) {
        this.defaultBadge = defaultBadge;
        this.defaultLockedHint = defaultLockedHint;
    }

    public String getDefaultBadge() {
        return defaultBadge;
    }

    public String getDefaultLockedHint() {
        return defaultLockedHint;
    }

    public static ObtainType fromString(String raw) {
        if (raw == null) {
            return SHOP;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return SHOP;
        }
    }
}
