package com.tmbu.addon.modules.cpvp;

import com.tmbu.addon.modules.cpvp.movement.PathFollower;
import com.tmbu.addon.modules.cpvp.movement.ScaffoldEscape;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Handles pathfinding, hole scanning, movement input generation, and speed awareness.
 * Pure testable static methods are separated from runtime methods that depend on Minecraft APIs.
 *
 * Requirements: 3.1-3.21, 6.1-6.4
 */
public class MovementEngine {

    // --- Hole classification types ---

    /**
     * Hole type classification. Ordinal order matches priority: BEDROCK(0) > MIXED(1) > OBSIDIAN(2).
     */
    public enum HoleType {
        BEDROCK,  // All 5 blocks unbreakable — safest, immune to city
        MIXED,    // Combination of unbreakable + breakable blast-resistant
        OBSIDIAN  // All 5 blocks breakable blast-resistant — vulnerable to city
    }

    /**
     * A hole position with its classification type.
     */
    public record Hole(BlockPos pos, HoleType type) {}

    // --- Instance fields ---

    private static final Logger LOG = LoggerFactory.getLogger(MovementEngine.class);
    private boolean debug = false;
    private boolean scaffoldEnabled = true;

    AStarPathfinder pathfinder;
    List<BlockPos> currentPath;
    int currentPathIndex;
    BlockPos destinationPos;
    int stuckTimer;
    int consecutiveRecomputes;
    List<Hole> cachedHoles;
    int holeScanTickCounter;
    BlockPos lastScanPos;
    PathFollower pathFollower;
    ScaffoldEscape scaffoldEscape;

    public MovementEngine() {
        this.pathfinder = new AStarPathfinder();
        this.currentPath = new ArrayList<>();
        this.currentPathIndex = 0;
        this.destinationPos = null;
        this.stuckTimer = 0;
        this.consecutiveRecomputes = 0;
        this.cachedHoles = new ArrayList<>();
        this.holeScanTickCounter = 0;
        this.lastScanPos = null;
        this.pathFollower = new PathFollower();
        this.scaffoldEscape = new ScaffoldEscape();
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
        this.pathFollower.setDebug(debug);
        this.scaffoldEscape.setDebug(debug);
    }

    public void setScaffoldEnabled(boolean enabled) {
        this.scaffoldEnabled = enabled;
        if (!enabled) {
            scaffoldEscape.reset();
        }
    }

    // =========================================================================
    // PURE TESTABLE STATIC METHODS — No Minecraft dependencies
    // =========================================================================

