package dev.cosmetics.gui;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.CosmeticRarity;
import dev.cosmetics.model.ObtainType;
import dev.cosmetics.model.PetNameColor;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import dev.cosmetics.util.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CosmeticsGuiManager implements Listener {

    public enum MenuType {
        MAIN_HUB,
        CATEGORY_VIEW,
        ACTIVE_LOADOUT,
        PET_CUSTOMIZE,
        MARKET_HUB,
        MARKET_CATEGORIES,
        MARKET_RARITIES,
        MARKET_SHOWCASE,
        MARKET_CONFIRM_BUY
    }

    public enum FilterMode {
        ALL("Все предметы"),
        UNLOCKED("Только открытые"),
        SHOP("Магазин"),
        QUEST("Достижения и Эксклюзив");

        private final String label;

        FilterMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public FilterMode next() {
            FilterMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public static class CosmeticsMenuHolder implements InventoryHolder {
        private final MenuType type;
        private CosmeticCategory category;
        private CosmeticRarity rarity;
        private String confirmItemId;
        private int page;
        private Inventory inventory;

        public CosmeticsMenuHolder(MenuType type) {
            this.type = type;
        }

        public MenuType getType() {
            return type;
        }

        public CosmeticCategory getCategory() {
            return category;
        }

        public void setCategory(CosmeticCategory category) {
            this.category = category;
        }

        public CosmeticRarity getRarity() {
            return rarity;
        }

        public void setRarity(CosmeticRarity rarity) {
            this.rarity = rarity;
        }

        public String getConfirmItemId() {
            return confirmItemId;
        }

        public void setConfirmItemId(String confirmItemId) {
            this.confirmItemId = confirmItemId;
        }

        public int getPage() {
            return page;
        }

        public void setPage(int page) {
            this.page = Math.max(0, page);
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int[] SLOTS_28 = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final int[] LOADOUT_10_SLOTS = {10, 11, 12, 13, 14, 15, 16, 21, 22, 23};
    private static final int[] RARITY_16_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            30, 32
    };

    private static final String HEAD_PINK_ORB = "1dc0b7728b10a68c0ce6287ebd75fc2366706fee75c1f670ddb2c81f7bd05c43";
    private static final String HEAD_CROWN = "45587da7fe7336e8ab9f791ea5e2cfc8a827ca959567eb9d53a647babf948d5";

    private final CosmeticsPlugin plugin;
    private final Map<UUID, FilterMode> playerFilters = new ConcurrentHashMap<>();
    private final Set<UUID> pendingPetRename = ConcurrentHashMap.newKeySet();

    public CosmeticsGuiManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
    }

    public void clearFilter(UUID uuid) {
        playerFilters.remove(uuid);
        pendingPetRename.remove(uuid);
    }

    private String title(String section) {
        return ColorUtil.color("&8✦ &#F4A7B9&lCosmetics &8• &7" + section);
    }

    private String pagedTitle(String section, int page, int totalPages) {
        if (totalPages <= 1) {
            return title(section);
        }
        return ColorUtil.color("&8✦ &#F4A7B9&lCosmetics &8• &7" + section + " &8(" + (page + 1) + "/" + totalPages + ")");
    }

    private String marketTitle(String section) {
        return ColorUtil.color("&8✦ &#FFD980&lCosMarket &8• &7" + section);
    }

    private String marketPagedTitle(String section, int page, int totalPages) {
        if (totalPages <= 1) {
            return marketTitle(section);
        }
        return ColorUtil.color("&8✦ &#FFD980&lCosMarket &8• &7" + section + " &8(" + (page + 1) + "/" + totalPages + ")");
    }

    // ==========================================
    //      1. ГЛАВНОЕ МЕНЮ КОСМЕТИКИ (/cosmetics)
    // ==========================================

    public void openMainMenu(Player player) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        String coinsStr = ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency;

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.MAIN_HUB);
        Inventory inv = Bukkit.createInventory(holder, 54, title("Главное меню"));
        holder.setInventory(inv);

        fillFrame(inv);

        int totalItems = plugin.getCosmeticManager().getAllCosmetics().size();
        int totalUnlocked = plugin.getCosmeticManager().countTotalUnlocked(player);

        // Слот 4: Профиль коллекции и баланс монет (голова игрока)
        ItemStack profileHead = new ItemStack(Material.PLAYER_HEAD);
        if (profileHead.getItemMeta() instanceof SkullMeta skullMeta) {
            skullMeta.setOwningPlayer(player);
            skullMeta.setDisplayName(ColorUtil.color("&#F4A7B9&lВаш гардероб • " + player.getName()));
            List<String> lore = new ArrayList<>();
            lore.add(ColorUtil.color("&7Ваш баланс: &#FFD980&l" + coinsStr));
            lore.add(ColorUtil.color("&7Открыто косметики: &#A8E6CF" + totalUnlocked + "&8/&f" + totalItems));
            lore.add(ColorUtil.color("&7Активно разделов: &#FFD980" + profile.getEquippedCount() + "&8/&f" + CosmeticCategory.values().length));
            lore.add(ColorUtil.color("&7Статус эффектов: " + (profile.isPaused() ? "&cНа паузе" : "&aАктивны")));
            lore.add("");
            for (CosmeticCategory cat : CosmeticCategory.values()) {
                String eqId = profile.getEquippedId(cat);
                CosmeticItem eq = eqId != null ? plugin.getCosmeticManager().getById(eqId) : null;
                lore.add(ColorUtil.color("&8• &7" + cat.getPlainTitle() + ": " + (eq != null ? eq.getDisplayName() : "&8Не выбрано")));
            }
            lore.add("");
            lore.add(ColorUtil.color("&#F4A7B9▶ Нажмите, чтобы управлять активным набором"));
            skullMeta.setLore(lore);
            profileHead.setItemMeta(skullMeta);
        }
        inv.setItem(4, profileHead);

        // Все 10 разделов косметики (верхний ряд: 20..24; средний ряд: 29, 30, 32, 33; низ: 40)
        for (CosmeticCategory cat : CosmeticCategory.values()) {
            List<CosmeticItem> catItems = plugin.getCosmeticManager().getByCategory(cat);
            int unlocked = plugin.getCosmeticManager().countUnlocked(player, cat);
            String equippedId = profile.getEquippedId(cat);
            CosmeticItem equipped = equippedId != null ? plugin.getCosmeticManager().getById(equippedId) : null;

            List<String> lore = new ArrayList<>();
            lore.add(cat.getDescription());
            lore.add("");
            lore.add("&7Открыто: &#A8E6CF" + unlocked + "&8/&f" + catItems.size());
            lore.add("&7Установлено: " + (equipped != null ? equipped.getDisplayName() : "&8Ничего"));
            lore.add("");
            lore.add("&#F4A7B9▶ ЛКМ — Открыть раздел");
            if (equipped != null) {
                lore.add("&c▶ ПКМ — Быстро снять эффект");
            }

            inv.setItem(cat.getMainMenuSlot(), new ItemBuilder(cat.getIcon())
                    .name(cat.getColoredTitle() + " &8(&f" + unlocked + "/" + catItems.size() + "&8)")
                    .lore(lore)
                    .glow(equipped != null)
                    .hideFlags()
                    .build());
        }

        // Центральный слот 31: Баланс монет Coins и переход к активному набору
        inv.setItem(31, ItemBuilder.customHead(HEAD_CROWN)
                .name("&#FFD980&lВаш баланс: &f" + coinsStr)
                .lore(
                        "&7Общая валюта сервера &eCoins&7.",
                        "&7Плейсхолдер: &f%coins_balance%",
                        "",
                        "&7Активных слотов: &#A8E6CF" + profile.getEquippedCount() + "&8/&f" + CosmeticCategory.values().length,
                        "",
                        "&#A8E6CF▶ ЛКМ — Открыть активный набор",
                        "&#FFD980🛒 Витрина и покупка: &f/cosmarket"
                ).build());

        // Нижняя панель быстрых настроек отображения (47..51)
        inv.setItem(47, new ItemBuilder(profile.isSelfView() ? Material.ENDER_EYE : Material.ENDER_PEARL)
                .name("&b&lВид от 1-го лица (для себя): " + (profile.isSelfView() ? "&aВкл" : "&cСкрыто"))
                .lore(
                        "&7По умолчанию скрыто от 1-го лица,",
                        "&7чтобы партиклы не лезли в глаза!",
                        "&7Другие игроки видят всё &aВСЕГДА&7.",
                        "",
                        "&e▶ Переключить"
                )
                .glow(profile.isSelfView())
                .build());

        inv.setItem(48, new ItemBuilder(profile.isPaused() ? Material.GRAY_DYE : Material.LIME_DYE)
                .name("&e&lМои эффекты: " + (profile.isPaused() ? "&cСкрыты (Пауза)" : "&aОтображаются"))
                .lore(
                        "&7Временно скрыть всю свою косметику,",
                        "&7не снимая выбранные слоты.",
                        "",
                        "&e▶ Переключить паузу"
                ).build());

        inv.setItem(49, new ItemBuilder(Material.BARRIER)
                .name("&c&l✖ Снять всю косметику")
                .lore(
                        "&7Активно слотов: &f" + profile.getEquippedCount(),
                        "",
                        profile.getEquippedCount() > 0 ? "&c▶ Очистить все разделы" : "&8Нет активных эффектов"
                ).build());

        inv.setItem(50, new ItemBuilder(profile.isSeeOthers() ? Material.SPYGLASS : Material.GLASS_BOTTLE)
                .name("&#C4B5FD&lЧужая косметика: " + (profile.isSeeOthers() ? "&aВидна" : "&cСкрыта (FPS+)"))
                .lore(
                        "&7Отключите отображение чужих эффектов",
                        "&7и питомцев для повышения FPS.",
                        "",
                        "&e▶ Переключить"
                )
                .glow(profile.isSeeOthers())
                .build());

        inv.setItem(51, ItemBuilder.customHead(HEAD_PINK_ORB)
                .name("&#F4A7B9&lКак работает система?")
                .lore(
                        "&8• &7В каждом из &f" + CosmeticCategory.values().length + " разделов &7можно",
                        "  &7установить &eтолько 1 &7косметику.",
                        "&8• &7От 1-го лица партиклы скрыты по умолчанию,",
                        "  &7чтобы не мешать в бою — все остальные их видят!",
                        "&8• &7Титулы отображаются суффиксом прямо в &fTab&7.",
                        "&8• &7Нажмите &bПКМ &7по любому предмету для предпросмотра."
                ).build());

        player.openInventory(inv);
    }

    // ==========================================
    //    2. МЕНЮ КОНКРЕТНОГО РАЗДЕЛА (С ПАГИНАЦИЕЙ)
    // ==========================================

    public void openCategoryMenu(Player player, CosmeticCategory category, int page) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        FilterMode filter = playerFilters.getOrDefault(player.getUniqueId(), FilterMode.ALL);
        List<CosmeticItem> filtered = getFilteredCosmetics(player, category, filter);

        int totalPages = Math.max(1, (int) Math.ceil(filtered.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.CATEGORY_VIEW);
        holder.setCategory(category);
        holder.setPage(safePage);

        Inventory inv = Bukkit.createInventory(holder, 54, pagedTitle(category.getPlainTitle(), safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        String equippedId = profile.getEquippedId(category);
        CosmeticItem equipped = equippedId != null ? plugin.getCosmeticManager().getById(equippedId) : null;
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");

        // Верхняя инфо-иконка раздела (слот 4)
        inv.setItem(4, new ItemBuilder(category.getIcon())
                .name(category.getColoredTitle())
                .lore(
                        category.getDescription(),
                        "&7Лимит раздела: &eМаксимум 1 выбор",
                        "&7Баланс: &#FFD980" + ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency,
                        "&7Сейчас активно: " + (equipped != null ? equipped.getDisplayName() : "&8Не выбрано")
                )
                .glow(equipped != null)
                .hideFlags()
                .build());

        int start = safePage * SLOTS_28.length;
        int end = Math.min(filtered.size(), start + SLOTS_28.length);
        boolean showPrice = plugin.getConfig().getBoolean("settings.show-shop-price-preview", true);

        for (int i = start; i < end; i++) {
            CosmeticItem item = filtered.get(i);
            boolean unlocked = plugin.getCosmeticManager().hasAccess(player, item);
            boolean isEquipped = equipped != null && equipped.getId().equalsIgnoreCase(item.getId());

            Material displayMat = unlocked ? item.getIcon() : Material.GRAY_DYE;
            String prefixBadge = isEquipped ? "&a✔ " : (unlocked ? "&#A8E6CF✦ " : "&c🔒 ");

            List<String> lore = new ArrayList<>();
            lore.add("&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()));
            lore.add("&7Источник: " + plugin.getCosmeticManager().getObtainBadge(item.getObtainType()));
            if (item.getCategory() == CosmeticCategory.TITLES) {
                lore.add("&7В Tab: &f" + player.getName() + plugin.getTitleManager().formatTitleSuffix(item, 0.0));
            }
            if (item.getObtainNote() != null && !item.getObtainNote().isBlank()) {
                lore.add("");
                lore.add(item.getObtainNote());
            }
            lore.add("");

            if (isEquipped) {
                lore.add("&a★ АКТИВНО В ЭТОМ РАЗДЕЛЕ ★");
                lore.add("");
                lore.add("&e▶ ЛКМ — Снять из раздела");
                if (category == CosmeticCategory.TITLES) {
                    lore.add("&b▶ ПКМ — Предпросмотр в чате");
                } else if (category != CosmeticCategory.ARMOR) {
                    lore.add("&b▶ ПКМ — Предпросмотр (6 сек.)");
                }
            } else if (unlocked) {
                lore.add("&a✔ Доступ открыт");
                lore.add("");
                lore.add("&a▶ ЛКМ — Установить в раздел");
                if (category == CosmeticCategory.TITLES) {
                    lore.add("&b▶ ПКМ — Предпросмотр в чате");
                } else if (category != CosmeticCategory.ARMOR) {
                    lore.add("&b▶ ПКМ — Предпросмотр (6 сек.)");
                }
            } else {
                lore.add("&c🔒 Не разблокировано");
                lore.add(plugin.getCosmeticManager().getObtainLockedHint(item.getObtainType()));
                if (item.getObtainType() == ObtainType.SHOP && showPrice && item.getPrice() > 0) {
                    lore.add("&7Цена: &#FFD980" + ColorUtil.formatWithSpaces(item.getPrice()) + " " + currency);
                }
                if (player.hasPermission("cosmetics.admin")) {
                    lore.add("&8Право: " + item.getPermission());
                }
                lore.add("");
                if (item.getObtainType() == ObtainType.SHOP) {
                    lore.add("&#FFD980🛒 Купить можно в /cosmarket");
                }
                if (category == CosmeticCategory.TITLES) {
                    lore.add("&b▶ ПКМ — Предпросмотр в чате");
                } else if (category != CosmeticCategory.ARMOR) {
                    lore.add("&b▶ ПКМ — Примерить на 6 сек.");
                }
            }

            inv.setItem(SLOTS_28[i - start], new ItemBuilder(displayMat)
                    .name(prefixBadge + item.getDisplayName())
                    .lore(lore)
                    .color(unlocked ? item.getPrimaryColor() : null)
                    .glow(isEquipped)
                    .hideFlags()
                    .build());
        }

        if (filtered.isEmpty()) {
            inv.setItem(22, new ItemBuilder(Material.STRUCTURE_VOID)
                    .name("&7По выбранному фильтру ничего не найдено")
                    .lore("", "&e▶ Переключите фильтр кнопкой ниже!")
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        inv.setItem(47, new ItemBuilder(Material.HOPPER)
                .name("&#8EDCE8&lФильтр: &f" + filter.getLabel())
                .lore(
                        "&7Показывает: &e" + filter.getLabel(),
                        "",
                        "&#8EDCE8▶ Сменить фильтр"
                ).build());

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ В главное меню")
                .build());

        if (category == CosmeticCategory.PETS) {
            inv.setItem(48, new ItemBuilder(Material.NAME_TAG)
                    .name("&#FFD980&lИмя и цвет питомца")
                    .lore(
                            "&7Задайте своё имя до &f6 символов",
                            "&7и купите пастельный или анимированный цвет!",
                            "",
                            "&#FFD980▶ Открыть настройки питомца"
                    ).build());
        }

        if (equipped != null) {
            inv.setItem(51, new ItemBuilder(Material.RED_DYE)
                    .name("&c&l✖ Снять из раздела")
                    .lore(
                            "&7Сейчас надето: " + equipped.getDisplayName(),
                            "",
                            "&c▶ Очистить этот раздел"
                    ).build());
        } else {
            inv.setItem(51, new ItemBuilder(Material.LIGHT_GRAY_DYE)
                    .name("&7В разделе ничего не надето")
                    .lore("&8Выберите любой доступный предмет выше.")
                    .build());
        }

        player.openInventory(inv);
    }

    // ==========================================
    //    2.5. ВИТРИНА И МАГАЗИН (/cosmarket)
    // ==========================================

    public void openMarketHub(Player player) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        String coinsStr = ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency;

        Collection<CosmeticItem> allCosmetics = plugin.getCosmeticManager().getAllCosmetics();
        int totalItems = allCosmetics.size();
        int totalUnlocked = plugin.getCosmeticManager().countTotalUnlocked(player);
        int shopCount = countShopItems(allCosmetics);

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.MARKET_HUB);
        Inventory inv = Bukkit.createInventory(holder, 45, marketTitle("Витрина косметики"));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, ItemBuilder.customHead(HEAD_CROWN)
                .name("&#FFD980&lВаш баланс: &f" + coinsStr)
                .lore(
                        "&7Добро пожаловать в витрину косметики!",
                        "&7Здесь можно смотреть, примерять и покупать",
                        "&7косметику за &eCoins&7.",
                        "",
                        "&7Открыто у вас: &#A8E6CF" + totalUnlocked + "&8/&f" + totalItems,
                        "&7Доступно к покупке: &#FFD980" + shopCount + " &7предметов"
                ).build());

        inv.setItem(20, new ItemBuilder(Material.NETHER_STAR)
                .name("&#FFD980&lОбщая витрина")
                .lore(
                        "&7Открыть полный каталог всей косметики",
                        "&7сразу со всеми разделами и редкостями.",
                        "",
                        "&7Всего предметов: &f" + totalItems,
                        "&7В магазине: &#FFD980" + shopCount,
                        "",
                        "&#FFD980▶ ЛКМ — Открыть общую витрину"
                )
                .glow(true)
                .hideFlags()
                .build());

        List<String> catLore = new ArrayList<>();
        catLore.add("&7Просмотр и покупка косметики");
        catLore.add("&7по любому из &f" + CosmeticCategory.values().length + " &7разделов:");
        catLore.add("");
        for (CosmeticCategory cat : CosmeticCategory.values()) {
            int count = plugin.getCosmeticManager().getByCategory(cat).size();
            catLore.add("&8• " + cat.getColoredTitle() + " &8(&f" + count + "&8)");
        }
        catLore.add("");
        catLore.add("&#A8E6CF▶ ЛКМ — Выбрать категорию");

        inv.setItem(22, new ItemBuilder(Material.ENDER_CHEST)
                .name("&#A8E6CF&lПо категориям")
                .lore(catLore)
                .glow(true)
                .hideFlags()
                .build());

        List<String> rarLore = new ArrayList<>();
        rarLore.add("&7Просмотр и покупка косметики");
        rarLore.add("&7по редкости и сезонным коллекциям:");
        rarLore.add("");
        for (CosmeticRarity rarity : CosmeticRarity.values()) {
            int count = plugin.getCosmeticManager().getByRarity(rarity).size();
            if (count > 0) {
                rarLore.add("&8• " + plugin.getCosmeticManager().getRarityDisplay(rarity) + " &8(&f" + count + "&8)");
            }
        }
        rarLore.add("");
        rarLore.add("&#C4B5FD▶ ЛКМ — Выбрать редкость");

        inv.setItem(24, new ItemBuilder(Material.AMETHYST_CLUSTER)
                .name("&#C4B5FD&lПо редкостям")
                .lore(rarLore)
                .glow(true)
                .hideFlags()
                .build());

        inv.setItem(40, new ItemBuilder(Material.BARRIER)
                .name("&c&l✖ Закрыть витрину")
                .lore("&7Для экипировки используйте &f/cosmetics")
                .build());

        player.openInventory(inv);
    }

    public void openMarketCategoriesMenu(Player player) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        String coinsStr = ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency;

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.MARKET_CATEGORIES);
        Inventory inv = Bukkit.createInventory(holder, 54, marketTitle("Категории"));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(Material.ENDER_CHEST)
                .name("&#A8E6CF&lВитрина по категориям")
                .lore(
                        "&7Выберите нужный раздел косметики",
                        "&7для просмотра и покупки.",
                        "",
                        "&7Баланс: &#FFD980" + coinsStr
                )
                .glow(true)
                .build());

        for (CosmeticCategory cat : CosmeticCategory.values()) {
            List<CosmeticItem> catItems = plugin.getCosmeticManager().getByCategory(cat);
            int unlocked = plugin.getCosmeticManager().countUnlocked(player, cat);
            int shopCount = countShopItems(catItems);
            int minPrice = findMinShopPrice(catItems);

            List<String> lore = new ArrayList<>();
            lore.add(cat.getDescription());
            lore.add("");
            lore.add("&7Всего в разделе: &f" + catItems.size());
            lore.add("&7Открыто у вас: &#A8E6CF" + unlocked + "&8/&f" + catItems.size());
            lore.add("&7В продаже за Coins: &#FFD980" + shopCount);
            if (minPrice > 0) {
                lore.add("&7Цены от: &#FFD980" + ColorUtil.formatWithSpaces(minPrice) + " " + currency);
            }
            lore.add("");
            lore.add("&#FFD980▶ ЛКМ — Открыть витрину раздела");

            inv.setItem(cat.getMainMenuSlot(), new ItemBuilder(cat.getIcon())
                    .name(cat.getColoredTitle() + " &8(&f" + catItems.size() + "&8)")
                    .lore(lore)
                    .glow(shopCount > 0)
                    .hideFlags()
                    .build());
        }

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ Назад в CosMarket")
                .build());

        player.openInventory(inv);
    }

    public void openMarketRaritiesMenu(Player player) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        String coinsStr = ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency;

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.MARKET_RARITIES);
        Inventory inv = Bukkit.createInventory(holder, 54, marketTitle("Редкости"));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(Material.AMETHYST_CLUSTER)
                .name("&#C4B5FD&lВитрина по редкостям")
                .lore(
                        "&7Выберите редкость или коллекцию,",
                        "&7чтобы посмотреть и купить предметы.",
                        "",
                        "&7Баланс: &#FFD980" + coinsStr
                )
                .glow(true)
                .build());

        CosmeticRarity[] rarities = CosmeticRarity.values();
        for (int i = 0; i < rarities.length && i < RARITY_16_SLOTS.length; i++) {
            CosmeticRarity rarity = rarities[i];
            List<CosmeticItem> rarItems = plugin.getCosmeticManager().getByRarity(rarity);
            int unlocked = plugin.getCosmeticManager().countUnlocked(player, rarity);
            int shopCount = countShopItems(rarItems);
            int minPrice = findMinShopPrice(rarItems);
            String rarityName = plugin.getCosmeticManager().getRarityDisplay(rarity);

            List<String> lore = new ArrayList<>();
            lore.add("&7Предметов этой редкости: &f" + rarItems.size());
            lore.add("&7Открыто у вас: &#A8E6CF" + unlocked + "&8/&f" + rarItems.size());
            lore.add("&7В продаже за Coins: &#FFD980" + shopCount);
            if (minPrice > 0) {
                lore.add("&7Цены от: &#FFD980" + ColorUtil.formatWithSpaces(minPrice) + " " + currency);
            }
            lore.add("");
            lore.add(rarItems.isEmpty() ? "&8Пока нет предметов" : "&#FFD980▶ ЛКМ — Открыть эту редкость");

            inv.setItem(RARITY_16_SLOTS[i], new ItemBuilder(rarity.getIcon())
                    .name(rarityName + " &8(&f" + rarItems.size() + "&8)")
                    .lore(lore)
                    .glow(!rarItems.isEmpty() && shopCount > 0)
                    .hideFlags()
                    .build());
        }

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ Назад в CosMarket")
                .build());

        player.openInventory(inv);
    }

    public void openMarketShowcase(Player player, CosmeticCategory categoryFilter, CosmeticRarity rarityFilter, int page) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        FilterMode filter = playerFilters.getOrDefault(player.getUniqueId(), FilterMode.ALL);
        List<CosmeticItem> items = getMarketItems(player, categoryFilter, rarityFilter, filter);

        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.MARKET_SHOWCASE);
        holder.setCategory(categoryFilter);
        holder.setRarity(rarityFilter);
        holder.setPage(safePage);

        String sectionName;
        Material headerIcon;
        String headerTitle;
        if (categoryFilter != null) {
            sectionName = categoryFilter.getPlainTitle() + " (" + items.size() + ")";
            headerIcon = categoryFilter.getIcon();
            headerTitle = categoryFilter.getColoredTitle();
        } else if (rarityFilter != null) {
            sectionName = rarityFilter.getPlainName() + " (" + items.size() + ")";
            headerIcon = rarityFilter.getIcon();
            headerTitle = plugin.getCosmeticManager().getRarityDisplay(rarityFilter);
        } else {
            sectionName = "Общая витрина (" + items.size() + ")";
            headerIcon = Material.NETHER_STAR;
            headerTitle = "&#FFD980&lОбщая витрина косметики";
        }

        Inventory inv = Bukkit.createInventory(holder, 54, marketPagedTitle(sectionName, safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        inv.setItem(4, new ItemBuilder(headerIcon)
                .name(headerTitle)
                .lore(
                        "&7Найдено предметов: &f" + items.size(),
                        "&7Фильтр: &e" + filter.getLabel(),
                        "&7Баланс: &#FFD980" + ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency,
                        "",
                        "&7ЛКМ — Купить / Надеть • ПКМ — Примерка"
                )
                .glow(true)
                .hideFlags()
                .build());

        int start = safePage * SLOTS_28.length;
        int end = Math.min(items.size(), start + SLOTS_28.length);

        for (int i = start; i < end; i++) {
            CosmeticItem item = items.get(i);
            boolean unlocked = plugin.getCosmeticManager().hasAccess(player, item);
            String eqId = profile.getEquippedId(item.getCategory());
            boolean isEquipped = eqId != null && eqId.equalsIgnoreCase(item.getId());
            boolean canBuy = !unlocked && item.getObtainType() == ObtainType.SHOP && item.getPrice() > 0;

            Material displayMat = item.getIcon();
            String prefixBadge = isEquipped ? "&a✔ " : (unlocked ? "&#A8E6CF✦ " : (canBuy ? "&#FFD980🛒 " : "&c🔒 "));

            List<String> lore = new ArrayList<>();
            lore.add("&7Раздел: " + item.getCategory().getColoredTitle());
            lore.add("&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()));
            lore.add("&7Источник: " + plugin.getCosmeticManager().getObtainBadge(item.getObtainType()));
            if (item.getCategory() == CosmeticCategory.TITLES) {
                lore.add("&7В Tab: &f" + player.getName() + plugin.getTitleManager().formatTitleSuffix(item, 0.0));
            }
            if (item.getObtainNote() != null && !item.getObtainNote().isBlank()) {
                lore.add("");
                lore.add(item.getObtainNote());
            }
            lore.add("");

            if (isEquipped) {
                lore.add("&a★ АКТИВНО ★");
                lore.add("&e▶ ЛКМ — Снять эффект");
            } else if (unlocked) {
                lore.add("&a✔ У вас открыто");
                lore.add("&a▶ ЛКМ — Надеть сразу");
            } else if (canBuy) {
                lore.add("&7Цена: &#FFD980&l" + ColorUtil.formatWithSpaces(item.getPrice()) + " " + currency);
                if (profile.getCoins() >= item.getPrice()) {
                    lore.add("&a▶ ЛКМ — Купить за Coins");
                } else {
                    lore.add("&c✖ Недостаточно Coins");
                }
            } else {
                lore.add("&c🔒 Не разблокировано");
                lore.add(plugin.getCosmeticManager().getObtainLockedHint(item.getObtainType()));
            }
            if (item.getCategory() == CosmeticCategory.TITLES) {
                lore.add("&b▶ ПКМ — Предпросмотр в чате");
            } else if (item.getCategory() != CosmeticCategory.ARMOR) {
                lore.add("&b▶ ПКМ — Предпросмотр (6 сек.)");
            }

            inv.setItem(SLOTS_28[i - start], new ItemBuilder(displayMat)
                    .name(prefixBadge + item.getDisplayName())
                    .lore(lore)
                    .color(item.getPrimaryColor())
                    .glow(isEquipped)
                    .hideFlags()
                    .build());
        }

        if (items.isEmpty()) {
            inv.setItem(22, new ItemBuilder(Material.STRUCTURE_VOID)
                    .name("&7По выбранным параметрам ничего не найдено")
                    .lore("", "&e▶ Смените фильтр кнопкой ниже или вернитесь назад.")
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        inv.setItem(47, new ItemBuilder(Material.HOPPER)
                .name("&#8EDCE8&lФильтр: &f" + filter.getLabel())
                .lore(
                        "&7Показывает: &e" + filter.getLabel(),
                        "",
                        "&#8EDCE8▶ Сменить фильтр"
                ).build());

        String backLabel = categoryFilter != null ? "&c◀ К категориям"
                : (rarityFilter != null ? "&c◀ К редкостям" : "&c◀ В CosMarket");
        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name(backLabel)
                .build());

        player.openInventory(inv);
    }

    public void openMarketConfirmBuy(Player player, CosmeticItem item, CosmeticCategory returnCategory, CosmeticRarity returnRarity, int returnPage) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        long balanceAfter = Math.max(0L, profile.getCoins() - item.getPrice());

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.MARKET_CONFIRM_BUY);
        holder.setCategory(returnCategory);
        holder.setRarity(returnRarity);
        holder.setPage(returnPage);
        holder.setConfirmItemId(item.getId());

        Inventory inv = Bukkit.createInventory(holder, 27, marketTitle("Покупка"));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(11, new ItemBuilder(Material.LIME_CONCRETE)
                .name("&a&l✔ Подтвердить покупку")
                .lore(
                        "&7Товар: " + item.getDisplayName(),
                        "&7Цена: &#FFD980" + ColorUtil.formatWithSpaces(item.getPrice()) + " " + currency,
                        "&7Остаток после покупки: &f" + ColorUtil.formatWithSpaces(balanceAfter) + " " + currency,
                        "",
                        "&a▶ Нажмите, чтобы купить!"
                )
                .glow(true)
                .build());

        inv.setItem(13, new ItemBuilder(item.getIcon())
                .name(item.getDisplayName())
                .lore(
                        "&7Раздел: " + item.getCategory().getColoredTitle(),
                        "&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()),
                        "&7Цена: &#FFD980&l" + ColorUtil.formatWithSpaces(item.getPrice()) + " " + currency
                )
                .color(item.getPrimaryColor())
                .hideFlags()
                .build());

        inv.setItem(15, new ItemBuilder(Material.RED_CONCRETE)
                .name("&c&l✖ Отмена")
                .lore("&7Вернуться назад в витрину.")
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //      3. ОКНО ВСЕХ 10 АКТИВНЫХ СЛОТОВ ИГРОКА
    // ==========================================

    public void openActiveLoadoutMenu(Player player) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.ACTIVE_LOADOUT);
        Inventory inv = Bukkit.createInventory(holder, 45, title("Активный набор"));
        holder.setInventory(inv);

        fillFrame(inv);

        CosmeticCategory[] categories = CosmeticCategory.values();
        for (int i = 0; i < categories.length && i < LOADOUT_10_SLOTS.length; i++) {
            CosmeticCategory cat = categories[i];
            String eqId = profile.getEquippedId(cat);
            CosmeticItem item = eqId != null ? plugin.getCosmeticManager().getById(eqId) : null;

            if (item != null) {
                inv.setItem(LOADOUT_10_SLOTS[i], new ItemBuilder(item.getIcon())
                        .name(cat.getColoredTitle() + "&8: " + item.getDisplayName())
                        .lore(
                                "&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()),
                                "",
                                "&#F4A7B9▶ ЛКМ — Сменить в разделе",
                                "&c▶ ПКМ — Снять эффект"
                        )
                        .color(item.getPrimaryColor())
                        .glow(true)
                        .hideFlags()
                        .build());
            } else {
                inv.setItem(LOADOUT_10_SLOTS[i], new ItemBuilder(Material.LIGHT_GRAY_STAINED_GLASS_PANE)
                        .name(cat.getColoredTitle() + "&8: &7Пусто")
                        .lore(
                                "&7В этом разделе ничего не установлено.",
                                "",
                                "&#A8E6CF▶ ЛКМ — Выбрать эффект"
                        ).build());
            }
        }

        inv.setItem(38, new ItemBuilder(Material.BARRIER)
                .name("&c&l✖ Снять абсолютно всё")
                .lore("&7Очистить сразу все " + CosmeticCategory.values().length + " разделов.")
                .build());

        inv.setItem(40, new ItemBuilder(Material.ARROW)
                .name("&c◀ В главное меню")
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //      4. НАСТРОЙКА ИМЕНИ И ЦВЕТА ПИТОМЦА
    // ==========================================

    private static final int[] COLOR_SLOTS = {19, 20, 21, 22, 23, 24, 25, 29, 30, 31, 32, 33};

    public void openPetCustomizeMenu(Player player) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        String coinsStr = ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency;
        PetNameColor activeColor = PetNameColor.fromId(profile.getPetNameColorId());
        String curName = profile.getPetName() != null ? profile.getPetName() : "По умолчанию";

        CosmeticsMenuHolder holder = new CosmeticsMenuHolder(MenuType.PET_CUSTOMIZE);
        Inventory inv = Bukkit.createInventory(holder, 45, title("Имя и цвет питомца"));
        holder.setInventory(inv);

        fillFrame(inv);

        // Слот 4: Баланс
        inv.setItem(4, ItemBuilder.customHead(HEAD_CROWN)
                .name("&#FFD980&lВаш баланс: &f" + coinsStr)
                .lore("&7Покупайте пастельные и анимированные", "&7цвета для имени вашего питомца!")
                .build());

        // Слот 13: Имя питомца (до 6 символов)
        inv.setItem(13, new ItemBuilder(Material.NAME_TAG)
                .name("&#F4A7B9&lИмя питомца: " + activeColor.formatName(curName, 0.0))
                .lore(
                        "&7Максимум: &f6 символов",
                        "&7Текущее: &e" + curName,
                        "",
                        "&a▶ ЛКМ — Ввести новое имя в чат",
                        "&c▶ ПКМ — Сбросить на стандартное"
                )
                .glow(profile.getPetName() != null)
                .build());

        // Слоты цветов
        PetNameColor[] colors = PetNameColor.values();
        for (int i = 0; i < colors.length && i < COLOR_SLOTS.length; i++) {
            PetNameColor c = colors[i];
            boolean unlocked = profile.hasPetColor(c);
            boolean selected = activeColor == c;

            List<String> lore = new ArrayList<>();
            lore.add(c.isAnimated() ? "&#F4A7B9✦ Анимированный перелив" : "&7Пастельный оттенок");
            lore.add("&7Пример: " + c.formatName(profile.getPetName() != null ? profile.getPetName() : "Мурзик", 0.0));
            lore.add("");
            if (selected) {
                lore.add("&a★ ВЫБРАНО ★");
            } else if (unlocked) {
                lore.add("&a✔ Куплено");
                lore.add("&e▶ ЛКМ — Выбрать этот цвет");
            } else {
                lore.add("&c🔒 Не куплено");
                lore.add("&7Цена: &#FFD980" + ColorUtil.formatWithSpaces(c.getPrice()) + " " + currency);
                lore.add("");
                lore.add(profile.getCoins() >= c.getPrice()
                        ? "&a▶ ЛКМ — Купить за Coins"
                        : "&c✖ Недостаточно Coins");
            }

            inv.setItem(COLOR_SLOTS[i], new ItemBuilder(c.getIcon())
                    .name((selected ? "&a✔ " : (unlocked ? "&#A8E6CF✦ " : "&c🔒 ")) + c.getDisplayName())
                    .lore(lore)
                    .glow(selected)
                    .hideFlags()
                    .build());
        }

        inv.setItem(40, new ItemBuilder(Material.ARROW)
                .name("&c◀ Назад к питомцам")
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //          ОБРАБОТКА КЛИКОВ В GUI
    // ==========================================

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof CosmeticsMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!(event.getView().getTopInventory().getHolder() instanceof CosmeticsMenuHolder holder)) {
            return;
        }
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR
                || clicked.getType() == Material.GRAY_STAINED_GLASS_PANE
                || clicked.getType() == Material.PINK_STAINED_GLASS_PANE) {
            return;
        }

        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);

        switch (holder.getType()) {
            case MAIN_HUB -> {
                if (slot == 4 || slot == 31) {
                    playClick(player);
                    openActiveLoadoutMenu(player);
                    return;
                }
                if (slot == 47) {
                    profile.setSelfView(!profile.isSelfView());
                    plugin.getProfileManager().saveProfile(profile);
                    playClick(player);
                    ColorUtil.sendActionBar(player, plugin.getConfig().getString(
                            profile.isSelfView() ? "messages.toggled-self-on" : "messages.toggled-self-off", ""));
                    openMainMenu(player);
                    return;
                }
                if (slot == 48) {
                    profile.setPaused(!profile.isPaused());
                    if (profile.isPaused()) {
                        plugin.getArmorManager().clearCosmeticArmor(player);
                        plugin.getPetManager().despawnPet(player.getUniqueId());
                        plugin.getTitleManager().updatePlayer(player);
                    } else {
                        plugin.getTitleManager().updatePlayer(player);
                    }
                    plugin.getProfileManager().saveProfile(profile);
                    playClick(player);
                    ColorUtil.sendActionBar(player, plugin.getConfig().getString(
                            profile.isPaused() ? "messages.toggled-pause-on" : "messages.toggled-pause-off", ""));
                    openMainMenu(player);
                    return;
                }
                if (slot == 49) {
                    if (profile.getEquippedCount() > 0) {
                        profile.clearAll();
                        plugin.getArmorManager().clearCosmeticArmor(player);
                        plugin.getPetManager().despawnPet(player.getUniqueId());
                        plugin.getTitleManager().updatePlayer(player);
                        plugin.getProfileManager().saveProfile(profile);
                        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.9f, 0.9f);
                        ColorUtil.sendActionBar(player, plugin.getConfig().getString("messages.cleared-all", ""));
                        openMainMenu(player);
                    }
                    return;
                }
                if (slot == 50) {
                    profile.setSeeOthers(!profile.isSeeOthers());
                    plugin.getProfileManager().saveProfile(profile);
                    playClick(player);
                    ColorUtil.sendActionBar(player, plugin.getConfig().getString(
                            profile.isSeeOthers() ? "messages.toggled-others-on" : "messages.toggled-others-off", ""));
                    openMainMenu(player);
                    return;
                }

                for (CosmeticCategory cat : CosmeticCategory.values()) {
                    if (cat.getMainMenuSlot() == slot) {
                        if (event.isRightClick() && profile.getEquippedId(cat) != null) {
                            unequipCategoryCleanly(player, profile, cat);
                            openMainMenu(player);
                        } else {
                            playClick(player);
                            openCategoryMenu(player, cat, 0);
                        }
                        return;
                    }
                }
            }
            case CATEGORY_VIEW -> {
                CosmeticCategory category = holder.getCategory();
                int page = holder.getPage();
                if (slot == 49) {
                    playClick(player);
                    openMainMenu(player);
                    return;
                }
                if (slot == 48 && category == CosmeticCategory.PETS) {
                    playClick(player);
                    openPetCustomizeMenu(player);
                    return;
                }
                if (slot == 45 && page > 0) {
                    playClick(player);
                    openCategoryMenu(player, category, page - 1);
                    return;
                }
                if (slot == 53) {
                    playClick(player);
                    openCategoryMenu(player, category, page + 1);
                    return;
                }
                if (slot == 47) {
                    FilterMode cur = playerFilters.getOrDefault(player.getUniqueId(), FilterMode.ALL);
                    playerFilters.put(player.getUniqueId(), cur.next());
                    playClick(player);
                    openCategoryMenu(player, category, 0);
                    return;
                }
                if (slot == 51 && profile.getEquippedId(category) != null) {
                    unequipCategoryCleanly(player, profile, category);
                    openCategoryMenu(player, category, page);
                    return;
                }

                int localIdx = get28SlotIndex(slot);
                if (localIdx < 0) return;

                FilterMode filter = playerFilters.getOrDefault(player.getUniqueId(), FilterMode.ALL);
                List<CosmeticItem> filtered = getFilteredCosmetics(player, category, filter);
                int globalIdx = page * SLOTS_28.length + localIdx;
                if (globalIdx >= filtered.size()) return;

                CosmeticItem chosen = filtered.get(globalIdx);

                // ПКМ — живой предпросмотр партиклов, мини-питомца или титула
                if (event.isRightClick() && category != CosmeticCategory.ARMOR) {
                    player.closeInventory();
                    plugin.getParticleRenderer().startPreview(player, chosen);
                    if (category != CosmeticCategory.TITLES) {
                        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.25f);
                        ColorUtil.send(player, plugin.getPrefix(),
                                "&#A8E6CF👁 Предпросмотр " + chosen.getDisplayName() + " &#A8E6CFзапущен на 6 сек.!");
                    } else {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
                    }
                    return;
                }

                // ЛКМ — установка или снятие (с проверкой права!)
                if (!plugin.getCosmeticManager().hasAccess(player, chosen)) {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    if (chosen.getObtainType() == ObtainType.SHOP) {
                        ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.shop-coming-soon", ""));
                    } else {
                        ColorUtil.send(player, plugin.getPrefix(),
                                plugin.getConfig().getString("messages.cosmetic-locked", "")
                                        .replace("%perm%", chosen.getPermission()));
                    }
                    return;
                }

                String curEq = profile.getEquippedId(category);
                if (curEq != null && curEq.equalsIgnoreCase(chosen.getId())) {
                    unequipCategoryCleanly(player, profile, category);
                } else {
                    profile.setEquipped(category, chosen.getId());
                    profile.setPaused(false);
                    if (category == CosmeticCategory.ARMOR) {
                        plugin.getArmorManager().applyArmor(player, chosen);
                    } else if (category == CosmeticCategory.PETS) {
                        plugin.getPetManager().despawnPet(player.getUniqueId());
                    } else if (category == CosmeticCategory.TITLES) {
                        plugin.getTitleManager().updatePlayer(player);
                    }
                    plugin.getProfileManager().saveProfile(profile);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.75f, 1.45f);
                    ColorUtil.sendActionBar(player,
                            plugin.getConfig().getString("messages.equipped", "")
                                    .replace("%cosmetic%", chosen.getDisplayName())
                                    .replace("%category%", category.getPlainTitle()));
                }
                openCategoryMenu(player, category, page);
            }
            case MARKET_HUB -> {
                if (slot == 20) {
                    playClick(player);
                    openMarketShowcase(player, null, null, 0);
                    return;
                }
                if (slot == 22) {
                    playClick(player);
                    openMarketCategoriesMenu(player);
                    return;
                }
                if (slot == 24) {
                    playClick(player);
                    openMarketRaritiesMenu(player);
                    return;
                }
                if (slot == 40) {
                    playClick(player);
                    player.closeInventory();
                }
            }
            case MARKET_CATEGORIES -> {
                if (slot == 49) {
                    playClick(player);
                    openMarketHub(player);
                    return;
                }
                for (CosmeticCategory cat : CosmeticCategory.values()) {
                    if (cat.getMainMenuSlot() == slot) {
                        playClick(player);
                        openMarketShowcase(player, cat, null, 0);
                        return;
                    }
                }
            }
            case MARKET_RARITIES -> {
                if (slot == 49) {
                    playClick(player);
                    openMarketHub(player);
                    return;
                }
                CosmeticRarity[] rarities = CosmeticRarity.values();
                for (int i = 0; i < RARITY_16_SLOTS.length && i < rarities.length; i++) {
                    if (RARITY_16_SLOTS[i] == slot) {
                        playClick(player);
                        openMarketShowcase(player, null, rarities[i], 0);
                        return;
                    }
                }
            }
            case MARKET_SHOWCASE -> {
                CosmeticCategory catFilter = holder.getCategory();
                CosmeticRarity rarFilter = holder.getRarity();
                int page = holder.getPage();

                if (slot == 49) {
                    playClick(player);
                    if (catFilter != null) {
                        openMarketCategoriesMenu(player);
                    } else if (rarFilter != null) {
                        openMarketRaritiesMenu(player);
                    } else {
                        openMarketHub(player);
                    }
                    return;
                }
                if (slot == 45 && page > 0) {
                    playClick(player);
                    openMarketShowcase(player, catFilter, rarFilter, page - 1);
                    return;
                }
                if (slot == 53) {
                    playClick(player);
                    openMarketShowcase(player, catFilter, rarFilter, page + 1);
                    return;
                }
                if (slot == 47) {
                    FilterMode cur = playerFilters.getOrDefault(player.getUniqueId(), FilterMode.ALL);
                    playerFilters.put(player.getUniqueId(), cur.next());
                    playClick(player);
                    openMarketShowcase(player, catFilter, rarFilter, 0);
                    return;
                }

                int localIdx = get28SlotIndex(slot);
                if (localIdx < 0) return;

                FilterMode filter = playerFilters.getOrDefault(player.getUniqueId(), FilterMode.ALL);
                List<CosmeticItem> items = getMarketItems(player, catFilter, rarFilter, filter);
                int globalIdx = page * SLOTS_28.length + localIdx;
                if (globalIdx >= items.size()) return;

                CosmeticItem chosen = items.get(globalIdx);
                CosmeticCategory category = chosen.getCategory();

                if (event.isRightClick() && category != CosmeticCategory.ARMOR) {
                    player.closeInventory();
                    plugin.getParticleRenderer().startPreview(player, chosen);
                    if (category != CosmeticCategory.TITLES) {
                        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.25f);
                        ColorUtil.send(player, plugin.getPrefix(),
                                "&#A8E6CF👁 Предпросмотр " + chosen.getDisplayName() + " &#A8E6CFзапущен на 6 сек.!");
                    } else {
                        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
                    }
                    return;
                }

                if (plugin.getCosmeticManager().hasAccess(player, chosen)) {
                    String curEq = profile.getEquippedId(category);
                    if (curEq != null && curEq.equalsIgnoreCase(chosen.getId())) {
                        unequipCategoryCleanly(player, profile, category);
                    } else {
                        profile.setEquipped(category, chosen.getId());
                        profile.setPaused(false);
                        if (category == CosmeticCategory.ARMOR) {
                            plugin.getArmorManager().applyArmor(player, chosen);
                        } else if (category == CosmeticCategory.PETS) {
                            plugin.getPetManager().despawnPet(player.getUniqueId());
                        } else if (category == CosmeticCategory.TITLES) {
                            plugin.getTitleManager().updatePlayer(player);
                        }
                        plugin.getProfileManager().saveProfile(profile);
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.75f, 1.45f);
                        ColorUtil.sendActionBar(player,
                                plugin.getConfig().getString("messages.equipped", "")
                                        .replace("%cosmetic%", chosen.getDisplayName())
                                        .replace("%category%", category.getPlainTitle()));
                    }
                    openMarketShowcase(player, catFilter, rarFilter, page);
                    return;
                }

                if (chosen.getObtainType() == ObtainType.SHOP && chosen.getPrice() > 0) {
                    String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
                    if (profile.getCoins() < chosen.getPrice()) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        String msg = plugin.getConfig().getString("messages.not-enough-coins",
                                        "&cНедостаточно Coins! Нужно: &#FFD980%price% %currency% &8(у вас: &f%balance% %currency%&8)")
                                .replace("%price%", ColorUtil.formatWithSpaces(chosen.getPrice()))
                                .replace("%balance%", ColorUtil.formatWithSpaces(profile.getCoins()))
                                .replace("%currency%", currency);
                        ColorUtil.send(player, plugin.getPrefix(), msg);
                        return;
                    }
                    playClick(player);
                    openMarketConfirmBuy(player, chosen, catFilter, rarFilter, page);
                    return;
                }

                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                ColorUtil.send(player, plugin.getPrefix(),
                        plugin.getCosmeticManager().getObtainLockedHint(chosen.getObtainType()));
            }
            case MARKET_CONFIRM_BUY -> {
                CosmeticCategory retCat = holder.getCategory();
                CosmeticRarity retRar = holder.getRarity();
                int retPage = holder.getPage();

                if (slot == 15) {
                    playClick(player);
                    openMarketShowcase(player, retCat, retRar, retPage);
                    return;
                }
                if (slot == 11) {
                    CosmeticItem item = plugin.getCosmeticManager().getById(holder.getConfirmItemId());
                    if (item == null) {
                        openMarketShowcase(player, retCat, retRar, retPage);
                        return;
                    }
                    if (plugin.getCosmeticManager().hasAccess(player, item)) {
                        playClick(player);
                        openMarketShowcase(player, retCat, retRar, retPage);
                        return;
                    }
                    String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
                    if (item.getObtainType() != ObtainType.SHOP || item.getPrice() <= 0 || !profile.withdrawCoins(item.getPrice())) {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        String msg = plugin.getConfig().getString("messages.not-enough-coins",
                                        "&cНедостаточно Coins! Нужно: &#FFD980%price% %currency% &8(у вас: &f%balance% %currency%&8)")
                                .replace("%price%", ColorUtil.formatWithSpaces(item.getPrice()))
                                .replace("%balance%", ColorUtil.formatWithSpaces(profile.getCoins()))
                                .replace("%currency%", currency);
                        ColorUtil.send(player, plugin.getPrefix(), msg);
                        openMarketShowcase(player, retCat, retRar, retPage);
                        return;
                    }
                    profile.unlockCosmetic(item.getId());
                    plugin.getProfileManager().saveProfile(profile);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.35f);
                    String purchasedMsg = plugin.getConfig().getString("messages.cosmetic-purchased",
                                    "&aВы успешно купили %cosmetic% &aза &#FFD980%price% %currency%&a!")
                            .replace("%cosmetic%", item.getDisplayName())
                            .replace("%price%", ColorUtil.formatWithSpaces(item.getPrice()))
                            .replace("%currency%", currency);
                    ColorUtil.send(player, plugin.getPrefix(), purchasedMsg);
                    openMarketShowcase(player, retCat, retRar, retPage);
                }
            }
            case ACTIVE_LOADOUT -> {
                if (slot == 40) {
                    playClick(player);
                    openMainMenu(player);
                    return;
                }
                if (slot == 38) {
                    if (profile.getEquippedCount() > 0) {
                        profile.clearAll();
                        plugin.getArmorManager().clearCosmeticArmor(player);
                        plugin.getPetManager().despawnPet(player.getUniqueId());
                        plugin.getTitleManager().updatePlayer(player);
                        plugin.getProfileManager().saveProfile(profile);
                        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.9f, 0.9f);
                        ColorUtil.send(player, plugin.getPrefix(), plugin.getConfig().getString("messages.cleared-all", ""));
                        openActiveLoadoutMenu(player);
                    }
                    return;
                }
                CosmeticCategory[] categories = CosmeticCategory.values();
                for (int i = 0; i < LOADOUT_10_SLOTS.length && i < categories.length; i++) {
                    if (LOADOUT_10_SLOTS[i] == slot) {
                        CosmeticCategory cat = categories[i];
                        if (event.isRightClick() && profile.getEquippedId(cat) != null) {
                            unequipCategoryCleanly(player, profile, cat);
                            openActiveLoadoutMenu(player);
                        } else {
                            playClick(player);
                            openCategoryMenu(player, cat, 0);
                        }
                        return;
                    }
                }
            }
            case PET_CUSTOMIZE -> {
                if (slot == 40) {
                    playClick(player);
                    openCategoryMenu(player, CosmeticCategory.PETS, 0);
                    return;
                }
                if (slot == 13) {
                    if (event.isRightClick()) {
                        profile.setPetName(null);
                        plugin.getProfileManager().saveProfile(profile);
                        playClick(player);
                        ColorUtil.send(player, plugin.getPrefix(), "&eИмя питомца сброшено на стандартное.");
                        openPetCustomizeMenu(player);
                    } else {
                        player.closeInventory();
                        pendingPetRename.add(player.getUniqueId());
                        ColorUtil.send(player, plugin.getPrefix(),
                                "&#F4A7B9✍ Введите новое имя питомца в чат &7(до &f6 символов&7, или напишите &cотмена&7):");
                    }
                    return;
                }
                PetNameColor[] colors = PetNameColor.values();
                for (int i = 0; i < COLOR_SLOTS.length && i < colors.length; i++) {
                    if (COLOR_SLOTS[i] == slot) {
                        PetNameColor chosen = colors[i];
                        if (profile.hasPetColor(chosen)) {
                            profile.setPetNameColorId(chosen.getId());
                            plugin.getProfileManager().saveProfile(profile);
                            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                            ColorUtil.send(player, plugin.getPrefix(), "&aЦвет имени питомца изменён на " + chosen.getDisplayName() + "&a!");
                        } else {
                            if (!profile.withdrawCoins(chosen.getPrice())) {
                                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                                String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
                                ColorUtil.send(player, plugin.getPrefix(), "&cНедостаточно Coins! Нужно: &#FFD980"
                                        + ColorUtil.formatWithSpaces(chosen.getPrice()) + " " + currency);
                                return;
                            }
                            profile.unlockPetColor(chosen);
                            profile.setPetNameColorId(chosen.getId());
                            plugin.getProfileManager().saveProfile(profile);
                            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.35f);
                            ColorUtil.send(player, plugin.getPrefix(), "&aВы купили и выбрали цвет " + chosen.getDisplayName() + "&a!");
                        }
                        openPetCustomizeMenu(player);
                        return;
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatPetRename(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (!pendingPetRename.remove(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        String msg = ChatColor.stripColor(event.getMessage()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            if (msg.equalsIgnoreCase("отмена") || msg.equalsIgnoreCase("cancel")) {
                ColorUtil.send(player, plugin.getPrefix(), "&eИзменение имени питомца отменено.");
                openPetCustomizeMenu(player);
                return;
            }
            String clean = msg.replaceAll("\\s+", "");
            if (clean.isEmpty()) {
                ColorUtil.send(player, plugin.getPrefix(), "&cИмя не может быть пустым!");
                openPetCustomizeMenu(player);
                return;
            }
            if (clean.length() > 6) {
                clean = clean.substring(0, 6);
            }
            PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
            profile.setPetName(clean);
            plugin.getProfileManager().saveProfile(profile);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
            ColorUtil.send(player, plugin.getPrefix(), "&aИмя питомца изменено на &f" + clean + "&a!");
            openPetCustomizeMenu(player);
        });
    }

    private void unequipCategoryCleanly(Player player, PlayerCosmeticProfile profile, CosmeticCategory category) {
        profile.unequip(category);
        if (category == CosmeticCategory.ARMOR) {
            plugin.getArmorManager().clearCosmeticArmor(player);
        } else if (category == CosmeticCategory.PETS) {
            plugin.getPetManager().despawnPet(player.getUniqueId());
        } else if (category == CosmeticCategory.TITLES) {
            plugin.getTitleManager().updatePlayer(player);
        }
        plugin.getProfileManager().saveProfile(profile);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.8f, 0.85f);
        ColorUtil.sendActionBar(player,
                plugin.getConfig().getString("messages.unequipped", "")
                        .replace("%category%", category.getPlainTitle()));
    }

    // ==========================================
    //      ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ GUI
    // ==========================================

    private List<CosmeticItem> getMarketItems(Player player, CosmeticCategory categoryFilter, CosmeticRarity rarityFilter, FilterMode mode) {
        Collection<CosmeticItem> base;
        if (categoryFilter != null) {
            base = plugin.getCosmeticManager().getByCategory(categoryFilter);
        } else if (rarityFilter != null) {
            base = plugin.getCosmeticManager().getByRarity(rarityFilter);
        } else {
            base = plugin.getCosmeticManager().getAllCosmetics();
        }
        List<CosmeticItem> result = new ArrayList<>();
        for (CosmeticItem item : base) {
            if (categoryFilter != null && item.getCategory() != categoryFilter) {
                continue;
            }
            if (rarityFilter != null && item.getRarity() != rarityFilter) {
                continue;
            }
            switch (mode) {
                case UNLOCKED -> {
                    if (plugin.getCosmeticManager().hasAccess(player, item)) {
                        result.add(item);
                    }
                }
                case SHOP -> {
                    if (item.getObtainType() == ObtainType.SHOP) {
                        result.add(item);
                    }
                }
                case QUEST -> {
                    if (item.getObtainType() != ObtainType.SHOP) {
                        result.add(item);
                    }
                }
                default -> result.add(item);
            }
        }
        return result;
    }

    private int countShopItems(Collection<CosmeticItem> items) {
        int count = 0;
        for (CosmeticItem item : items) {
            if (item.getObtainType() == ObtainType.SHOP && item.getPrice() > 0) {
                count++;
            }
        }
        return count;
    }

    private int findMinShopPrice(Collection<CosmeticItem> items) {
        int min = Integer.MAX_VALUE;
        for (CosmeticItem item : items) {
            if (item.getObtainType() == ObtainType.SHOP && item.getPrice() > 0 && item.getPrice() < min) {
                min = item.getPrice();
            }
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    private List<CosmeticItem> getFilteredCosmetics(Player player, CosmeticCategory category, FilterMode mode) {
        List<CosmeticItem> raw = plugin.getCosmeticManager().getByCategory(category);
        if (mode == FilterMode.ALL) {
            return raw;
        }
        List<CosmeticItem> result = new ArrayList<>();
        for (CosmeticItem item : raw) {
            switch (mode) {
                case UNLOCKED -> {
                    if (plugin.getCosmeticManager().hasAccess(player, item)) {
                        result.add(item);
                    }
                }
                case SHOP -> {
                    if (item.getObtainType() == ObtainType.SHOP) {
                        result.add(item);
                    }
                }
                case QUEST -> {
                    if (item.getObtainType() != ObtainType.SHOP) {
                        result.add(item);
                    }
                }
                default -> result.add(item);
            }
        }
        return result;
    }

    private void placePaginationButtons(Inventory inv, int page, int totalPages, int prevSlot, int nextSlot) {
        if (page > 0) {
            inv.setItem(prevSlot, new ItemBuilder(Material.SPECTRAL_ARROW)
                    .name("&e◀ Предыдущая страница")
                    .lore("&7Страница &f" + page + " &7из &f" + totalPages)
                    .build());
        }
        if (page + 1 < totalPages) {
            inv.setItem(nextSlot, new ItemBuilder(Material.SPECTRAL_ARROW)
                    .name("&eСледующая страница ▶")
                    .lore("&7Страница &f" + (page + 2) + " &7из &f" + totalPages)
                    .build());
        }
    }

    private int get28SlotIndex(int rawSlot) {
        for (int i = 0; i < SLOTS_28.length; i++) {
            if (SLOTS_28[i] == rawSlot) return i;
        }
        return -1;
    }

    private void fillFrame(Inventory inv) {
        ItemStack dark = new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(" ").build();
        ItemStack accent = new ItemBuilder(Material.PINK_STAINED_GLASS_PANE).name(" ").build();
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            if (i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8) {
                boolean isCorner = (i == 0 || i == 8 || i == size - 9 || i == size - 1
                        || i == 1 || i == 7 || i == 9 || i == 17
                        || i == size - 18 || i == size - 10 || i == size - 8 || i == size - 2);
                inv.setItem(i, isCorner ? accent : dark);
            }
        }
    }

    private void playClick(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }
}
