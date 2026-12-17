package dev.cosmetics;

import dev.cosmetics.command.CasesCommand;
import dev.cosmetics.command.CoinsCommand;
import dev.cosmetics.command.CosMarketCommand;
import dev.cosmetics.command.CosmeticsAdminCommand;
import dev.cosmetics.command.CosmeticsCommand;
import dev.cosmetics.gui.CaseGuiManager;
import dev.cosmetics.gui.CosmeticsGuiManager;
import dev.cosmetics.hook.PlaceholderHook;
import dev.cosmetics.listener.CosmeticsListener;
import dev.cosmetics.manager.ArmorCosmeticManager;
import dev.cosmetics.manager.CaseManager;
import dev.cosmetics.manager.CosmeticManager;
import dev.cosmetics.manager.ParticleEffectRenderer;
import dev.cosmetics.manager.PetCosmeticManager;
import dev.cosmetics.manager.ProfileManager;
import dev.cosmetics.manager.TitleManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class CosmeticsPlugin extends JavaPlugin {

    private CosmeticManager cosmeticManager;
    private ProfileManager profileManager;
    private ArmorCosmeticManager armorManager;
    private PetCosmeticManager petManager;
    private ParticleEffectRenderer particleRenderer;
    private TitleManager titleManager;
    private CosmeticsGuiManager guiManager;
    private CaseManager caseManager;
    private CaseGuiManager caseGuiManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.cosmeticManager = new CosmeticManager(this);
        this.profileManager = new ProfileManager(this);
        this.armorManager = new ArmorCosmeticManager(this);
        this.petManager = new PetCosmeticManager(this);
        this.particleRenderer = new ParticleEffectRenderer(this);
        this.titleManager = new TitleManager(this);
        this.guiManager = new CosmeticsGuiManager(this);
        this.caseManager = new CaseManager(this);
        this.caseGuiManager = new CaseGuiManager(this);

        Bukkit.getPluginManager().registerEvents(new CosmeticsListener(this), this);
        Bukkit.getPluginManager().registerEvents(this.guiManager, this);
        Bukkit.getPluginManager().registerEvents(this.caseGuiManager, this);

        CosmeticsCommand cosmCmd = new CosmeticsCommand(this);
        PluginCommand mainCmd = getCommand("cosmetics");
        if (mainCmd != null) {
            mainCmd.setExecutor(cosmCmd);
            mainCmd.setTabCompleter(cosmCmd);
        }

        CosmeticsAdminCommand adminCmd = new CosmeticsAdminCommand(this);
        PluginCommand adminPluginCmd = getCommand("cosmeticsadmin");
        if (adminPluginCmd != null) {
            adminPluginCmd.setExecutor(adminCmd);
            adminPluginCmd.setTabCompleter(adminCmd);
        }

        CoinsCommand coinsCmd = new CoinsCommand(this);
        PluginCommand coinsPluginCmd = getCommand("coins");
        if (coinsPluginCmd != null) {
            coinsPluginCmd.setExecutor(coinsCmd);
            coinsPluginCmd.setTabCompleter(coinsCmd);
        }

        CosMarketCommand marketCmd = new CosMarketCommand(this);
        PluginCommand marketPluginCmd = getCommand("cosmarket");
        if (marketPluginCmd != null) {
            marketPluginCmd.setExecutor(marketCmd);
            marketPluginCmd.setTabCompleter(marketCmd);
        }

        CasesCommand casesCmd = new CasesCommand(this);
        PluginCommand casesPluginCmd = getCommand("coscases");
        if (casesPluginCmd != null) {
            casesPluginCmd.setExecutor(casesCmd);
            casesPluginCmd.setTabCompleter(casesCmd);
        }

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            PlaceholderHook.tryRegister(this);
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            profileManager.getOrCreate(online);
            titleManager.updatePlayer(online);
        }

        getLogger().info("CosmeticsPro v" + getDescription().getVersion()
                + " успешно запущен! Загружено косметики: " + cosmeticManager.getAllCosmetics().size());
    }

    @Override
    public void onDisable() {
        if (particleRenderer != null) {
            particleRenderer.shutdown();
        }
        if (titleManager != null) {
            titleManager.shutdown();
        }
        if (caseManager != null) {
            caseManager.shutdown();
        }
        if (petManager != null) {
            petManager.shutdown();
        }
        if (armorManager != null) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                armorManager.clearCosmeticArmor(online);
            }
        }
        if (profileManager != null) {
            profileManager.saveAll();
        }
    }

    public void reloadAllConfigs() {
        if (profileManager != null) {
            profileManager.saveAll();
        }
        reloadConfig();
        cosmeticManager.loadCosmetics();
        if (caseManager != null) {
            caseManager.loadCases();
        }
        if (profileManager != null) {
            profileManager.loadAll();
        }
        if (petManager != null) {
            petManager.cleanupOrphanPets();
            petManager.startTicker();
        }
        if (armorManager != null) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                armorManager.clearCosmeticArmor(online);
            }
        }
        particleRenderer.startTicker();
        if (titleManager != null) {
            titleManager.cleanupOrphanTeams();
            titleManager.startTicker();
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            profileManager.getOrCreate(online);
            if (titleManager != null) {
                titleManager.updatePlayer(online);
            }
        }
    }

    public String getPrefix() {
        return getConfig().getString("messages.prefix", "");
    }

    public String getCoinsPrefix() {
        return getConfig().getString("messages.coins-prefix", "&#FFD980&lCoins &8» &r");
    }

    public CosmeticManager getCosmeticManager() {
        return cosmeticManager;
    }

    public ProfileManager getProfileManager() {
        return profileManager;
    }

    public ArmorCosmeticManager getArmorManager() {
        return armorManager;
    }

    public PetCosmeticManager getPetManager() {
        return petManager;
    }

    public ParticleEffectRenderer getParticleRenderer() {
        return particleRenderer;
    }

    public TitleManager getTitleManager() {
        return titleManager;
    }

    public CosmeticsGuiManager getGuiManager() {
        return guiManager;
    }

    public CaseManager getCaseManager() {
        return caseManager;
    }

    public CaseGuiManager getCaseGuiManager() {
        return caseGuiManager;
    }
}