    /**
     * Selects the best hole from candidates based on proximity and type priority.
     * Filters candidates within searchRadius of player AND within engageRange of target.
     * Priority: BEDROCK > MIXED > OBSIDIAN (by ordinal). Among same type, closest to player.
     *
     * @param candidates   list of candidate holes
     * @param playerPos    current player position
     * @param targetPos    current target position
     * @param searchRadius maximum distance from player to consider a hole
     * @param engageRange  maximum distance from target for the hole to be useful
     * @return the best hole, or null if no valid candidates
     */
    public static Hole findBestHole(List<Hole> candidates, BlockPos playerPos, BlockPos targetPos,
                                    int searchRadius, double engageRange) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }

        Hole best = null;
        double bestDistance = Double.MAX_VALUE;

        for (Hole hole : candidates) {
            double distToPlayer = distance(hole.pos(), playerPos);
            double distToTarget = distance(hole.pos(), targetPos);

            // Filter: must be within searchRadius of player AND within engageRange of target
            if (distToPlayer > searchRadius || distToTarget > engageRange) {
                continue;
            }

            if (best == null) {
                best = hole;
                bestDistance = distToPlayer;
            } else {
                int typeCmp = Integer.compare(hole.type().ordinal(), best.type().ordinal());
                if (typeCmp < 0) {
                    // Better type (lower ordinal = higher priority)
                    best = hole;
                    bestDistance = distToPlayer;
                } else if (typeCmp == 0 && distToPlayer < bestDistance) {
                    // Same type, closer to player
                    best = hole;
                    bestDistance = distToPlayer;
                }
            }
        }

        return best;
    }

    /**
     * Determines whether the A* path should be recomputed.
     *
     * @param destMoved         true if the destination has moved significantly
     * @param pathFinished      true if the current path has been fully traversed
     * @param pathObstructed    true if the next waypoint is no longer walkable
     * @param ticksSinceCompute ticks since the last path computation
     * @param stuckTicks        ticks the player has been stuck without progress
     * @return true if the path should be recomputed
     */
    public static boolean shouldRecomputePath(boolean destMoved, boolean pathFinished,
                                              boolean pathObstructed, int ticksSinceCompute,
                                              int stuckTicks) {
        return destMoved || pathFinished || pathObstructed
            || ticksSinceCompute >= 10 || stuckTicks >= 60;
    }

    /**
     * Computes the speed multiplier based on the Speed module's state and mode.
     *
     * @param speedActive true if the Speed module is active
     * @param speedMode   the Speed module's mode ("Vanilla" or "Strafe")
     * @param vanillaSpeed the Vanilla mode speed setting value
     * @param ncpSpeed     the Strafe mode NCP speed setting value
     * @param timer        the Speed module's timer multiplier
     * @return the effective speed multiplier (1.0 when Speed is inactive)
     */
    public static double getSpeedMultiplier(boolean speedActive, String speedMode,
                                            double vanillaSpeed, double ncpSpeed, double timer) {
        if (!speedActive) {
            return 1.0;
        }

        double timerFactor = Math.max(timer, 1.0);

        if ("Vanilla".equals(speedMode)) {
            return (vanillaSpeed / 4.317) * timerFactor;
        }

        if ("Strafe".equals(speedMode)) {
            return ncpSpeed * timerFactor;
        }

        // Unknown mode — default to 1.0
        return 1.0;
    }

    /**
     * Determines whether the bot should pause all operations.
     *
     * @param pauseOnUse         true if pause-on-use setting is enabled
     * @param pauseOnMine        true if pause-on-mine setting is enabled
     * @param pauseOnLag         true if pause-on-lag setting is enabled
     * @param isUsing            true if the player is currently using an item
     * @param isMining           true if the player is currently mining
     * @param tps                current server ticks per second
     * @param pauseModulesActive true if any module in the pause-modules list is active
     * @return true if the bot should pause
     */
    public static boolean shouldPause(boolean pauseOnUse, boolean pauseOnMine, boolean pauseOnLag,
                                      boolean isUsing, boolean isMining, double tps,
                                      boolean pauseModulesActive) {
        return (pauseOnUse && isUsing)
            || (pauseOnMine && isMining)
            || (pauseOnLag && tps < 10.0)
            || pauseModulesActive;
    }

    /**
     * Classifies a hole based on the properties of its 5 surrounding blocks
     * (N, S, E, W, DOWN).
     *
     * @param unbreakable    5 booleans: true if block is unbreakable (hardness < 0 and collidable)
     * @param blastResistant 5 booleans: true if block is blast-resistant (resistance >= 600 and hardness >= 0)
     * @return the HoleType, or null if not a valid hole
     */
    public static HoleType classifyHole(boolean[] unbreakable, boolean[] blastResistant) {
        if (unbreakable == null || blastResistant == null
            || unbreakable.length != 5 || blastResistant.length != 5) {
            return null;
        }

        // Every position must be either unbreakable or blastResistant
        for (int i = 0; i < 5; i++) {
            if (!unbreakable[i] && !blastResistant[i]) {
                return null; // Not a valid hole
            }
        }

        // Check if all unbreakable
        boolean allUnbreakable = true;
        boolean allBlastResistant = true;
        for (int i = 0; i < 5; i++) {
            if (!unbreakable[i]) {
                allUnbreakable = false;
            }
            if (!blastResistant[i]) {
                allBlastResistant = false;
            }
        }

        if (allUnbreakable) {
            return HoleType.BEDROCK;
        }
        if (allBlastResistant) {
            return HoleType.OBSIDIAN;
        }
        return HoleType.MIXED;
    }

    /**
     * Checks if the cached hole scan results are still valid.
     *
     * @param holeScanTickCounter ticks since last hole scan
     * @param lastScanPos         player position at last scan
     * @param currentPos          current player position
     * @return true if the cache is still valid
     */
    public static boolean isHoleScanCacheValid(int holeScanTickCounter, BlockPos lastScanPos,
                                               BlockPos currentPos) {
        if (lastScanPos == null) {
            return false;
        }
        return holeScanTickCounter < 10 && distance(lastScanPos, currentPos) <= 2.0;
    }

    // =========================================================================
    // RUNTIME METHODS — Depend on Minecraft APIs, not tested by property tests
    // =========================================================================

    /**
     * Main movement dispatch method. Called each tick by the bot.
     * Routes to the appropriate movement behavior based on combat state.
     *
     * @param state    current combat state
     * @param target   current target player (may be null)
     * @param world    the Minecraft world
     * @param autoMove whether auto-move is enabled
     * @param holeSearchRadius hole search radius setting
     * @param engageRange engage range setting
     */
    public void handleMovement(CombatState state, PlayerEntity target, World world,
                               boolean autoMove, int holeSearchRadius, double engageRange) {
        if (!autoMove || world == null) {
            if (debug) LOG.info("[CPVP-Move] Skipped: autoMove={} world={}", autoMove, world != null);
            return;
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;

        // Scaffold escape takes priority — if active, it handles movement this tick
        if (scaffoldEnabled && scaffoldEscape.tick(mc.player, world, currentPath, pathFollower)) {
            // Scaffold is handling movement, pause normal pathing
            pathFollower.stop();
            return;
        }

        if (debug) LOG.info("[CPVP-Move] handleMovement state={} target={}", state,
            target != null ? target.getName().getString() : "null");

        switch (state) {
            case ENGAGING -> {
                if (target != null) {
                    navigateToward(target.getBlockPos(), world);
                } else if (debug) LOG.info("[CPVP-Move] ENGAGING but target is null");
            }
            case POSITIONING -> {
                if (target != null) {
                    BlockPos playerPos = getPlayerBlockPos(world);
                    if (playerPos != null) {
                        scanHolesIfNeeded(playerPos, world, holeSearchRadius);
                        Hole bestHole = findBestHole(cachedHoles, playerPos,
                            target.getBlockPos(), holeSearchRadius, engageRange);
                        if (debug) LOG.info("[CPVP-Move] POSITIONING holes={} bestHole={}",
                            cachedHoles.size(), bestHole != null ? bestHole.pos() : "null");
                        if (bestHole != null) {
                            navigateToward(bestHole.pos(), world);
                            if (playerPos.equals(bestHole.pos())) {
                                centerInHole();
                            }
                        }
                    } else if (debug) LOG.info("[CPVP-Move] POSITIONING playerPos is null");
                }
            }
            case PURSUIT -> {
                if (target != null) {
                    navigateToward(target.getBlockPos(), world);
                } else if (debug) LOG.info("[CPVP-Move] PURSUIT but target is null");
            }
            case RETREATING -> {
                BlockPos playerPos = getPlayerBlockPos(world);
                if (playerPos != null) {
                    scanHolesIfNeeded(playerPos, world, holeSearchRadius);
                    Hole nearest = findNearestHole(cachedHoles, playerPos);
                    if (debug) LOG.info("[CPVP-Move] RETREATING holes={} nearest={}",
                        cachedHoles.size(), nearest != null ? nearest.pos() : "null");
                    if (nearest != null) {
                        navigateToward(nearest.pos(), world);
                    }
                } else if (debug) LOG.info("[CPVP-Move] RETREATING playerPos is null");
            }
            case IDLE, COMBAT -> {
                // No movement generation in IDLE or COMBAT states — stop any active path following
                pathFollower.stop();
            }
        }
    }

    /**
     * Navigate toward a destination using A* pathfinding.
     * Handles path computation, recomputation triggers, and stuck detection.
     */
    private void navigateToward(BlockPos destination, World world) {
        boolean destMoved = destinationPos == null || !destinationPos.equals(destination);
        // Path is finished if it's empty, or the PathFollower completed/stopped
        boolean pathFinished = currentPath.isEmpty() || (!pathFollower.isActive() && destinationPos != null);
        boolean pathObstructed = false;
        // We can't easily check obstruction mid-path with the PathFollower,
        // but recomputation on dest move, finish, or stuck timer covers it.

        if (shouldRecomputePath(destMoved, pathFinished, pathObstructed, holeScanTickCounter, stuckTimer)) {
            BlockPos playerPos = getPlayerBlockPos(world);
            if (playerPos != null) {
                if (debug) LOG.info("[CPVP-Move] Recomputing path from {} to {} (destMoved={} finished={} stuck={})",
                    playerPos, destination, destMoved, pathFinished, stuckTimer);

                currentPath = pathfinder.computePath(playerPos, destination,
                    AStarPathfinder.DEFAULT_MAX_ITERATIONS, pos -> AStarPathfinder.isWalkable(pos, world));
                currentPathIndex = 0;
                destinationPos = destination;
                pathFollower.stop(); // Stop current following so followPath() restarts it with new path

                if (debug) LOG.info("[CPVP-Move] Path computed: {} nodes", currentPath.size());

                if (stuckTimer >= 60) {
                    consecutiveRecomputes++;
                    if (consecutiveRecomputes >= 2) {
                        if (debug) LOG.info("[CPVP-Move] Stuck too long, clearing path");
                        currentPath.clear();
                        consecutiveRecomputes = 0;
                    }
                } else {
                    consecutiveRecomputes = 0;
                }
                stuckTimer = 0;
            } else if (debug) {
                LOG.info("[CPVP-Move] Cannot recompute path: playerPos is null");
            }
        }

        followPath();
    }

    /**
     * Generates movement by feeding the current path to the PathFollower.
     * The PathFollower handles tick-by-tick movement via PlayerMoveEvent injection
     * (Phobot-style), replacing the old key-pressing approach.
     */
    public void followPath() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;

        if (currentPath.isEmpty()) {
            if (debug) LOG.info("[CPVP-Move] followPath: no path available");
            pathFollower.stop();
            return;
        }

        // Start the PathFollower if it's not already running
        if (!pathFollower.isActive()) {
            pathFollower.startFollowing(new ArrayList<>(currentPath));
            if (debug) LOG.info("[CPVP-Move] followPath: started PathFollower with {} waypoints", currentPath.size());
        }

        // PathFollower handles the actual movement via onTick() and onPlayerMove()
        stuckTimer++;
    }

    /**
     * Centers the player in the current hole position.
     * Nudges the player toward the block center.
     */
    public void centerInHole() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;

        BlockPos pos = mc.player.getBlockPos();
        double centerX = pos.getX() + 0.5;
        double centerZ = pos.getZ() + 0.5;
        double dx = centerX - mc.player.getX();
        double dz = centerZ - mc.player.getZ();

        if (dx * dx + dz * dz > 0.01) {
            mc.player.setVelocity(dx * 0.5, mc.player.getVelocity().y, dz * 0.5);
        }

        // Stop forward movement when centering
        mc.options.forwardKey.setPressed(false);
        mc.options.sprintKey.setPressed(false);
    }

    /**
     * Scans for holes around the player if the cache is invalid.
     */
    private void scanHolesIfNeeded(BlockPos playerPos, World world, int searchRadius) {
        holeScanTickCounter++;

        if (isHoleScanCacheValid(holeScanTickCounter, lastScanPos, playerPos)) {
            return;
        }

        // Perform hole scan
        cachedHoles.clear();
        for (int x = -searchRadius; x <= searchRadius; x++) {
            for (int z = -searchRadius; z <= searchRadius; z++) {
                for (int y = -1; y <= 1; y++) {
                    BlockPos checkPos = playerPos.add(x, y, z);
                    HoleType type = classifyHoleAt(checkPos, world);
                    if (type != null) {
                        cachedHoles.add(new Hole(checkPos, type));
                    }
                }
            }
        }

        if (debug) LOG.info("[CPVP-Move] Hole scan at {}: found {} holes (radius={})",
            playerPos, cachedHoles.size(), searchRadius);

        holeScanTickCounter = 0;
        lastScanPos = playerPos;
    }

    /**
     * Classifies a hole at a specific world position by checking the 5 surrounding blocks.
     * Returns null if the position is not a valid hole.
     */
    private static HoleType classifyHoleAt(BlockPos pos, World world) {
        // Foot and head must be non-solid
        BlockState foot = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        if (foot.isSolidBlock(world, pos) || head.isSolidBlock(world, pos.up())) {
            return null;
        }

        // Check 5 surrounding blocks: N, S, E, W, DOWN
        BlockPos[] surroundPositions = {
            pos.north(), pos.south(), pos.east(), pos.west(), pos.down()
        };

        boolean[] unbreakable = new boolean[5];
        boolean[] blastResistant = new boolean[5];

        for (int i = 0; i < 5; i++) {
            BlockState state = world.getBlockState(surroundPositions[i]);
            float hardness = state.getHardness(world, surroundPositions[i]);
            float resistance = state.getBlock().getBlastResistance();
            boolean isCollidable = !state.getCollisionShape(world, surroundPositions[i]).isEmpty();

            unbreakable[i] = isCollidable && hardness < 0;
            blastResistant[i] = resistance >= 600 && hardness >= 0;
        }

        return classifyHole(unbreakable, blastResistant);
    }

    /**
     * Finds the nearest hole to the player from the candidate list (for RETREATING).
     */
    private static Hole findNearestHole(List<Hole> candidates, BlockPos playerPos) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }

        Hole nearest = null;
        double nearestDist = Double.MAX_VALUE;

        for (Hole hole : candidates) {
            double dist = distance(hole.pos(), playerPos);
            if (dist < nearestDist) {
                nearest = hole;
                nearestDist = dist;
            }
        }

        return nearest;
    }

    /**
     * Gets the player's current block position.
     */
    private BlockPos getPlayerBlockPos(World world) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) {
            if (debug) LOG.info("[CPVP-Move] getPlayerBlockPos: mc.player is null");
            return null;
        }
        return mc.player.getBlockPos();
    }

    // =========================================================================
    // UTILITY METHODS
    // =========================================================================

    /**
     * Euclidean distance between two BlockPos.
     */
    private static double distance(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Resets the movement engine state. Called on bot activation/deactivation.
     */
    public void reset() {
        currentPath.clear();
        currentPathIndex = 0;
        destinationPos = null;
        stuckTimer = 0;
        consecutiveRecomputes = 0;
        cachedHoles.clear();
        holeScanTickCounter = 0;
        lastScanPos = null;
        pathFollower.stop();
        scaffoldEscape.reset();
    }
}
