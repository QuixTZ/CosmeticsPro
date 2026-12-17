package dev.cosmetics.util;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class ItemBuilder {

    private final ItemStack item;
    private final ItemMeta meta;

    public static ItemBuilder customHead(String textureHashOrUrl) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta m = head.getItemMeta();
        if (m instanceof SkullMeta skullMeta && textureHashOrUrl != null && !textureHashOrUrl.isBlank()) {
            try {
                String urlStr = textureHashOrUrl.startsWith("http")
                        ? textureHashOrUrl
                        : "https://textures.minecraft.net/texture/" + textureHashOrUrl;
                PlayerProfile profile = Bukkit.createPlayerProfile(UUID.randomUUID(), "CosmeticsMC");
                PlayerTextures textures = profile.getTextures();
                textures.setSkin(new URL(urlStr));
                profile.setTextures(textures);
                skullMeta.setOwnerProfile(profile);
                head.setItemMeta(skullMeta);
            } catch (MalformedURLException ignored) {
            }
        }
        return new ItemBuilder(head);
    }

    public ItemBuilder(Material material) {
        this.item = new ItemStack(material != null ? material : Material.NETHER_STAR);
        this.meta = this.item.getItemMeta();
    }

    public ItemBuilder(ItemStack base) {
        this.item = base.clone();
        this.meta = this.item.getItemMeta();
    }

    public ItemBuilder name(String displayName) {
        if (meta != null) {
            meta.setDisplayName(ColorUtil.color(displayName));
        }
        return this;
    }

    public ItemBuilder lore(String... lines) {
        return lore(Arrays.asList(lines));
    }

    public ItemBuilder lore(List<String> lines) {
        if (meta != null) {
            List<String> colored = new ArrayList<>(lines.size());
            for (String line : lines) {
                colored.add(ColorUtil.color(line));
            }
            meta.setLore(colored);
        }
        return this;
    }

    public ItemBuilder hideFlags() {
        if (meta != null) {
            meta.addItemFlags(ItemFlag.values());
        }
        return this;
    }

    public ItemBuilder glow(boolean enabled) {
        if (enabled && meta != null) {
            meta.addEnchant(Enchantment.DURABILITY, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        return this;
    }

    public ItemBuilder customModelData(int cmd) {
        if (cmd > 0 && meta != null) {
            meta.setCustomModelData(cmd);
        }
        return this;
    }

    public ItemBuilder color(Color color) {
        if (color != null && meta != null) {
            if (meta instanceof PotionMeta potionMeta) {
                potionMeta.setColor(color);
                potionMeta.addItemFlags(ItemFlag.HIDE_POTION_EFFECTS);
            } else if (meta instanceof LeatherArmorMeta leatherMeta) {
                leatherMeta.setColor(color);
            }
        }
        return this;
    }

    public ItemStack build() {
        if (meta != null) {
            item.setItemMeta(meta);
        }
        return item;
    }
}
