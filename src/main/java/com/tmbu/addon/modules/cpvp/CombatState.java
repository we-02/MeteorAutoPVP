package com.tmbu.addon.modules.cpvp;

/**
 * Combat states for the CrystalPVP Bot state machine.
 */
public enum CombatState {
    IDLE,        // No target, all bot modules disabled
    ENGAGING,    // Target found, moving toward target, CA + Offhand enabled
    POSITIONING, // Within engage range, seeking a hole, CA + Offhand enabled
    COMBAT,      // In hole, within range, full combat modules enabled
    PURSUIT,     // Target fled beyond engage range from COMBAT, chasing with CA + Offhand + Anchor
    RETREATING   // Low health, seeking nearest hole, defensive modules enabled
}
