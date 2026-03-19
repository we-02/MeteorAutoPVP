package com.tmbu.addon.modules.cpvp;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Finds and tracks enemy players with target stickiness.
 * Pure static functions are exposed for testability without Minecraft dependencies.
 *
 * Requirements: 2.1, 2.2, 2.3, 2.4, 2.5, 2.7, 2.8
 */
public class TargetSelector {

    /**
     * Priority modes for target selection.
     */
    public enum Priority {
        Closest,
        LowestHealth
    }

    /**
     * Simple data record for testable target information, decoupled from Minecraft's PlayerEntity.
     */
    public record TargetInfo(String name, double distance, double health, boolean hasArmor, boolean isAlive) {}

    // --- Instance fields for stateful tracking ---
    private Object currentTarget;
    private int lockTicksRemaining;

    public TargetSelector() {
        this.currentTarget = null;
        this.lockTicksRemaining = 0;
    }

    public Object getCurrentTarget() {
        return currentTarget;
    }

    public void setCurrentTarget(Object target) {
        this.currentTarget = target;
    }

    public int getLockTicksRemaining() {
        return lockTicksRemaining;
    }

    public void setLockTicksRemaining(int ticks) {
        this.lockTicksRemaining = ticks;
    }

    // --- Pure static functions for testability ---

    /**
     * Filters a list of targets based on range, friend status, game mode, alive status, and armor.
     * Pure function — no Minecraft dependencies.
     *
     * @param players         list of target info to filter
     * @param range           maximum distance to include
     * @param ignoreNakeds    if true, exclude players with no armor
     * @param friendChecker   predicate returning true if the player should be EXCLUDED (is a friend)
     * @param gameModeChecker predicate returning true if the player should be EXCLUDED (creative/spectator)
     * @return filtered list of valid targets
     */
    public static List<TargetInfo> filterTargets(List<TargetInfo> players, double range,
                                                  boolean ignoreNakeds,
                                                  Predicate<TargetInfo> friendChecker,
                                                  Predicate<TargetInfo> gameModeChecker) {
        return players.stream()
            .filter(TargetInfo::isAlive)
            .filter(p -> p.distance() <= range)
            .filter(p -> !friendChecker.test(p))
            .filter(p -> !gameModeChecker.test(p))
            .filter(p -> !ignoreNakeds || p.hasArmor())
            .collect(Collectors.toList());
    }

    /**
     * Sorts the filtered targets by the given priority and returns the best one.
     * Pure function — no Minecraft dependencies.
     *
     * @param targets  list of valid targets (should be non-empty)
     * @param priority sorting priority (Closest or LowestHealth)
     * @return the best target, or null if the list is empty
     */
    public static TargetInfo sortAndSelect(List<TargetInfo> targets, Priority priority) {
        if (targets == null || targets.isEmpty()) {
            return null;
        }

        Comparator<TargetInfo> comparator = switch (priority) {
            case Closest -> Comparator.comparingDouble(TargetInfo::distance);
            case LowestHealth -> Comparator.comparingDouble(TargetInfo::health);
        };

        return targets.stream().min(comparator).orElse(null);
    }

    /**
     * Checks if a target is surrounded by blast-resistant blocks on all 4 horizontal sides.
     * Pure function — takes exactly 4 blast resistance values (N, S, E, W).
     *
     * @param blastResistances array of exactly 4 doubles representing blast resistance
     *                         of blocks at N, S, E, W positions around the target's feet
     * @return true if all 4 values are >= 600
     */
    public static boolean isTargetSurrounded(double[] blastResistances) {
        if (blastResistances == null || blastResistances.length != 4) {
            return false;
        }
        for (double resistance : blastResistances) {
            if (resistance < 600.0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Determines whether the bot should switch away from the current target.
     * Returns true if a switch is warranted (current target is null, lock expired, or target invalid).
     * Pure function for target stickiness logic.
     *
     * @param currentTarget      the current tracked target (null means no target)
     * @param lockTicksRemaining ticks remaining on the target lock
     * @param isValid            whether the current target is still valid (alive, in range, not disconnected)
     * @return true if the bot should switch to a new target
     */
    public static boolean shouldSwitchTarget(Object currentTarget, int lockTicksRemaining, boolean isValid) {
        if (currentTarget == null) {
            return true;
        }
        if (!isValid) {
            return true;
        }
        if (lockTicksRemaining <= 0) {
            return true;
        }
        return false;
    }

    /**
     * High-level target finding that combines filtering, stickiness, and selection.
     * This is the non-pure method that updates internal state (currentTarget, lockTicksRemaining).
     *
     * @param players         all candidate players
     * @param range           target range setting
     * @param ignoreNakeds    ignore-nakeds setting
     * @param friendChecker   predicate: true if player is a friend (should be excluded)
     * @param gameModeChecker predicate: true if player is in creative/spectator (should be excluded)
     * @param priority        target priority setting
     * @param targetLockTime  target lock time in ticks
     * @param isCurrentValid  whether the current target is still valid
     * @return the selected TargetInfo, or null if no valid target
     */
    public TargetInfo findTarget(List<TargetInfo> players, double range, boolean ignoreNakeds,
                                  Predicate<TargetInfo> friendChecker,
                                  Predicate<TargetInfo> gameModeChecker,
                                  Priority priority, int targetLockTime,
                                  boolean isCurrentValid) {
        // Decrement lock timer each tick
        if (lockTicksRemaining > 0) {
            lockTicksRemaining--;
        }

        // Check stickiness — keep current target if lock is active and target is valid
        if (!shouldSwitchTarget(currentTarget, lockTicksRemaining, isCurrentValid)) {
            // Find the current target's updated info in the player list
            List<TargetInfo> filtered = filterTargets(players, range, ignoreNakeds, friendChecker, gameModeChecker);
            for (TargetInfo info : filtered) {
                if (info.name().equals(((TargetInfo) currentTarget).name())) {
                    return info;
                }
            }
            // Current target no longer in filtered list — fall through to re-select
        }

        // Filter and select a new target
        List<TargetInfo> filtered = filterTargets(players, range, ignoreNakeds, friendChecker, gameModeChecker);
        TargetInfo selected = sortAndSelect(filtered, priority);

        if (selected != null) {
            currentTarget = selected;
            lockTicksRemaining = targetLockTime;
        } else {
            currentTarget = null;
            lockTicksRemaining = 0;
        }

        return selected;
    }
}
