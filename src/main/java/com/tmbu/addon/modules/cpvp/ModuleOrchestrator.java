package com.tmbu.addon.modules.cpvp;

import meteordevelopment.meteorclient.systems.modules.Module;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Enables/disables Meteor Client combat modules based on the current combat state.
 * Tracks which modules the bot enabled (vs player-enabled) to avoid disabling
 * modules the player toggled independently.
 */
public class ModuleOrchestrator {

    // --- OrchestrationSettings record ---
    public record OrchestrationSettings(
        boolean useCrystalAura,
        boolean useOffhand,
        boolean useSurround,
        boolean useAutoCity,
        boolean useHoleFiller,
        boolean useSpeedMine,
        boolean usePacketMine,
        boolean useAutoTrap,
        boolean useSelfTrap,
        boolean useAnchor
    ) {}

    // --- ModuleStates record ---
    public record ModuleStates(
        boolean crystalAura,
        boolean autoCity,
        boolean offhand,
        boolean surround,
        boolean holeFiller,
        boolean speedMine,
        boolean packetMine,
        boolean autoTrap,
        boolean selfTrap,
        boolean anchor
    ) {}

    // --- Bot-enabled tracking flags ---
    boolean botEnabledCrystalAura = false;
    boolean botEnabledAutoCity = false;
    boolean botEnabledOffhand = false;
    boolean botEnabledSurround = false;
    boolean botEnabledHoleFiller = false;
    boolean botEnabledSpeedMine = false;
    boolean botEnabledPacketMine = false;
    boolean botEnabledAutoTrap = false;
    boolean botEnabledSelfTrap = false;
    boolean botEnabledAnchor = false;

    /**
     * Enable a module only if the setting allows it and the module is not already active.
     * Sets the bot-enabled flag to true via the flagSetter.
     */
    public void botEnable(Module module, boolean settingEnabled, Consumer<Boolean> flagSetter) {
        if (settingEnabled && !module.isActive()) {
            module.enable();
            flagSetter.accept(true);
        }
    }

    /**
     * Disable a module only if the bot previously enabled it (flagGetter returns true).
     * Sets the bot-enabled flag to false via the flagSetter.
     */
    public void botDisable(Module module, Supplier<Boolean> flagGetter, Consumer<Boolean> flagSetter) {
        if (flagGetter.get()) {
            module.disable();
            flagSetter.accept(false);
        }
    }

    /**
     * Apply module orchestration based on the current combat state.
     * Uses Minecraft Module instances for runtime enable/disable.
     */
    public void applyOrchestration(
        CombatState state,
        OrchestrationSettings settings,
        boolean targetSurrounded,
        double targetDistance,
        boolean playerInHole,
        Module crystalAura,
        Module autoCity,
        Module offhand,
        Module surround,
        Module holeFiller,
        Module speedMine,
        Module packetMine,
        Module autoTrap,
        Module selfTrap,
        Module anchor
    ) {
        ModuleStates expected = getExpectedModuleStates(state, settings, targetSurrounded, targetDistance, playerInHole);

        // CrystalAura
        if (expected.crystalAura()) {
            botEnable(crystalAura, settings.useCrystalAura(), v -> botEnabledCrystalAura = v);
        } else {
            botDisable(crystalAura, () -> botEnabledCrystalAura, v -> botEnabledCrystalAura = v);
        }

        // AutoCity
        if (expected.autoCity()) {
            botEnable(autoCity, settings.useAutoCity(), v -> botEnabledAutoCity = v);
        } else {
            botDisable(autoCity, () -> botEnabledAutoCity, v -> botEnabledAutoCity = v);
        }

        // Offhand
        if (expected.offhand()) {
            botEnable(offhand, settings.useOffhand(), v -> botEnabledOffhand = v);
        } else {
            botDisable(offhand, () -> botEnabledOffhand, v -> botEnabledOffhand = v);
        }

        // Surround
        if (expected.surround()) {
            botEnable(surround, settings.useSurround(), v -> botEnabledSurround = v);
        } else {
            botDisable(surround, () -> botEnabledSurround, v -> botEnabledSurround = v);
        }

        // HoleFiller
        if (expected.holeFiller()) {
            botEnable(holeFiller, settings.useHoleFiller(), v -> botEnabledHoleFiller = v);
        } else {
            botDisable(holeFiller, () -> botEnabledHoleFiller, v -> botEnabledHoleFiller = v);
        }

        // SpeedMine
        if (expected.speedMine()) {
            botEnable(speedMine, settings.useSpeedMine(), v -> botEnabledSpeedMine = v);
        } else {
            botDisable(speedMine, () -> botEnabledSpeedMine, v -> botEnabledSpeedMine = v);
        }

        // PacketMine
        if (expected.packetMine()) {
            botEnable(packetMine, settings.usePacketMine(), v -> botEnabledPacketMine = v);
        } else {
            botDisable(packetMine, () -> botEnabledPacketMine, v -> botEnabledPacketMine = v);
        }

        // AutoTrap
        if (expected.autoTrap()) {
            botEnable(autoTrap, settings.useAutoTrap(), v -> botEnabledAutoTrap = v);
        } else {
            botDisable(autoTrap, () -> botEnabledAutoTrap, v -> botEnabledAutoTrap = v);
        }

        // SelfTrap
        if (expected.selfTrap()) {
            botEnable(selfTrap, settings.useSelfTrap(), v -> botEnabledSelfTrap = v);
        } else {
            botDisable(selfTrap, () -> botEnabledSelfTrap, v -> botEnabledSelfTrap = v);
        }

        // Anchor
        if (expected.anchor()) {
            botEnable(anchor, settings.useAnchor(), v -> botEnabledAnchor = v);
        } else {
            botDisable(anchor, () -> botEnabledAnchor, v -> botEnabledAnchor = v);
        }
    }

