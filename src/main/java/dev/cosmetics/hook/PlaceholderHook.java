package dev.cosmetics.hook;

import dev.cosmetics.CosmeticsPlugin;

public final class PlaceholderHook {

    private static boolean registered = false;

    private PlaceholderHook() {
    }

    public static void tryRegister(CosmeticsPlugin plugin) {
        if (registered) {
            return;
        }
        try {
            new CosmeticsPlaceholderExpansion(plugin).register();
            new CoinsPlaceholderExpansion(plugin).register();
            registered = true;
            plugin.getLogger().info("PlaceholderAPI обнаружен! Плейсхолдеры %cosmetics_*% и %coins_*% зарегистрированы.");
        } catch (Throwable ignored) {
        }
    }
}
