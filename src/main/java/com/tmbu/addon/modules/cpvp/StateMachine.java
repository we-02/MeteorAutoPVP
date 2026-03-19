package com.tmbu.addon.modules.cpvp;

/**
 * Manages combat state transitions. Pure logic, no Minecraft dependencies.
 * All state evaluation is done through the pure {@link #evaluateState} method
 * which takes all inputs as parameters and returns the new state.
 */
public class StateMachine {

    private CombatState state = CombatState.IDLE;

    public CombatState getState() {
        return state;
    }

    public void setState(CombatState state) {
        this.state = state;
    }

    /**
     * Pure function that evaluates the next combat state based on all inputs.
     * No side effects — returns the new state without modifying internal state.
     *
     * @param hasTarget      whether a valid target exists
     * @param distance       distance to the target (ignored when hasTarget is false)
     * @param inHole         whether the player is currently in a hole
     * @param health         player's current health (health + absorption)
     * @param retreatHealth  health threshold below which the bot retreats
     * @param engageRange    distance threshold for engaging vs positioning
     * @param previousState  the current/previous combat state
     * @return the new CombatState
     */
    public CombatState evaluateState(boolean hasTarget, double distance, boolean inHole,
                                     double health, double retreatHealth, double engageRange,
                                     CombatState previousState) {
        // No target → IDLE
        if (!hasTarget) {
            return CombatState.IDLE;
        }

        // Low health → RETREATING (from any state except when already retreating and health recovered)
        if (health <= retreatHealth) {
            return CombatState.RETREATING;
        }

        // Health is above retreat threshold from here on

        // Transition from RETREATING back to ENGAGING when health recovers
        if (previousState == CombatState.RETREATING) {
            return CombatState.ENGAGING;
        }

        // Transition from COMBAT when target moves beyond engage range and player not in hole → PURSUIT
        if (previousState == CombatState.COMBAT && distance > engageRange && !inHole) {
            return CombatState.PURSUIT;
        }

        // Within engage range
        if (distance <= engageRange) {
            if (inHole) {
                return CombatState.COMBAT;
            } else {
                return CombatState.POSITIONING;
            }
        }

        // Beyond engage range (distance > engageRange)
        // From PURSUIT state, stay in PURSUIT (chasing target)
        if (previousState == CombatState.PURSUIT) {
            return CombatState.PURSUIT;
        }

        // From any other non-COMBAT state with distance > engageRange → ENGAGING
        return CombatState.ENGAGING;
    }
}
