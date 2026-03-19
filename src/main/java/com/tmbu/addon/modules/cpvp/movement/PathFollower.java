package com.tmbu.addon.modules.cpvp.movement;

import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.mixininterface.IVec3d;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.speed.Speed;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Phobot-style path follower that overrides player movement via PlayerMoveEvent.
 *
 * Two-phase approach:
 * 1. A* finds a block-level path (List&lt;BlockPos&gt;) — done externally
 * 2. This class follows that path tick-by-tick using bunny hop or strafe movement,
 *    injecting computed deltas into the PlayerMoveEvent.
 *
 * Each tick:
 * - Determines the furthest reachable waypoint on the path
 * - Computes a direction vector toward it
 * - Applies bunny hop or strafe speed to produce a movement delta
 * - Overrides the PlayerMoveEvent with that delta
 *
 * Handles lagback detection, stuck detection, and Speed module awareness.
 */
public class PathFollower {
    private static final Logger LOG = LoggerFactory.getLogger(PathFollower.class);
    private static final int LAGBACK_COOLDOWN_TICKS = 5;
    private static final int MAX_LAGBACKS = 4;
    private static final int LAGBACK_RESET_TICKS = 100; // ~5 seconds
    private static final double WAYPOINT_REACH_DIST_SQ = 0.5 * 0.5;
    private static final double STUCK_THRESHOLD_SQ = 0.01;
    private static final int STUCK_TIMEOUT_TICKS = 40;

    // Path state
    private List<BlockPos> path;
    private int currentIndex;
    private boolean active;
    private boolean debug;

    // Movement state for bunny hop staging
    private MovementState movementState;

    // Lagback tracking
    private int lagbackCooldown;
    private int lagbackCount;
    private int ticksSinceLastLagback;

    // Stuck detection
    private Vec3d lastPosition;
    private int stuckTicks;

    // Distance tracking for bunny hop
    private double lastX, lastZ;

    public PathFollower() {
        this.movementState = new MovementState();
        this.active = false;
    }

