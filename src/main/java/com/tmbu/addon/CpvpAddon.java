package com.tmbu.addon;

import com.tmbu.addon.commands.CommandExample;
import com.tmbu.addon.hud.CombatStatusHud;
import com.tmbu.addon.hud.HudExample;
import com.tmbu.addon.modules.ModuleExample;
import com.tmbu.addon.modules.cpvp.CrystalPvpBot;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class CpvpAddon extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("CPVP");
    public static final HudGroup HUD_GROUP = new HudGroup("CPVP");

    @Override
    public void onInitialize() {
        LOG.info("Initializing CPVP Bot");

        // Modules
        Modules.get().add(new ModuleExample());
        Modules.get().add(new CrystalPvpBot());

        // Commands
        Commands.add(new CommandExample());

        // HUD
        Hud.get().register(HudExample.INFO);
        Hud.get().register(CombatStatusHud.INFO);
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.tmbu.addon";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("tmbu", "cpvp-bot");
    }
}
