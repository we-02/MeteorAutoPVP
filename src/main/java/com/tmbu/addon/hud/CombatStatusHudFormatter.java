package com.tmbu.addon.hud;

import com.tmbu.addon.modules.cpvp.CombatState;

/**
 * Pure formatting logic for the CombatStatusHud, extracted for testability
 * without Minecraft class loading dependencies.
 */
public final class CombatStatusHudFormatter {

    /** Module abbreviations in order, matching the boolean[10] enabledModules array. */
    public static final String[] MODULE_ABBREVIATIONS = {
        "CA", "AC", "OH", "SU", "HF", "SM", "PM", "AT", "ST", "AN"
    };

    private CombatStatusHudFormatter() {}

    /**
     * Pure function that formats the HUD display text. Testable without Minecraft dependencies.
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
        StringBuilder sb = new StringBuilder();

        // Line 1: State text
        String stateText = switch (state) {
            case IDLE -> "Idle";
            case ENGAGING -> "Engaging";
            case POSITIONING -> "Positioning";
            case COMBAT -> "Combat";
            case PURSUIT -> "Pursuit";
            case RETREATING -> "Retreating";
        };
        sb.append(stateText);

        // Line 2: Target info
        sb.append('\n');
        if (targetName != null) {
            sb.append("Target: ").append(targetName)
              .append(" (").append(String.format("%.1f", distance)).append(")");
        } else {
            sb.append("No Target");
        }

        // Line 3: Health
        sb.append('\n');
        sb.append("Health: ").append((int) health);

        // Line 4: Modules
        sb.append('\n');
        sb.append("Modules: ");
        StringBuilder modules = new StringBuilder();
        if (enabledModules != null) {
            for (int i = 0; i < enabledModules.length && i < MODULE_ABBREVIATIONS.length; i++) {
                if (enabledModules[i]) {
                    if (modules.length() > 0) modules.append(", ");
                    modules.append(MODULE_ABBREVIATIONS[i]);
                }
            }
        }
        if (modules.length() == 0) {
            sb.append("None");
        } else {
            sb.append(modules);
        }

        return sb.toString();
    }
}