    /**
     * Starts following a new path.
     */
    public void startFollowing(List<BlockPos> newPath) {
        if (newPath == null || newPath.isEmpty()) {
            active = false;
            return;
        }
        // Single-node path means we're already at the destination
        if (newPath.size() == 1) {
            active = false;
            return;
        }
        this.path = newPath;
        this.currentIndex = 0;
        this.active = true;
        this.movementState = new MovementState();
        this.lagbackCooldown = 0;
        this.lagbackCount = 0;
        this.ticksSinceLastLagback = LAGBACK_RESET_TICKS;
        this.stuckTicks = 0;
        this.lastPosition = null;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) {
            lastX = mc.player.getX();
            lastZ = mc.player.getZ();
        }
    }

    /**
     * Stops following the current path and resets state.
     */
    public void stop() {
        active = false;
        path = null;
        currentIndex = 0;
        movementState = new MovementState();
        // Release movement keys in case we were in Speed-module-active mode
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options != null) {
            mc.options.forwardKey.setPressed(false);
            mc.options.sprintKey.setPressed(false);
        }
    }

    public boolean isActive() {
        return active;
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
    }

    /**
     * Called on TickEvent.Pre to update distance tracking and advance waypoints.
     * Must be called BEFORE onPlayerMove.
     */
    public void onTick() {
        if (!active) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity player = mc.player;
        if (player == null) {
            stop();
            return;
        }

        // Update distance traveled (for bunny hop friction calculations)
        double dx = player.getX() - lastX;
        double dz = player.getZ() - lastZ;
        movementState.distance = Math.sqrt(dx * dx + dz * dz);
        lastX = player.getX();
        lastZ = player.getZ();

        // Lagback cooldown
        if (lagbackCooldown > 0) lagbackCooldown--;
        ticksSinceLastLagback++;
        if (ticksSinceLastLagback > LAGBACK_RESET_TICKS) {
            lagbackCount = 0;
        }

        // Advance through waypoints the player has already reached
        advanceWaypoints(player);

        // Stuck detection
        Vec3d currentPos = new Vec3d(player.getX(), player.getY(), player.getZ());
        if (lastPosition != null) {
            double dxS = currentPos.x - lastPosition.x;
            double dyS = currentPos.y - lastPosition.y;
            double dzS = currentPos.z - lastPosition.z;
            if (dxS * dxS + dyS * dyS + dzS * dzS < STUCK_THRESHOLD_SQ) {
                stuckTicks++;
                if (stuckTicks > STUCK_TIMEOUT_TICKS) {
                    if (debug) LOG.info("[PathFollower] Stuck for {} ticks, stopping", stuckTicks);
                    stop();
                    return;
                }
            } else {
                stuckTicks = 0;
            }
        }
        lastPosition = currentPos;

        // Check if path is complete
        if (currentIndex >= path.size()) {
            if (debug) LOG.info("[PathFollower] Path complete");
            stop();
        }
    }

    /**
     * Called on PlayerMoveEvent to override movement with computed deltas.
     * This is where the actual movement injection happens, similar to Phobot's MoveEvent listener.
     */
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!active || event.type != MovementType.SELF) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity player = mc.player;
        if (player == null || path == null || currentIndex >= path.size()) return;

        // Don't move during lagback cooldown
        if (lagbackCooldown > 0) return;

        // Find the furthest reachable waypoint to target (like Phobot iterating backwards)
        int targetIndex = findTargetWaypoint(player);
        if (targetIndex < 0) return;

        BlockPos target = path.get(targetIndex);
        Vec3d targetCenter = Vec3d.ofBottomCenter(target);

        // Compute horizontal direction toward target
        double dirX = targetCenter.x - player.getX();
        double dirZ = targetCenter.z - player.getZ();
        double horizontalDist = Math.sqrt(dirX * dirX + dirZ * dirZ);

        if (horizontalDist < 0.001) return;

        // Normalize direction
        dirX /= horizontalDist;
        dirZ /= horizontalDist;

        // Set player yaw toward target for proper visual rotation
        float targetYaw = (float) Math.toDegrees(Math.atan2(-dirX, dirZ));
        player.setYaw(targetYaw);
        player.headYaw = targetYaw;
        player.bodyYaw = targetYaw;

        // If Meteor's Speed module is active, let it handle velocity.
        // We just set the yaw (above) and simulate forward input so Speed uses our direction.
        if (isSpeedModuleActive()) {
            mc.options.forwardKey.setPressed(true);
            mc.options.sprintKey.setPressed(true);
            // Handle Y movement: jump if target is above
            if (target.getY() > player.getBlockPos().getY() && player.isOnGround()) {
                ((IVec3d) event.movement).meteor$setY(BunnyHopMovement.JUMP_Y);
            }
            return;
        }

        // Speed module is off — we handle movement ourselves via bunny hop / strafe
        mc.options.forwardKey.setPressed(false);
        mc.options.sprintKey.setPressed(false);

        // Handle Y movement: jump if target is above, gravity otherwise
        double yDelta = event.movement.y;
        if (target.getY() > player.getBlockPos().getY() && player.isOnGround()) {
            yDelta = BunnyHopMovement.JUMP_Y;
        }

        // Compute movement delta using bunny hop or strafe
        MovementState newState;
        boolean useStrafe = shouldUseStrafe(player, targetIndex);

        if (useStrafe) {
            newState = BunnyHopMovement.computeStrafe(player, movementState, dirX, dirZ, yDelta);
        } else {
            newState = BunnyHopMovement.computeBunnyHop(player, movementState, dirX, dirZ, yDelta);
        }

        movementState = newState;

        if (newState.reset) {
            // Movement hacks can't be applied (water, lava, etc.) — let vanilla handle it
            return;
        }

        // Override the movement event (like Phobot's event.setVec)
        ((IVec3d) event.movement).meteor$set(newState.delta.x, newState.delta.y, newState.delta.z);
    }

    /**
     * Called when a lagback (server position correction) is detected.
     * Resets movement state and applies cooldown, like Phobot's LagbackEvent handler.
     */
    public void onLagback() {
        if (!active) return;
        lagbackCooldown = LAGBACK_COOLDOWN_TICKS;
        lagbackCount++;
        ticksSinceLastLagback = 0;
        movementState.reset();

        if (lagbackCount > MAX_LAGBACKS) {
            if (debug) LOG.info("[PathFollower] Too many lagbacks ({}), stopping", lagbackCount);
            stop();
        } else if (debug) {
            LOG.info("[PathFollower] Lagback #{}, cooling down for {} ticks", lagbackCount, LAGBACK_COOLDOWN_TICKS);
        }
    }

    // =========================================================================
    // Internal helpers
    // =========================================================================

    /**
     * Advances currentIndex past waypoints the player has already reached.
     */
    private void advanceWaypoints(ClientPlayerEntity player) {
        while (currentIndex < path.size()) {
            BlockPos wp = path.get(currentIndex);
            Vec3d wpCenter = Vec3d.ofBottomCenter(wp);
            double adx = player.getX() - wpCenter.x;
            double ady = player.getY() - wpCenter.y;
            double adz = player.getZ() - wpCenter.z;
            double distSq = adx * adx + ady * ady + adz * adz;
            if (distSq < WAYPOINT_REACH_DIST_SQ) {
                currentIndex++;
                if (debug) LOG.info("[PathFollower] Reached waypoint {}/{}", currentIndex, path.size());
            } else {
                break;
            }
        }
    }

    /**
     * Finds the furthest waypoint on the path that we should target.
     * Like Phobot, we try to look ahead to skip intermediate waypoints
     * when the player can move in a straight line toward a further one.
     * For simplicity, we look up to 4 waypoints ahead.
     */
    private int findTargetWaypoint(ClientPlayerEntity player) {
        if (path == null || currentIndex >= path.size()) return -1;

        int maxLookahead = Math.min(currentIndex + 4, path.size() - 1);

        // Try furthest first (like Phobot iterating backwards from goal)
        for (int i = maxLookahead; i >= currentIndex; i--) {
            BlockPos wp = path.get(i);
            // Check if we can target this waypoint (no large Y gap that would require intermediate steps)
            int yDiff = Math.abs(wp.getY() - player.getBlockPos().getY());
            if (yDiff <= 1) {
                return i;
            }
        }

        return currentIndex;
    }

    /**
     * Determines whether to use strafe (walking) instead of bunny hop.
     * Uses strafe when close to goal or during lagback recovery.
     */
    private boolean shouldUseStrafe(ClientPlayerEntity player, int targetIndex) {
        // Strafe when close to the final destination
        if (path != null && targetIndex >= path.size() - 2) {
            BlockPos goal = path.get(path.size() - 1);
            Vec3d goalCenter = Vec3d.ofBottomCenter(goal);
            double gdx = player.getX() - goalCenter.x;
            double gdz = player.getZ() - goalCenter.z;
            double gdy = player.getY() - goalCenter.y;
            double distSq = gdx * gdx + gdy * gdy + gdz * gdz;
            if (distSq < 6.25) { // 2.5^2, same threshold as Phobot
                return true;
            }
        }
        // Strafe after recent lagback
        return ticksSinceLastLagback < 20;
    }

    /**
     * Checks if Meteor's Speed module is currently active.
     */
    private boolean isSpeedModuleActive() {
        try {
            Speed speedModule = Modules.get().get(Speed.class);
            return speedModule != null && speedModule.isActive();
        } catch (Exception e) {
            return false;
        }
    }
}