    /**
     * Disable all modules that the bot previously enabled. Used for cleanup on deactivation.
     */
    public void disableAllBotModules(
        Module crystalAura,
        Module autoCity,
        Module offhand,
        Module surround,
        Module holeFiller,
        Module speedMine,
        Module packetMine,
        Module autoTrap,
        Module selfTrap,
        Module anchor
    ) {
        botDisable(crystalAura, () -> botEnabledCrystalAura, v -> botEnabledCrystalAura = v);
        botDisable(autoCity, () -> botEnabledAutoCity, v -> botEnabledAutoCity = v);
        botDisable(offhand, () -> botEnabledOffhand, v -> botEnabledOffhand = v);
        botDisable(surround, () -> botEnabledSurround, v -> botEnabledSurround = v);
        botDisable(holeFiller, () -> botEnabledHoleFiller, v -> botEnabledHoleFiller = v);
        botDisable(speedMine, () -> botEnabledSpeedMine, v -> botEnabledSpeedMine = v);
        botDisable(packetMine, () -> botEnabledPacketMine, v -> botEnabledPacketMine = v);
        botDisable(autoTrap, () -> botEnabledAutoTrap, v -> botEnabledAutoTrap = v);
        botDisable(selfTrap, () -> botEnabledSelfTrap, v -> botEnabledSelfTrap = v);
        botDisable(anchor, () -> botEnabledAnchor, v -> botEnabledAnchor = v);
    }

    /**
     * Pure static method that computes the expected enabled/disabled state for each module
     * based on the combat state and settings. NO Minecraft dependencies.
     * This is the method that property tests validate.
     */
    public static ModuleStates getExpectedModuleStates(
        CombatState state,
        OrchestrationSettings settings,
        boolean targetSurrounded,
        double targetDistance,
        boolean playerInHole
    ) {
        return switch (state) {
            case IDLE -> new ModuleStates(
                false, false, false, false, false, false, false, false, false, false
            );
            case ENGAGING -> new ModuleStates(
                settings.useCrystalAura(),  // crystalAura
                false,                       // autoCity
                settings.useOffhand(),       // offhand
                false,                       // surround
                false,                       // holeFiller
                false,                       // speedMine
                false,                       // packetMine
                false,                       // autoTrap
                false,                       // selfTrap
                false                        // anchor
            );
            case POSITIONING -> new ModuleStates(
                settings.useCrystalAura(),  // crystalAura
                false,                       // autoCity
                settings.useOffhand(),       // offhand
                false,                       // surround
                false,                       // holeFiller
                false,                       // speedMine
                false,                       // packetMine
                false,                       // autoTrap
                false,                       // selfTrap
                settings.useAnchor()         // anchor
            );
            case COMBAT -> {
                boolean enableAutoCity = targetSurrounded && settings.useAutoCity();
                boolean enableSpeedMine = enableAutoCity && settings.useSpeedMine();
                boolean enablePacketMine = enableAutoCity && settings.usePacketMine();
                boolean enableAutoTrap = targetDistance < 3.0 && settings.useAutoTrap();
                boolean enableSelfTrap = playerInHole && settings.useSelfTrap();

                yield new ModuleStates(
                    settings.useCrystalAura(),  // crystalAura
                    enableAutoCity,              // autoCity
                    settings.useOffhand(),       // offhand
                    settings.useSurround(),      // surround
                    settings.useHoleFiller(),    // holeFiller
                    enableSpeedMine,             // speedMine
                    enablePacketMine,            // packetMine
                    enableAutoTrap,              // autoTrap
                    enableSelfTrap,              // selfTrap
                    false                        // anchor
                );
            }
            case PURSUIT -> new ModuleStates(
                settings.useCrystalAura(),  // crystalAura
                false,                       // autoCity
                settings.useOffhand(),       // offhand
                false,                       // surround
                false,                       // holeFiller
                false,                       // speedMine
                false,                       // packetMine
                false,                       // autoTrap
                false,                       // selfTrap
                settings.useAnchor()         // anchor
            );
            case RETREATING -> new ModuleStates(
                settings.useCrystalAura(),  // crystalAura
                false,                       // autoCity
                settings.useOffhand(),       // offhand
                settings.useSurround(),      // surround
                false,                       // holeFiller
                false,                       // speedMine
                false,                       // packetMine
                false,                       // autoTrap
                false,                       // selfTrap
                settings.useAnchor()         // anchor
            );
        };
    }
}
