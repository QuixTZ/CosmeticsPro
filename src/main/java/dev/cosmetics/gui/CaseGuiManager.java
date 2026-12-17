package dev.cosmetics.gui;

import dev.cosmetics.CosmeticsPlugin;
import dev.cosmetics.manager.CaseManager;
import dev.cosmetics.model.CosmeticCase;
import dev.cosmetics.model.CosmeticCategory;
import dev.cosmetics.model.CosmeticItem;
import dev.cosmetics.model.CosmeticRarity;
import dev.cosmetics.model.PlayerCosmeticProfile;
import dev.cosmetics.util.ColorUtil;
import dev.cosmetics.util.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CaseGuiManager implements Listener {

    public enum CaseMenuType {
        CASE_OPEN_MENU,
        CASE_ADMIN_LIST,
        CASE_ADMIN_EDIT,
        CASE_ADMIN_REWARDS,
        CASE_ADMIN_ADD_ITEM,
        CASE_ADMIN_ADD_RARITY,
        CASE_ADMIN_ADD_FROM_RARITY,
        CASE_ADMIN_ADD_CATEGORY,
        CASE_ADMIN_ADD_FROM_CATEGORY
    }

    private enum ChatPromptMode {
        CREATE_CASE_ID,
        EDIT_CASE_NAME,
        EDIT_CASE_PRICE,
        EDIT_CASE_COLOR
    }

    private record PendingPrompt(ChatPromptMode mode, String caseId) {}

    public static class CaseMenuHolder implements InventoryHolder {
        private final CaseMenuType type;
        private String caseId;
        private Location chestLocation;
        private CosmeticRarity filterRarity;
        private CosmeticCategory filterCategory;
        private int page;
        private Inventory inventory;

        public CaseMenuHolder(CaseMenuType type) {
            this.type = type;
        }

        public CaseMenuType getType() {
            return type;
        }

        public String getCaseId() {
            return caseId;
        }

        public void setCaseId(String caseId) {
            this.caseId = caseId;
        }

        public Location getChestLocation() {
            return chestLocation;
        }

        public void setChestLocation(Location chestLocation) {
            this.chestLocation = chestLocation;
        }

        public CosmeticRarity getFilterRarity() {
            return filterRarity;
        }

        public void setFilterRarity(CosmeticRarity filterRarity) {
            this.filterRarity = filterRarity;
        }

        public CosmeticCategory getFilterCategory() {
            return filterCategory;
        }

        public void setFilterCategory(CosmeticCategory filterCategory) {
            this.filterCategory = filterCategory;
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

    private static final int[] RARITY_16_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            30, 32
    };

    private static final String[] COLOR_PRESETS = {
            "#FFD980", "#FB923C", "#F4A7B9", "#22D3EE", "#C4B5FD", "#7DD3FC", "#F43F5E", "#A8E6CF"
    };

    private static final Material[] ICON_PRESETS = {
            Material.CHEST, Material.ENDER_CHEST, Material.CARVED_PUMPKIN, Material.SHULKER_BOX,
            Material.NETHER_STAR, Material.AMETHYST_CLUSTER, Material.DRAGON_EGG, Material.BARREL
    };

    private final CosmeticsPlugin plugin;
    private final Map<UUID, PendingPrompt> pendingPrompts = new ConcurrentHashMap<>();
    private final NamespacedKey wandKey;
    private final NamespacedKey wandCaseKey;

    public CaseGuiManager(CosmeticsPlugin plugin) {
        this.plugin = plugin;
        this.wandKey = new NamespacedKey(plugin, "cosmetics_case_wand");
        this.wandCaseKey = new NamespacedKey(plugin, "cosmetics_case_wand_id");
    }

    public void giveAdminWand(Player player, String caseId) {
        CosmeticCase boundCase = caseId != null ? plugin.getCaseManager().getById(caseId) : null;
        List<String> lore = new ArrayList<>();
        lore.add("&7Инструмент быстрой настройки кейсов!");
        if (boundCase != null) {
            lore.add("&7Выбранный кейс: " + boundCase.getDisplayName() + " &8(" + boundCase.getId() + ")");
        } else {
            lore.add("&7Режим: &eУниверсальная палочка");
        }
        lore.add("");
        lore.add("&a▶ ПКМ по привязанному блоку &8— &7Редактор кейса");
        if (boundCase != null) {
            lore.add("&b▶ ПКМ по свободному блоку &8— &7Привязать «" + boundCase.getId() + "»");
        } else {
            lore.add("&b▶ ПКМ по свободному блоку &8— &7Открыть список кейсов");
        }
        lore.add("&c▶ Shift + ПКМ по блоку &8— &7Отвязать блок");
        lore.add("&e▶ ЛКМ &8— &7Открыть меню всех кейсов");

        ItemStack wand = new ItemBuilder(Material.BLAZE_ROD)
                .name(boundCase != null
                        ? "&#FFD980&l⚡ Админ-палочка &8(" + boundCase.getId() + ")"
                        : "&#FFD980&l⚡ Админ-палочка кейсов")
                .lore(lore)
                .glow(true)
                .hideFlags()
                .build();

        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(wandKey, PersistentDataType.BYTE, (byte) 1);
            if (boundCase != null) {
                pdc.set(wandCaseKey, PersistentDataType.STRING, boundCase.getId());
            }
            wand.setItemMeta(meta);
        }

        player.getInventory().addItem(wand);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f);
        ColorUtil.send(player, plugin.getPrefix(), "&aВам выдана &#FFD980Админ-палочка кейсов"
                + (boundCase != null ? " &8(" + boundCase.getDisplayName() + "&8)" : "") + "&a!");
    }

    private boolean isAdminWand(ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD) return false;
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    private String getWandCaseId(ItemStack item) {
        if (item == null) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return null;
        return meta.getPersistentDataContainer().get(wandCaseKey, PersistentDataType.STRING);
    }

    public void clearPending(UUID uuid) {
        pendingPrompts.remove(uuid);
    }

    private String title(String section) {
        return ColorUtil.color("&8✦ &#FFD980&lCases &8• &7" + section);
    }

    private String pagedTitle(String section, int page, int totalPages) {
        if (totalPages <= 1) {
            return title(section);
        }
        return ColorUtil.color("&8✦ &#FFD980&lCases &8• &7" + section + " &8(" + (page + 1) + "/" + totalPages + ")");
    }

    // ==========================================
    //   1. ИГРОВОЕ МЕНЮ ОТКРЫТИЯ КЕЙСА (ПКМ ПО СУНДУКУ)
    // ==========================================

    public void openCaseMenu(Player player, CosmeticCase cCase, Location chestLocation, int page) {
        PlayerCosmeticProfile profile = plugin.getProfileManager().getOrCreate(player);
        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        List<CosmeticItem> rewards = plugin.getCaseManager().getValidRewards(cCase);

        int totalPages = Math.max(1, (int) Math.ceil(rewards.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_OPEN_MENU);
        holder.setCaseId(cCase.getId());
        holder.setChestLocation(chestLocation);
        holder.setPage(safePage);

        Inventory inv = Bukkit.createInventory(holder, 54,
                pagedTitle(ChatColor.stripColor(ColorUtil.color(cCase.getDisplayName())), safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(cCase.getIcon())
                .name(cCase.getDisplayName())
                .lore(
                        "&7Цена открытия: &#FFD980&l" + ColorUtil.formatWithSpaces(cCase.getPrice()) + " " + currency,
                        "&7Ваш баланс: &#A8E6CF" + ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency,
                        "&7Анимация: " + cCase.getAnimationType().getDisplayName(),
                        "&7Возврат за дубликат: &e" + cCase.getDuplicateRefundPercent() + "%",
                        "",
                        "&7Наград в кейсе: &f" + rewards.size()
                )
                .glow(true)
                .hideFlags()
                .build());

        int start = safePage * SLOTS_28.length;
        int end = Math.min(rewards.size(), start + SLOTS_28.length);
        for (int i = start; i < end; i++) {
            CosmeticItem item = rewards.get(i);
            boolean owned = plugin.getCosmeticManager().hasAccess(player, item);
            String chanceStr = CaseManager.formatChance(cCase.getChancePercent(item.getId()));

            List<String> lore = new ArrayList<>();
            lore.add("&7Раздел: " + item.getCategory().getColoredTitle());
            lore.add("&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()));
            lore.add("&7Шанс выпадения: &#FFD980&l" + chanceStr + "%");
            lore.add("");
            if (owned) {
                lore.add("&a✔ Уже открыто у вас");
                lore.add("&8При выпадении вернётся " + cCase.getDuplicateRefundPercent() + "% монет");
            } else {
                lore.add("&7Статус: &eМожно выбить!");
            }
            if (item.getCategory() == CosmeticCategory.TITLES) {
                lore.add("&7В Tab: &f" + player.getName() + plugin.getTitleManager().formatTitleSuffix(item, 0.0));
                lore.add("");
                lore.add("&b▶ ПКМ — Предпросмотр в чате");
            } else if (item.getCategory() != CosmeticCategory.ARMOR) {
                lore.add("");
                lore.add("&b▶ ПКМ — Предпросмотр (6 сек.)");
            }

            inv.setItem(SLOTS_28[i - start], new ItemBuilder(item.getIcon())
                    .name((owned ? "&a✔ " : "&#FFD980✦ ") + item.getDisplayName())
                    .lore(lore)
                    .color(item.getPrimaryColor())
                    .glow(owned)
                    .hideFlags()
                    .build());
        }

        if (rewards.isEmpty()) {
            inv.setItem(22, new ItemBuilder(Material.STRUCTURE_VOID)
                    .name("&7В этом кейсе пока нет наград")
                    .lore("&8Администратор может добавить их через /coscases admin")
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        boolean canAfford = profile.getCoins() >= cCase.getPrice();
        inv.setItem(49, new ItemBuilder(canAfford ? Material.EMERALD : Material.RED_CONCRETE)
                .name(canAfford
                        ? "&a&l✦ Открыть за &#FFD980&l" + ColorUtil.formatWithSpaces(cCase.getPrice()) + " " + currency
                        : "&c&l✖ Недостаточно Coins (" + ColorUtil.formatWithSpaces(cCase.getPrice()) + " " + currency + ")")
                .lore(
                        "&7Ваш баланс: &#FFD980" + ColorUtil.formatWithSpaces(profile.getCoins()) + " " + currency,
                        "",
                        canAfford ? "&a▶ Нажмите, чтобы запустить анимацию!" : "&cПополните баланс Coins для открытия."
                )
                .glow(canAfford)
                .build());

        if (player.hasPermission("cosmetics.admin")) {
            inv.setItem(47, new ItemBuilder(Material.COMPARATOR)
                    .name("&#F4A7B9&l⚙ Настроить кейс (Админ)")
                    .lore("&7Открыть редактор кейса, шансов и анимации.")
                    .build());
        }

        player.openInventory(inv);
    }

    // ==========================================
    //   2. АДМИН-СПИСОК КЕЙСОВ (/coscases admin)
    // ==========================================

    public void openAdminListMenu(Player player, int page) {
        List<CosmeticCase> all = new ArrayList<>(plugin.getCaseManager().getAllCases());
        int totalPages = Math.max(1, (int) Math.ceil(all.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_LIST);
        holder.setPage(safePage);

        Inventory inv = Bukkit.createInventory(holder, 54, pagedTitle("Управление кейсами", safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(Material.ENDER_CHEST)
                .name("&#FFD980&lРедактор кейсов CosmeticsPro")
                .lore(
                        "&7Всего кейсов: &f" + all.size(),
                        "&7Создавайте кейсы, меняйте анимации,",
                        "&7настраивайте шансы и привязывайте сундуки!"
                )
                .glow(true)
                .build());

        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");
        int start = safePage * SLOTS_28.length;
        int end = Math.min(all.size(), start + SLOTS_28.length);
        for (int i = start; i < end; i++) {
            CosmeticCase cCase = all.get(i);
            inv.setItem(SLOTS_28[i - start], new ItemBuilder(cCase.getIcon())
                    .name(cCase.getDisplayName() + " &8(" + cCase.getId() + ")")
                    .lore(
                            "&7Цена: &#FFD980" + ColorUtil.formatWithSpaces(cCase.getPrice()) + " " + currency,
                            "&7Анимация: " + cCase.getAnimationType().getDisplayName(),
                            "&7Длительность: &f" + cCase.getAnimationSeconds() + " сек.",
                            "&7Наград: &f" + cCase.getRewardWeights().size(),
                            "&7Привязано сундуков: &#A8E6CF" + cCase.getBoundLocations().size(),
                            "",
                            "&a▶ ЛКМ — Редактировать кейс",
                            "&b▶ ПКМ — Открыть как игрок"
                    )
                    .glow(true)
                    .hideFlags()
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        inv.setItem(47, new ItemBuilder(Material.BLAZE_ROD)
                .name("&#FFD980&l⚡ Взять админ-палочку")
                .lore(
                        "&7Быстрая привязка, отвязка и",
                        "&7открытие редактора кликом по блоку!",
                        "",
                        "&#FFD980▶ ЛКМ — Выдать палочку"
                )
                .glow(true)
                .build());

        inv.setItem(49, new ItemBuilder(Material.EMERALD)
                .name("&a&l+ Создать новый кейс")
                .lore(
                        "&7Нажмите и введите ID нового кейса в чат",
                        "&7(например: &fsummer&7, &fwinter&7, &fhalloween&7)."
                )
                .glow(true)
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //   3. АДМИН-РЕДАКТОР КОНКРЕТНОГО КЕЙСА
    // ==========================================

    public void openAdminEditMenu(Player player, CosmeticCase cCase) {
        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_EDIT);
        holder.setCaseId(cCase.getId());

        Inventory inv = Bukkit.createInventory(holder, 54, title("Редактор: " + cCase.getId()));
        holder.setInventory(inv);

        fillFrame(inv);

        String currency = plugin.getConfig().getString("settings.currency-symbol", "⛃");

        inv.setItem(4, new ItemBuilder(cCase.getIcon())
                .name(cCase.getDisplayName())
                .lore("&7ID: &f" + cCase.getId(), "&7Все изменения сохраняются сразу!")
                .glow(true)
                .hideFlags()
                .build());

        // 11: Название
        inv.setItem(11, new ItemBuilder(Material.NAME_TAG)
                .name("&#F4A7B9&lНазвание кейса")
                .lore(
                        "&7Текущее: " + cCase.getDisplayName(),
                        "&7Поддерживаются &e& &7и &e&#RRGGBB &7цвета!",
                        "",
                        "&a▶ ЛКМ — Ввести новое название в чат"
                ).build());

        // 12: Цена
        inv.setItem(12, new ItemBuilder(Material.GOLD_INGOT)
                .name("&#FFD980&lЦена открытия")
                .lore(
                        "&7Текущая цена: &#FFD980&l" + ColorUtil.formatWithSpaces(cCase.getPrice()) + " " + currency,
                        "",
                        "&a▶ ЛКМ — Ввести точную цену в чат",
                        "&e▶ ПКМ — +500 " + currency,
                        "&c▶ Shift + ПКМ — -500 " + currency
                ).build());

        // 13: Тип анимации
        List<String> animLore = new ArrayList<>();
        animLore.add("&7Текущая: " + cCase.getAnimationType().getDisplayName());
        animLore.add("");
        for (String line : cCase.getAnimationType().getDescription()) {
            animLore.add(line);
        }
        animLore.add("");
        animLore.add("&a▶ ЛКМ — Сменить стиль анимации");
        inv.setItem(13, new ItemBuilder(cCase.getAnimationType().getIcon())
                .name("&#8EDCE8&lСтиль анимации")
                .lore(animLore)
                .glow(true)
                .hideFlags()
                .build());

        // 14: Длительность анимации
        inv.setItem(14, new ItemBuilder(Material.CLOCK)
                .name("&#A8E6CF&lДлительность прокрутки")
                .lore(
                        "&7Текущая: &f" + cCase.getAnimationSeconds() + " сек. &8(2.0 - 8.0)",
                        "",
                        "&a▶ ЛКМ — +0.5 сек.",
                        "&c▶ ПКМ — -0.5 сек."
                ).build());

        // 15: Цвет частиц
        inv.setItem(15, new ItemBuilder(Material.AMETHYST_SHARD)
                .name("&#C4B5FD&lЦвет частиц кейса")
                .lore(
                        "&7Текущий HEX: &f" + cCase.getParticleColorHex(),
                        "",
                        "&a▶ ЛКМ — Следующий готовый цвет",
                        "&b▶ ПКМ — Ввести свой #RRGGBB в чат"
                ).build());

        // 20: Иконка
        inv.setItem(20, new ItemBuilder(cCase.getIcon())
                .name("&#FFD980&lИконка кейса")
                .lore(
                        "&7Материал: &f" + cCase.getIcon().name(),
                        "",
                        "&a▶ ЛКМ — Сменить иконку из набора",
                        "&b▶ ПКМ — Взять предмет из вашей руки"
                )
                .hideFlags()
                .build());

        // 21: Компенсация за дубликат
        inv.setItem(21, new ItemBuilder(Material.EMERALD)
                .name("&a&lВозврат за дубликат")
                .lore(
                        "&7Если предмет уже есть у игрока:",
                        "&7Вернётся: &#FFD980" + cCase.getDuplicateRefundPercent() + "% &7от цены кейса",
                        "",
                        "&a▶ ЛКМ — +10%",
                        "&c▶ ПКМ — -10%"
                ).build());

        // 22: Награды и шансы
        inv.setItem(22, new ItemBuilder(Material.DIAMOND)
                .name("&#8EDCE8&lНаграды и шансы &8(&f" + cCase.getRewardWeights().size() + "&8)")
                .lore(
                        "&7Добавляйте косметику, настраивайте",
                        "&7веса и точные проценты выпадения!",
                        "",
                        "&#8EDCE8▶ ЛКМ — Открыть редактор наград"
                )
                .glow(true)
                .build());

        // 23: Выбрать предметы по редкости
        inv.setItem(23, new ItemBuilder(Material.NETHER_STAR)
                .name("&#FB923C&lВыбрать по редкости")
                .lore(
                        "&7Открыть любую редкость (Хэллоуин,",
                        "&7Зимняя, Сакура, Легендарная и т.д.)",
                        "&7и выбрать нужные предметы или всю сразу!",
                        "",
                        "&#FB923C▶ ЛКМ — Открыть редкости"
                )
                .glow(true)
                .build());

        // 24: Привязка сундука в мире
        inv.setItem(24, new ItemBuilder(Material.ENDER_CHEST)
                .name("&#A8E6CF&lПривязка сундука в мире")
                .lore(
                        "&7Привязано блоков: &f" + cCase.getBoundLocations().size(),
                        "&7Наведите прицел на сундук/бочку и нажмите:",
                        "",
                        "&a▶ ЛКМ — Привязать блок под прицелом",
                        "&c▶ ПКМ — Отвязать блок под прицелом"
                ).build());

        // 29: Декор кейса на месте (рога, лёд, корона, тыквы и т.д.)
        List<String> idleLore = new ArrayList<>();
        idleLore.add("&7Текущий декор: " + cCase.getIdleEffect().getDisplayName());
        idleLore.add("");
        for (String line : cCase.getIdleEffect().getDescription()) {
            idleLore.add(line);
        }
        idleLore.add("");
        idleLore.add("&a▶ ЛКМ — Сменить 3D-декор кейса");
        inv.setItem(29, new ItemBuilder(cCase.getIdleEffect().getIcon())
                .name("&#7DD3FC&lДекор кейса на месте")
                .lore(idleLore)
                .glow(cCase.getIdleEffect() != dev.cosmetics.model.CaseIdleEffect.NONE)
                .hideFlags()
                .build());

        // 30: Админ-палочка для этого кейса
        inv.setItem(30, new ItemBuilder(Material.BLAZE_ROD)
                .name("&#FFD980&l⚡ Палочка для этого кейса")
                .lore(
                        "&7Выдать админ-палочку с выбранным",
                        "&7кейсом &f" + cCase.getId() + "&7:",
                        "&7ПКМ по любому блоку — сразу привяжет!",
                        "",
                        "&#FFD980▶ ЛКМ — Взять палочку"
                )
                .glow(true)
                .build());

        // 31: Тест / просмотр как игрок
        inv.setItem(31, new ItemBuilder(Material.FIREWORK_ROCKET)
                .name("&#FFD980&lОткрыть меню кейса (Превью)")
                .lore("&7Посмотреть кейс глазами игрока и протестировать.")
                .hideFlags()
                .build());

        // 32: Выбрать по категориям (включая Питомцев!)
        inv.setItem(32, new ItemBuilder(Material.HONEYCOMB)
                .name("&#FDE047&lПо категориям / Питомцы")
                .lore(
                        "&7Выбрать конкретных &eМини-Питомцев&7,",
                        "&7Крылья, Плащи, Броню и другие разделы!",
                        "",
                        "&#FDE047▶ ЛКМ — Открыть категории"
                )
                .glow(true)
                .build());

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ К списку кейсов")
                .build());

        inv.setItem(53, new ItemBuilder(Material.BARRIER)
                .name("&c&l✖ Удалить кейс")
                .lore("&c▶ Shift + ЛКМ — Удалить кейс навсегда")
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //   4. РЕДАКТОР НАГРАД И ШАНСОВ КЕЙСА
    // ==========================================

    public void openAdminRewardsMenu(Player player, CosmeticCase cCase, int page) {
        List<CosmeticItem> rewards = plugin.getCaseManager().getValidRewards(cCase);
        int totalPages = Math.max(1, (int) Math.ceil(rewards.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_REWARDS);
        holder.setCaseId(cCase.getId());
        holder.setPage(safePage);

        Inventory inv = Bukkit.createInventory(holder, 54, pagedTitle("Награды: " + cCase.getId(), safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(Material.DIAMOND)
                .name("&#8EDCE8&lНаграды и шансы • " + cCase.getId())
                .lore(
                        "&7Всего наград: &f" + rewards.size(),
                        "&7Суммарный вес: &e" + String.format("%.1f", cCase.getTotalWeight()),
                        "&7Шанс (%) пересчитывается автоматически!"
                )
                .glow(true)
                .build());

        int start = safePage * SLOTS_28.length;
        int end = Math.min(rewards.size(), start + SLOTS_28.length);
        for (int i = start; i < end; i++) {
            CosmeticItem item = rewards.get(i);
            double weight = cCase.getRewardWeights().getOrDefault(item.getId(), 0.0);
            String chance = CaseManager.formatChance(cCase.getChancePercent(item.getId()));

            inv.setItem(SLOTS_28[i - start], new ItemBuilder(item.getIcon())
                    .name(item.getDisplayName())
                    .lore(
                            "&7Раздел: " + item.getCategory().getColoredTitle(),
                            "&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()),
                            "&7Вес: &f" + weight + " &8| &7Шанс: &#FFD980&l" + chance + "%",
                            "",
                            "&a▶ ЛКМ — +1 к весу &8(Shift: +10)",
                            "&e▶ ПКМ — -1 к весу &8(Shift: -10)",
                            "&c▶ Клавиша Q (Drop) — Удалить из кейса"
                    )
                    .color(item.getPrimaryColor())
                    .hideFlags()
                    .build());
        }

        if (rewards.isEmpty()) {
            inv.setItem(22, new ItemBuilder(Material.STRUCTURE_VOID)
                    .name("&7Наград пока нет")
                    .lore("&eДобавьте предметы кнопками ниже!")
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        inv.setItem(46, new ItemBuilder(Material.EMERALD)
                .name("&a&l+ Добавить предмет из каталога")
                .lore("&7Выбрать любую косметику вручную.")
                .glow(true)
                .build());

        inv.setItem(47, new ItemBuilder(Material.AMETHYST_SHARD)
                .name("&#FB923C&l+ Выбрать по редкости")
                .lore("&7Открыть редкость и выбрать нужные предметы.")
                .build());

        inv.setItem(48, new ItemBuilder(Material.HONEYCOMB)
                .name("&#FDE047&l+ По категориям / Питомцы")
                .lore("&7Добавить конкретных питомцев или другой раздел.")
                .build());

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ Назад к кейсу")
                .build());

        inv.setItem(51, new ItemBuilder(Material.COMPARATOR)
                .name("&#FFD980&lАвто-баланс шансов")
                .lore(
                        "&7Автоматически выставить веса всем",
                        "&7наградам в кейсе по их редкости."
                ).build());

        player.openInventory(inv);
    }

    // ==========================================
    //   5. ДОБАВЛЕНИЕ ПРЕДМЕТА ИЗ КАТАЛОГА В КЕЙС
    // ==========================================

    public void openAdminAddItemMenu(Player player, CosmeticCase cCase, int page) {
        List<CosmeticItem> available = new ArrayList<>();
        for (CosmeticItem item : plugin.getCosmeticManager().getAllCosmetics()) {
            if (!cCase.getRewardWeights().containsKey(item.getId())) {
                available.add(item);
            }
        }

        int totalPages = Math.max(1, (int) Math.ceil(available.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_ADD_ITEM);
        holder.setCaseId(cCase.getId());
        holder.setPage(safePage);

        Inventory inv = Bukkit.createInventory(holder, 54, pagedTitle("Добавить в " + cCase.getId(), safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        int start = safePage * SLOTS_28.length;
        int end = Math.min(available.size(), start + SLOTS_28.length);
        for (int i = start; i < end; i++) {
            CosmeticItem item = available.get(i);
            double defWeight = CosmeticCase.defaultWeightForRarity(item.getRarity());
            inv.setItem(SLOTS_28[i - start], new ItemBuilder(item.getIcon())
                    .name(item.getDisplayName())
                    .lore(
                            "&7Раздел: " + item.getCategory().getColoredTitle(),
                            "&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()),
                            "&7Начальный вес: &e" + defWeight,
                            "",
                            "&a▶ ЛКМ — Добавить в кейс"
                    )
                    .color(item.getPrimaryColor())
                    .hideFlags()
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ Назад к наградам")
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //   6. ВЫБОР ПРЕДМЕТОВ ПО РЕДКОСТИ (ИЛИ ВСЮ РЕДКОСТЬ)
    // ==========================================

    public void openAdminAddRarityMenu(Player player, CosmeticCase cCase) {
        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_ADD_RARITY);
        holder.setCaseId(cCase.getId());

        Inventory inv = Bukkit.createInventory(holder, 54, title("Редкости: " + cCase.getId()));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(Material.NETHER_STAR)
                .name("&#FB923C&lВыбор предметов по редкости")
                .lore(
                        "&7ЛКМ — Открыть список предметов редкости",
                        "&7и выбрать нужные по одному.",
                        "&7Shift + ЛКМ — Добавить всю редкость целиком!"
                )
                .glow(true)
                .build());

        CosmeticRarity[] rarities = CosmeticRarity.values();
        for (int i = 0; i < rarities.length && i < RARITY_16_SLOTS.length; i++) {
            CosmeticRarity rarity = rarities[i];
            List<CosmeticItem> rarItems = plugin.getCosmeticManager().getByRarity(rarity);
            int inCase = 0;
            for (CosmeticItem item : rarItems) {
                if (cCase.getRewardWeights().containsKey(item.getId())) {
                    inCase++;
                }
            }
            int notInCase = rarItems.size() - inCase;
            inv.setItem(RARITY_16_SLOTS[i], new ItemBuilder(rarity.getIcon())
                    .name(plugin.getCosmeticManager().getRarityDisplay(rarity) + " &8(&f" + inCase + "/" + rarItems.size() + "&8)")
                    .lore(
                            "&7Всего предметов: &f" + rarItems.size(),
                            "&7Уже в кейсе: &#A8E6CF" + inCase,
                            "",
                            rarItems.isEmpty() ? "&8Пока нет предметов" : "&a▶ ЛКМ — Выбрать предметы по одному",
                            notInCase > 0 ? "&#FFD980▶ Shift + ЛКМ — Добавить все (" + notInCase + " шт.)" : "&8Все уже добавлены"
                    )
                    .glow(notInCase > 0)
                    .hideFlags()
                    .build());
        }

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ Назад к кейсу")
                .build());

        player.openInventory(inv);
    }

    public void openAdminAddFromRarityMenu(Player player, CosmeticCase cCase, CosmeticRarity rarity, int page) {
        List<CosmeticItem> items = plugin.getCosmeticManager().getByRarity(rarity);
        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_ADD_FROM_RARITY);
        holder.setCaseId(cCase.getId());
        holder.setFilterRarity(rarity);
        holder.setPage(safePage);

        Inventory inv = Bukkit.createInventory(holder, 54,
                pagedTitle(rarity.getPlainName() + " → " + cCase.getId(), safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(rarity.getIcon())
                .name(plugin.getCosmeticManager().getRarityDisplay(rarity))
                .lore(
                        "&7Нажимайте на предметы, чтобы",
                        "&aдобавлять &7или &cубирать &7их из кейса!"
                )
                .glow(true)
                .hideFlags()
                .build());

        int start = safePage * SLOTS_28.length;
        int end = Math.min(items.size(), start + SLOTS_28.length);
        for (int i = start; i < end; i++) {
            CosmeticItem item = items.get(i);
            boolean inCase = cCase.getRewardWeights().containsKey(item.getId());
            String chanceStr = inCase ? CaseManager.formatChance(cCase.getChancePercent(item.getId())) : "-";

            inv.setItem(SLOTS_28[i - start], new ItemBuilder(item.getIcon())
                    .name((inCase ? "&a✔ " : "&7+ ") + item.getDisplayName())
                    .lore(
                            "&7Раздел: " + item.getCategory().getColoredTitle(),
                            inCase ? "&7Статус: &aВ кейсе &8(&e" + chanceStr + "%&8)" : "&7Статус: &8Не в кейсе",
                            "",
                            inCase ? "&c▶ ЛКМ — Убрать из кейса" : "&a▶ ЛКМ — Добавить в кейс"
                    )
                    .color(item.getPrimaryColor())
                    .glow(inCase)
                    .hideFlags()
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ К редкостям")
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //   7. ВЫБОР ПО КАТЕГОРИЯМ (ВКЛЮЧАЯ ПИТОМЦЕВ!)
    // ==========================================

    public void openAdminAddCategoryMenu(Player player, CosmeticCase cCase) {
        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_ADD_CATEGORY);
        holder.setCaseId(cCase.getId());

        Inventory inv = Bukkit.createInventory(holder, 54, title("Категории: " + cCase.getId()));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(Material.HONEYCOMB)
                .name("&#FDE047&lВыбор по категориям и Питомцам")
                .lore(
                        "&7ЛКМ — Открыть предметы раздела (вкл. Питомцев)",
                        "&7и выбрать нужные по одному.",
                        "&7Shift + ЛКМ — Добавить весь раздел целиком!"
                )
                .glow(true)
                .build());

        for (CosmeticCategory cat : CosmeticCategory.values()) {
            List<CosmeticItem> catItems = plugin.getCosmeticManager().getByCategory(cat);
            int inCase = 0;
            for (CosmeticItem item : catItems) {
                if (cCase.getRewardWeights().containsKey(item.getId())) {
                    inCase++;
                }
            }
            int notInCase = catItems.size() - inCase;
            inv.setItem(cat.getMainMenuSlot(), new ItemBuilder(cat.getIcon())
                    .name(cat.getColoredTitle() + " &8(&f" + inCase + "/" + catItems.size() + "&8)")
                    .lore(
                            cat.getDescription(),
                            "",
                            "&7Уже в кейсе: &#A8E6CF" + inCase + "&8/&f" + catItems.size(),
                            "",
                            "&a▶ ЛКМ — Выбрать предметы по одному",
                            notInCase > 0 ? "&#FFD980▶ Shift + ЛКМ — Добавить все (" + notInCase + " шт.)" : "&8Все уже добавлены"
                    )
                    .glow(cat == CosmeticCategory.PETS || notInCase > 0)
                    .hideFlags()
                    .build());
        }

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ Назад к кейсу")
                .build());

        player.openInventory(inv);
    }

    public void openAdminAddFromCategoryMenu(Player player, CosmeticCase cCase, CosmeticCategory category, int page) {
        List<CosmeticItem> items = plugin.getCosmeticManager().getByCategory(category);
        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) SLOTS_28.length));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        CaseMenuHolder holder = new CaseMenuHolder(CaseMenuType.CASE_ADMIN_ADD_FROM_CATEGORY);
        holder.setCaseId(cCase.getId());
        holder.setFilterCategory(category);
        holder.setPage(safePage);

        Inventory inv = Bukkit.createInventory(holder, 54,
                pagedTitle(category.getPlainTitle() + " → " + cCase.getId(), safePage, totalPages));
        holder.setInventory(inv);

        fillFrame(inv);

        inv.setItem(4, new ItemBuilder(category.getIcon())
                .name(category.getColoredTitle())
                .lore(
                        "&7Нажимайте на предметы, чтобы",
                        "&aдобавлять &7или &cубирать &7их из кейса!"
                )
                .glow(true)
                .hideFlags()
                .build());

        int start = safePage * SLOTS_28.length;
        int end = Math.min(items.size(), start + SLOTS_28.length);
        for (int i = start; i < end; i++) {
            CosmeticItem item = items.get(i);
            boolean inCase = cCase.getRewardWeights().containsKey(item.getId());
            String chanceStr = inCase ? CaseManager.formatChance(cCase.getChancePercent(item.getId())) : "-";

            inv.setItem(SLOTS_28[i - start], new ItemBuilder(item.getIcon())
                    .name((inCase ? "&a✔ " : "&7+ ") + item.getDisplayName())
                    .lore(
                            "&7Редкость: " + plugin.getCosmeticManager().getRarityDisplay(item.getRarity()),
                            inCase ? "&7Статус: &aВ кейсе &8(&e" + chanceStr + "%&8)" : "&7Статус: &8Не в кейсе",
                            "",
                            inCase ? "&c▶ ЛКМ — Убрать из кейса" : "&a▶ ЛКМ — Добавить в кейс"
                    )
                    .color(item.getPrimaryColor())
                    .glow(inCase)
                    .hideFlags()
                    .build());
        }

        placePaginationButtons(inv, safePage, totalPages, 45, 53);

        inv.setItem(49, new ItemBuilder(Material.ARROW)
                .name("&c◀ К категориям")
                .build());

        player.openInventory(inv);
    }

    // ==========================================
    //         СОБЫТИЯ: МИР, GUI И ЧАТ
    // ==========================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onChestInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();

        // Админ-палочка быстрой настройки кейсов
        if (isAdminWand(hand)) {
            if (!player.hasPermission("cosmetics.admin")) {
                return;
            }
            event.setCancelled(true);
            Action action = event.getAction();
            if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
                playClick(player);
                openAdminListMenu(player, 0);
                return;
            }
            if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
                Block block = event.getClickedBlock();
                if (player.isSneaking()) {
                    if (plugin.getCaseManager().unbindBlock(block)) {
                        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.1f);
                        ColorUtil.send(player, plugin.getPrefix(), "&eБлок &f" + block.getType().name() + " &eотвязан от кейса!");
                    } else {
                        ColorUtil.send(player, plugin.getPrefix(), "&cЭтот блок не привязан ни к одному кейсу.");
                    }
                    return;
                }
                CosmeticCase existing = plugin.getCaseManager().getByBlock(block);
                if (existing != null) {
                    playClick(player);
                    openAdminEditMenu(player, existing);
                    return;
                }
                String wandCaseId = getWandCaseId(hand);
                CosmeticCase targetCase = wandCaseId != null ? plugin.getCaseManager().getById(wandCaseId) : null;
                if (targetCase != null) {
                    plugin.getCaseManager().bindBlock(targetCase, block);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f);
                    ColorUtil.send(player, plugin.getPrefix(), "&aБлок &f" + block.getType().name()
                            + " &aпривязан к кейсу " + targetCase.getDisplayName() + "&a!");
                } else {
                    playClick(player);
                    openAdminListMenu(player, 0);
                }
                return;
            }
            if (action == Action.RIGHT_CLICK_AIR) {
                playClick(player);
                openAdminListMenu(player, 0);
            }
            return;
        }

        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null) return;

        CosmeticCase cCase = plugin.getCaseManager().getByBlock(block);
        if (cCase == null) return;

        event.setCancelled(true);
        if (player.isSneaking() && player.hasPermission("cosmetics.admin")) {
            playClick(player);
            openAdminEditMenu(player, cCase);
            return;
        }
        playClick(player);
        openCaseMenu(player, cCase, block.getLocation(), 0);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMysteryBoxInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (plugin.getCaseManager().handleMysteryBoxClick(event.getPlayer(), event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMysteryBoxPunch(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player) {
            if (plugin.getCaseManager().handleMysteryBoxClick(player, event.getEntity())) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onLockedPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        Location anchor = plugin.getCaseManager().getLockedAnchor(player.getUniqueId());
        if (anchor == null) return;
        Location to = event.getTo();
        if (to == null) return;
        if (!to.getWorld().equals(anchor.getWorld())) return;

        double dx = to.getX() - anchor.getX();
        double dz = to.getZ() - anchor.getZ();
        if (dx * dx + dz * dz > 0.12) {
            Location clamped = anchor.clone();
            clamped.setYaw(to.getYaw());
            clamped.setPitch(to.getPitch());
            event.setTo(clamped);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof CaseMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof CaseMenuHolder holder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR
                || clicked.getType() == Material.GRAY_STAINED_GLASS_PANE
                || clicked.getType() == Material.PINK_STAINED_GLASS_PANE) {
            return;
        }

        switch (holder.getType()) {
            case CASE_OPEN_MENU -> handleOpenMenuClick(player, holder, slot, event.isRightClick());
            case CASE_ADMIN_LIST -> handleAdminListClick(player, holder, slot, event.isRightClick());
            case CASE_ADMIN_EDIT -> handleAdminEditClick(player, holder, slot, event);
            case CASE_ADMIN_REWARDS -> handleAdminRewardsClick(player, holder, slot, event);
            case CASE_ADMIN_ADD_ITEM -> handleAdminAddItemClick(player, holder, slot);
            case CASE_ADMIN_ADD_RARITY -> handleAdminAddRarityClick(player, holder, slot, event.isShiftClick());
            case CASE_ADMIN_ADD_FROM_RARITY -> handleAdminAddFromRarityClick(player, holder, slot);
            case CASE_ADMIN_ADD_CATEGORY -> handleAdminAddCategoryClick(player, holder, slot, event.isShiftClick());
            case CASE_ADMIN_ADD_FROM_CATEGORY -> handleAdminAddFromCategoryClick(player, holder, slot);
        }
    }

    private void handleOpenMenuClick(Player player, CaseMenuHolder holder, int slot, boolean rightClick) {
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        if (cCase == null) {
            player.closeInventory();
            return;
        }
        int page = holder.getPage();
        if (slot == 45 && page > 0) {
            playClick(player);
            openCaseMenu(player, cCase, holder.getChestLocation(), page - 1);
            return;
        }
        if (slot == 53) {
            playClick(player);
            openCaseMenu(player, cCase, holder.getChestLocation(), page + 1);
            return;
        }
        if (slot == 47 && player.hasPermission("cosmetics.admin")) {
            playClick(player);
            openAdminEditMenu(player, cCase);
            return;
        }
        if (slot == 49) {
            plugin.getCaseManager().startCaseOpening(player, cCase, holder.getChestLocation());
            return;
        }

        int localIdx = get28SlotIndex(slot);
        if (localIdx < 0 || !rightClick) return;

        List<CosmeticItem> rewards = plugin.getCaseManager().getValidRewards(cCase);
        int globalIdx = page * SLOTS_28.length + localIdx;
        if (globalIdx >= rewards.size()) return;

        CosmeticItem chosen = rewards.get(globalIdx);
        if (chosen.getCategory() != CosmeticCategory.ARMOR) {
            player.closeInventory();
            plugin.getParticleRenderer().startPreview(player, chosen);
            if (chosen.getCategory() != CosmeticCategory.TITLES) {
                player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.25f);
                ColorUtil.send(player, plugin.getPrefix(),
                        "&#A8E6CF👁 Предпросмотр " + chosen.getDisplayName() + " &#A8E6CFзапущен на 6 сек.!");
            } else {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
            }
        }
    }

    private void handleAdminListClick(Player player, CaseMenuHolder holder, int slot, boolean rightClick) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        int page = holder.getPage();
        if (slot == 45 && page > 0) {
            playClick(player);
            openAdminListMenu(player, page - 1);
            return;
        }
        if (slot == 53) {
            playClick(player);
            openAdminListMenu(player, page + 1);
            return;
        }
        if (slot == 47) {
            giveAdminWand(player, null);
            return;
        }
        if (slot == 49) {
            player.closeInventory();
            pendingPrompts.put(player.getUniqueId(), new PendingPrompt(ChatPromptMode.CREATE_CASE_ID, null));
            ColorUtil.send(player, plugin.getPrefix(),
                    "&#FFD980✍ Введите ID нового кейса в чат &7(латиницей, напр. &fhalloween2&7, или &cотмена&7):");
            return;
        }

        int localIdx = get28SlotIndex(slot);
        if (localIdx < 0) return;

        List<CosmeticCase> all = new ArrayList<>(plugin.getCaseManager().getAllCases());
        int globalIdx = page * SLOTS_28.length + localIdx;
        if (globalIdx >= all.size()) return;

        CosmeticCase chosen = all.get(globalIdx);
        playClick(player);
        if (rightClick) {
            openCaseMenu(player, chosen, null, 0);
        } else {
            openAdminEditMenu(player, chosen);
        }
    }

    private void handleAdminEditClick(Player player, CaseMenuHolder holder, int slot, InventoryClickEvent event) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        if (cCase == null) {
            openAdminListMenu(player, 0);
            return;
        }

        switch (slot) {
            case 11 -> {
                player.closeInventory();
                pendingPrompts.put(player.getUniqueId(), new PendingPrompt(ChatPromptMode.EDIT_CASE_NAME, cCase.getId()));
                ColorUtil.send(player, plugin.getPrefix(),
                        "&#F4A7B9✍ Введите новое название кейса в чат &7(поддерживаются &e& &7и &e&#RRGGBB&7, или &cотмена&7):");
            }
            case 12 -> {
                if (event.isRightClick()) {
                    long delta = event.isShiftClick() ? -500L : 500L;
                    cCase.setPrice(Math.max(0L, cCase.getPrice() + delta));
                    plugin.getCaseManager().saveCases();
                    plugin.getCaseManager().refreshHolograms(cCase);
                    playClick(player);
                    openAdminEditMenu(player, cCase);
                } else {
                    player.closeInventory();
                    pendingPrompts.put(player.getUniqueId(), new PendingPrompt(ChatPromptMode.EDIT_CASE_PRICE, cCase.getId()));
                    ColorUtil.send(player, plugin.getPrefix(),
                            "&#FFD980✍ Введите точную цену кейса в Coins &7(число >= 0, или &cотмена&7):");
                }
            }
            case 13 -> {
                cCase.setAnimationType(cCase.getAnimationType().next());
                plugin.getCaseManager().saveCases();
                playClick(player);
                openAdminEditMenu(player, cCase);
            }
            case 14 -> {
                double delta = event.isRightClick() ? -0.5 : 0.5;
                cCase.setAnimationSeconds(cCase.getAnimationSeconds() + delta);
                plugin.getCaseManager().saveCases();
                playClick(player);
                openAdminEditMenu(player, cCase);
            }
            case 15 -> {
                if (event.isRightClick()) {
                    player.closeInventory();
                    pendingPrompts.put(player.getUniqueId(), new PendingPrompt(ChatPromptMode.EDIT_CASE_COLOR, cCase.getId()));
                    ColorUtil.send(player, plugin.getPrefix(),
                            "&#C4B5FD✍ Введите цвет частиц в формате HEX &7(например &f#FB923C&7, или &cотмена&7):");
                } else {
                    int idx = 0;
                    for (int i = 0; i < COLOR_PRESETS.length; i++) {
                        if (COLOR_PRESETS[i].equalsIgnoreCase(cCase.getParticleColorHex())) {
                            idx = (i + 1) % COLOR_PRESETS.length;
                            break;
                        }
                    }
                    cCase.setParticleColorHex(COLOR_PRESETS[idx]);
                    plugin.getCaseManager().saveCases();
                    playClick(player);
                    openAdminEditMenu(player, cCase);
                }
            }
            case 20 -> {
                if (event.isRightClick()) {
                    ItemStack hand = player.getInventory().getItemInMainHand();
                    if (hand != null && hand.getType() != Material.AIR && hand.getType().isItem()) {
                        cCase.setIcon(hand.getType());
                        plugin.getCaseManager().saveCases();
                        playClick(player);
                        ColorUtil.send(player, plugin.getPrefix(), "&aИконка кейса изменена на &f" + hand.getType().name() + "&a!");
                    } else {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        ColorUtil.send(player, plugin.getPrefix(), "&cВозьмите предмет в правую руку, чтобы установить его как иконку!");
                    }
                } else {
                    int idx = 0;
                    for (int i = 0; i < ICON_PRESETS.length; i++) {
                        if (ICON_PRESETS[i] == cCase.getIcon()) {
                            idx = (i + 1) % ICON_PRESETS.length;
                            break;
                        }
                    }
                    cCase.setIcon(ICON_PRESETS[idx]);
                    plugin.getCaseManager().saveCases();
                    playClick(player);
                }
                openAdminEditMenu(player, cCase);
            }
            case 21 -> {
                int delta = event.isRightClick() ? -10 : 10;
                cCase.setDuplicateRefundPercent(cCase.getDuplicateRefundPercent() + delta);
                plugin.getCaseManager().saveCases();
                playClick(player);
                openAdminEditMenu(player, cCase);
            }
            case 22 -> {
                playClick(player);
                openAdminRewardsMenu(player, cCase, 0);
            }
            case 23 -> {
                playClick(player);
                openAdminAddRarityMenu(player, cCase);
            }
            case 24 -> {
                Block target = player.getTargetBlockExact(6);
                if (target == null || target.getType().isAir()) {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    ColorUtil.send(player, plugin.getPrefix(), "&cПосмотрите на сундук (или любой блок) в радиусе 6 блоков!");
                    return;
                }
                if (event.isRightClick()) {
                    if (plugin.getCaseManager().unbindBlock(target)) {
                        playClick(player);
                        ColorUtil.send(player, plugin.getPrefix(), "&eБлок успешно отвязан от кейса!");
                    } else {
                        ColorUtil.send(player, plugin.getPrefix(), "&cЭтот блок не был привязан ни к одному кейсу.");
                    }
                } else {
                    plugin.getCaseManager().bindBlock(cCase, target);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                    ColorUtil.send(player, plugin.getPrefix(), "&aБлок &f" + target.getType().name()
                            + " &aпривязан к кейсу " + cCase.getDisplayName() + "&a!");
                }
                openAdminEditMenu(player, cCase);
            }
            case 29 -> {
                cCase.setIdleEffect(cCase.getIdleEffect().next());
                plugin.getCaseManager().saveCases();
                plugin.getCaseManager().refreshHolograms(cCase);
                playClick(player);
                openAdminEditMenu(player, cCase);
            }
            case 30 -> giveAdminWand(player, cCase.getId());
            case 31 -> {
                playClick(player);
                openCaseMenu(player, cCase, null, 0);
            }
            case 32 -> {
                playClick(player);
                openAdminAddCategoryMenu(player, cCase);
            }
            case 49 -> {
                playClick(player);
                openAdminListMenu(player, 0);
            }
            case 53 -> {
                if (event.isShiftClick()) {
                    plugin.getCaseManager().deleteCase(cCase.getId());
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.9f, 1.0f);
                    ColorUtil.send(player, plugin.getPrefix(), "&eКейс &f" + cCase.getId() + " &eудалён.");
                    openAdminListMenu(player, 0);
                } else {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    ColorUtil.send(player, plugin.getPrefix(), "&cДля удаления нажмите &eShift + ЛКМ&c!");
                }
            }
        }
    }

    private void handleAdminRewardsClick(Player player, CaseMenuHolder holder, int slot, InventoryClickEvent event) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        if (cCase == null) {
            openAdminListMenu(player, 0);
            return;
        }
        int page = holder.getPage();
        if (slot == 45 && page > 0) {
            playClick(player);
            openAdminRewardsMenu(player, cCase, page - 1);
            return;
        }
        if (slot == 53) {
            playClick(player);
            openAdminRewardsMenu(player, cCase, page + 1);
            return;
        }
        if (slot == 46) {
            playClick(player);
            openAdminAddItemMenu(player, cCase, 0);
            return;
        }
        if (slot == 47) {
            playClick(player);
            openAdminAddRarityMenu(player, cCase);
            return;
        }
        if (slot == 48) {
            playClick(player);
            openAdminAddCategoryMenu(player, cCase);
            return;
        }
        if (slot == 49) {
            playClick(player);
            openAdminEditMenu(player, cCase);
            return;
        }
        if (slot == 51) {
            for (CosmeticItem item : plugin.getCaseManager().getValidRewards(cCase)) {
                cCase.setRewardWeight(item.getId(), CosmeticCase.defaultWeightForRarity(item.getRarity()));
            }
            plugin.getCaseManager().saveCases();
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            ColorUtil.send(player, plugin.getPrefix(), "&aШансы всех наград автоматически сбалансированы по редкости!");
            openAdminRewardsMenu(player, cCase, page);
            return;
        }

        int localIdx = get28SlotIndex(slot);
        if (localIdx < 0) return;

        List<CosmeticItem> rewards = plugin.getCaseManager().getValidRewards(cCase);
        int globalIdx = page * SLOTS_28.length + localIdx;
        if (globalIdx >= rewards.size()) return;

        CosmeticItem item = rewards.get(globalIdx);
        if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
            cCase.removeReward(item.getId());
            plugin.getCaseManager().saveCases();
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.1f);
            openAdminRewardsMenu(player, cCase, page);
            return;
        }

        double current = cCase.getRewardWeights().getOrDefault(item.getId(), 1.0);
        double step = event.isShiftClick() ? 10.0 : 1.0;
        double updated = event.isRightClick() ? Math.max(0.5, current - step) : (current + step);
        cCase.setRewardWeight(item.getId(), updated);
        plugin.getCaseManager().saveCases();
        playClick(player);
        openAdminRewardsMenu(player, cCase, page);
    }

    private void handleAdminAddItemClick(Player player, CaseMenuHolder holder, int slot) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        if (cCase == null) {
            openAdminListMenu(player, 0);
            return;
        }
        int page = holder.getPage();
        if (slot == 49) {
            playClick(player);
            openAdminRewardsMenu(player, cCase, 0);
            return;
        }
        if (slot == 45 && page > 0) {
            playClick(player);
            openAdminAddItemMenu(player, cCase, page - 1);
            return;
        }
        if (slot == 53) {
            playClick(player);
            openAdminAddItemMenu(player, cCase, page + 1);
            return;
        }

        int localIdx = get28SlotIndex(slot);
        if (localIdx < 0) return;

        List<CosmeticItem> available = new ArrayList<>();
        for (CosmeticItem item : plugin.getCosmeticManager().getAllCosmetics()) {
            if (!cCase.getRewardWeights().containsKey(item.getId())) {
                available.add(item);
            }
        }
        int globalIdx = page * SLOTS_28.length + localIdx;
        if (globalIdx >= available.size()) return;

        CosmeticItem chosen = available.get(globalIdx);
        cCase.setRewardWeight(chosen.getId(), CosmeticCase.defaultWeightForRarity(chosen.getRarity()));
        plugin.getCaseManager().saveCases();
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f);
        openAdminAddItemMenu(player, cCase, page);
    }

    private void handleAdminAddRarityClick(Player player, CaseMenuHolder holder, int slot, boolean shiftClick) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        if (cCase == null) {
            openAdminListMenu(player, 0);
            return;
        }
        if (slot == 49) {
            playClick(player);
            openAdminEditMenu(player, cCase);
            return;
        }

        CosmeticRarity[] rarities = CosmeticRarity.values();
        for (int i = 0; i < RARITY_16_SLOTS.length && i < rarities.length; i++) {
            if (RARITY_16_SLOTS[i] == slot) {
                CosmeticRarity rarity = rarities[i];
                if (shiftClick) {
                    int added = 0;
                    for (CosmeticItem item : plugin.getCosmeticManager().getByRarity(rarity)) {
                        if (!cCase.getRewardWeights().containsKey(item.getId())) {
                            cCase.setRewardWeight(item.getId(), CosmeticCase.defaultWeightForRarity(rarity));
                            added++;
                        }
                    }
                    if (added > 0) {
                        plugin.getCaseManager().saveCases();
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.35f);
                        ColorUtil.send(player, plugin.getPrefix(), "&aДобавлено &f" + added
                                + " &aпредметов редкости " + plugin.getCosmeticManager().getRarityDisplay(rarity)
                                + " &aв кейс " + cCase.getDisplayName() + "&a!");
                    } else {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    }
                    openAdminAddRarityMenu(player, cCase);
                } else {
                    playClick(player);
                    openAdminAddFromRarityMenu(player, cCase, rarity, 0);
                }
                return;
            }
        }
    }

    private void handleAdminAddFromRarityClick(Player player, CaseMenuHolder holder, int slot) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        CosmeticRarity rarity = holder.getFilterRarity();
        if (cCase == null || rarity == null) {
            openAdminListMenu(player, 0);
            return;
        }
        int page = holder.getPage();
        if (slot == 49) {
            playClick(player);
            openAdminAddRarityMenu(player, cCase);
            return;
        }
        if (slot == 45 && page > 0) {
            playClick(player);
            openAdminAddFromRarityMenu(player, cCase, rarity, page - 1);
            return;
        }
        if (slot == 53) {
            playClick(player);
            openAdminAddFromRarityMenu(player, cCase, rarity, page + 1);
            return;
        }

        int localIdx = get28SlotIndex(slot);
        if (localIdx < 0) return;

        List<CosmeticItem> items = plugin.getCosmeticManager().getByRarity(rarity);
        int globalIdx = page * SLOTS_28.length + localIdx;
        if (globalIdx >= items.size()) return;

        CosmeticItem chosen = items.get(globalIdx);
        if (cCase.getRewardWeights().containsKey(chosen.getId())) {
            cCase.removeReward(chosen.getId());
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.1f);
        } else {
            cCase.setRewardWeight(chosen.getId(), CosmeticCase.defaultWeightForRarity(chosen.getRarity()));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f);
        }
        plugin.getCaseManager().saveCases();
        openAdminAddFromRarityMenu(player, cCase, rarity, page);
    }

    private void handleAdminAddCategoryClick(Player player, CaseMenuHolder holder, int slot, boolean shiftClick) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        if (cCase == null) {
            openAdminListMenu(player, 0);
            return;
        }
        if (slot == 49) {
            playClick(player);
            openAdminEditMenu(player, cCase);
            return;
        }

        for (CosmeticCategory cat : CosmeticCategory.values()) {
            if (cat.getMainMenuSlot() == slot) {
                if (shiftClick) {
                    int added = 0;
                    for (CosmeticItem item : plugin.getCosmeticManager().getByCategory(cat)) {
                        if (!cCase.getRewardWeights().containsKey(item.getId())) {
                            cCase.setRewardWeight(item.getId(), CosmeticCase.defaultWeightForRarity(item.getRarity()));
                            added++;
                        }
                    }
                    if (added > 0) {
                        plugin.getCaseManager().saveCases();
                        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.35f);
                        ColorUtil.send(player, plugin.getPrefix(), "&aДобавлено &f" + added
                                + " &aпредметов раздела " + cat.getColoredTitle()
                                + " &aв кейс " + cCase.getDisplayName() + "&a!");
                    } else {
                        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    }
                    openAdminAddCategoryMenu(player, cCase);
                } else {
                    playClick(player);
                    openAdminAddFromCategoryMenu(player, cCase, cat, 0);
                }
                return;
            }
        }
    }

    private void handleAdminAddFromCategoryClick(Player player, CaseMenuHolder holder, int slot) {
        if (!player.hasPermission("cosmetics.admin")) {
            player.closeInventory();
            return;
        }
        CosmeticCase cCase = plugin.getCaseManager().getById(holder.getCaseId());
        CosmeticCategory category = holder.getFilterCategory();
        if (cCase == null || category == null) {
            openAdminListMenu(player, 0);
            return;
        }
        int page = holder.getPage();
        if (slot == 49) {
            playClick(player);
            openAdminAddCategoryMenu(player, cCase);
            return;
        }
        if (slot == 45 && page > 0) {
            playClick(player);
            openAdminAddFromCategoryMenu(player, cCase, category, page - 1);
            return;
        }
        if (slot == 53) {
            playClick(player);
            openAdminAddFromCategoryMenu(player, cCase, category, page + 1);
            return;
        }

        int localIdx = get28SlotIndex(slot);
        if (localIdx < 0) return;

        List<CosmeticItem> items = plugin.getCosmeticManager().getByCategory(category);
        int globalIdx = page * SLOTS_28.length + localIdx;
        if (globalIdx >= items.size()) return;

        CosmeticItem chosen = items.get(globalIdx);
        if (cCase.getRewardWeights().containsKey(chosen.getId())) {
            cCase.removeReward(chosen.getId());
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.1f);
        } else {
            cCase.setRewardWeight(chosen.getId(), CosmeticCase.defaultWeightForRarity(chosen.getRarity()));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f);
        }
        plugin.getCaseManager().saveCases();
        openAdminAddFromCategoryMenu(player, cCase, category, page);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatPrompt(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        PendingPrompt prompt = pendingPrompts.remove(player.getUniqueId());
        if (prompt == null) return;

        event.setCancelled(true);
        String raw = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;

            if (raw.equalsIgnoreCase("отмена") || raw.equalsIgnoreCase("cancel")) {
                ColorUtil.send(player, plugin.getPrefix(), "&eДействие отменено.");
                if (prompt.caseId() != null) {
                    CosmeticCase cCase = plugin.getCaseManager().getById(prompt.caseId());
                    if (cCase != null) {
                        openAdminEditMenu(player, cCase);
                        return;
                    }
                }
                openAdminListMenu(player, 0);
                return;
            }

            switch (prompt.mode()) {
                case CREATE_CASE_ID -> {
                    String cleanId = ChatColor.stripColor(raw).trim().toLowerCase().replaceAll("[^a-z0-9_]", "_");
                    if (cleanId.isEmpty()) {
                        ColorUtil.send(player, plugin.getPrefix(), "&cНекорректный ID кейса!");
                        openAdminListMenu(player, 0);
                        return;
                    }
                    CosmeticCase created = plugin.getCaseManager().createCase(cleanId);
                    if (created == null) {
                        ColorUtil.send(player, plugin.getPrefix(), "&cКейс с ID &f" + cleanId + " &cуже существует!");
                        openAdminListMenu(player, 0);
                        return;
                    }
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.3f);
                    ColorUtil.send(player, plugin.getPrefix(), "&aКейс &f" + created.getId() + " &aсоздан!");
                    openAdminEditMenu(player, created);
                }
                case EDIT_CASE_NAME -> {
                    CosmeticCase cCase = plugin.getCaseManager().getById(prompt.caseId());
                    if (cCase == null) return;
                    cCase.setDisplayName(raw);
                    plugin.getCaseManager().saveCases();
                    plugin.getCaseManager().refreshHolograms(cCase);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                    ColorUtil.send(player, plugin.getPrefix(), "&aНазвание кейса обновлено: " + cCase.getDisplayName());
                    openAdminEditMenu(player, cCase);
                }
                case EDIT_CASE_PRICE -> {
                    CosmeticCase cCase = plugin.getCaseManager().getById(prompt.caseId());
                    if (cCase == null) return;
                    try {
                        long price = Long.parseLong(ChatColor.stripColor(raw).replace(" ", ""));
                        if (price < 0) throw new NumberFormatException();
                        cCase.setPrice(price);
                        plugin.getCaseManager().saveCases();
                        plugin.getCaseManager().refreshHolograms(cCase);
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                        ColorUtil.send(player, plugin.getPrefix(), "&aЦена кейса установлена: &#FFD980"
                                + ColorUtil.formatWithSpaces(price));
                    } catch (NumberFormatException e) {
                        ColorUtil.send(player, plugin.getPrefix(), "&cВведите корректное число >= 0!");
                    }
                    openAdminEditMenu(player, cCase);
                }
                case EDIT_CASE_COLOR -> {
                    CosmeticCase cCase = plugin.getCaseManager().getById(prompt.caseId());
                    if (cCase == null) return;
                    String hex = ChatColor.stripColor(raw).trim();
                    if (!hex.startsWith("#")) hex = "#" + hex;
                    if (hex.matches("#[0-9a-fA-F]{6}")) {
                        cCase.setParticleColorHex(hex.toUpperCase());
                        plugin.getCaseManager().saveCases();
                        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                        ColorUtil.send(player, plugin.getPrefix(), "&aЦвет частиц кейса обновлён на &f" + hex.toUpperCase());
                    } else {
                        ColorUtil.send(player, plugin.getPrefix(), "&cНеверный формат HEX! Пример: &f#FB923C");
                    }
                    openAdminEditMenu(player, cCase);
                }
            }
        });
    }

    // ==========================================
    //            ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ
    // ==========================================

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
