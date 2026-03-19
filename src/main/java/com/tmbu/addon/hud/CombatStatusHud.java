package com.tmbu.addon.hud;

import com.tmbu.addon.CpvpAddon;
import com.tmbu.addon.modules.cpvp.CombatState;
import com.tmbu.addon.modules.cpvp.CrystalPvpBot;
import com.tmbu.addon.modules.cpvp.TargetSelector;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

/**
 * HUD element displaying CrystalPVP Bot status: state, target info, health, and active modules.
 * Requirements: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6, 5.7
 */
public class CombatStatusHud extends HudElement {

    public static final HudElementInfo<CombatStatusHud> INFO =
        new HudElementInfo<>(CpvpAddon.HUD_GROUP, "crystal-pvp-status",
            "Displays CrystalPVP Bot status.", CombatStatusHud::new);

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<SettingColor> backgroundColor = sgGeneral.add(new ColorSetting.Builder()
        .name("background-color")
        .description("Background color of the HUD element.")
        .defaultValue(new SettingColor(0, 0, 0, 128))
        .build());

    private final Setting<SettingColor> textColor = sgGeneral.add(new ColorSetting.Builder()
        .name("text-color")
        .description("Text color of the HUD element.")
        .defaultValue(new SettingColor(255, 255, 255, 255))
        .build());

    /** Module abbreviations in order, matching the boolean[10] enabledModules array. */
    private static final String[] MODULE_ABBREVIATIONS = {
        "CA", "AC", "OH", "SU", "HF", "SM", "PM", "AT", "ST", "AN"
    };

    public CombatStatusHud() {
        super(INFO);
    }

    @Override
    public void render(HudRenderer renderer) {
        CrystalPvpBot bot = Modules.get().get(CrystalPvpBot.class);

        String hudText;
        if (bot == null) {
            hudText = "Bot not loaded";
        } else {
            CombatState state = bot.getState();
            Object targetObj = bot.getTarget();
            String targetName = null;
            double distance = 0;
            if (targetObj instanceof TargetSelector.TargetInfo info) {
                targetName = info.name();
                distance = info.distance();
            }
            double health = PlayerUtils.getTotalHealth();
            boolean[] enabledModules = new boolean[] {
                bot.isBotEnabledCrystalAura(),
                bot.isBotEnabledAutoCity(),
                bot.isBotEnabledOffhand(),
                bot.isBotEnabledSurround(),
                bot.isBotEnabledHoleFiller(),
                bot.isBotEnabledSpeedMine(),
                bot.isBotEnabledPacketMine(),
                bot.isBotEnabledAutoTrap(),
                bot.isBotEnabledSelfTrap(),
                bot.isBotEnabledAnchor()
            };
            hudText = formatHudText(state, targetName, distance, health, enabledModules);
        }

        String[] lines = hudText.split("\n");
        double lineHeight = renderer.textHeight(true);
        double maxWidth = 0;
        for (String line : lines) {
            double w = renderer.textWidth(line, true);
            if (w > maxWidth) maxWidth = w;
        }
        double totalHeight = lineHeight * lines.length;

        setSize(maxWidth, totalHeight);

        // Render background
        renderer.quad(x, y, getWidth(), getHeight(), backgroundColor.get());

        // Render text lines
        Color color = textColor.get();
        for (int i = 0; i < lines.length; i++) {
            renderer.text(lines[i], x, y + (lineHeight * i), color, true);
        }
    }

    /**
     * Pure function that formats the HUD display text. Delegates to CombatStatusHudFormatter
     * for testability without Minecraft dependencies.
     *
     * @param state          current combat state
     * @param targetName     name of the current target, or null if no target
     * @param distance       distance to the target
     * @param health         player health value
     * @param enabledModules boolean[10] flags in order: CA, AC, OH, SU, HF, SM, PM, AT, ST, AN
     * @return formatted multi-line HUD text
     */
    public static String formatHudText(CombatState state, String targetName, double distance,
                                        double health, boolean[] enabledModules) {
        return CombatStatusHudFormatter.formatHudText(state, targetName, distance, health, enabledModules);
    }
}
