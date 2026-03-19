package com.tmbu.addon.modules.cpvp.movement;

import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Detects when the bot is stuck in a hole too deep to jump out of,
 * and scaffolds (pillars) upward by placing blocks under the player's feet.
 *
 * Detection: the player has been stuck for N ticks AND the next path waypoint
 * is 2+ blocks above the player AND the A* can't find a way out.
 *
 * Action: each tick, jump and place a block below feet until the player
 * reaches a Y level where normal pathing can resume.
 *
 * Uses obsidian first (blast-resistant, good for PvP), falls back to
 * cobblestone/netherrack/any solid block.
 */
public class ScaffoldEscape {
    private static final Logger LOG = LoggerFactory.getLogger(ScaffoldEscape.class);

    /** Ticks the player must be stuck before scaffold kicks in. */
    private static final int STUCK_THRESHOLD = 20;
    /** Minimum Y difference between player and target to consider it a deep hole. */
    private static final int MIN_DEPTH = 2;
    /** Maximum blocks to pillar before giving up. */
    private static final int MAX_PILLAR_HEIGHT = 6;
    /** Rotation priority for block placement. */
    private static final int ROTATION_PRIORITY = 100;

    private boolean active;
    private boolean debug;
    private int stuckTicks;
    private int blocksPlaced;
    private int targetY;

    public ScaffoldEscape() {
        reset();
    }

    public void reset() {
        active = false;
        stuckTicks = 0;
        blocksPlaced = 0;
        targetY = 0;
    }

    public boolean isActive() {
        return active;
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
    }

    /**
     * Called each tick. Checks if the player is stuck in a deep hole and needs
     * to scaffold out. If scaffolding is active, performs the jump+place action.
     *
     * @param player       the local player
     * @param world        the world
     * @param path         the current A* path (may be empty)
     * @param pathFollower the path follower (to check if it gave up)
     * @return true if scaffold escape is actively handling movement this tick
     */
    public boolean tick(ClientPlayerEntity player, World world, List<BlockPos> path, PathFollower pathFollower) {
        if (player == null || world == null) return false;

        if (active) {
            return performScaffold(player, world);
        }

        // Detection: check if we should start scaffolding
        if (pathFollower.isActive()) {
            // PathFollower is still running, not stuck yet
            stuckTicks = 0;
            return false;
        }

        // PathFollower is not active — either finished or gave up
        if (path == null || path.isEmpty()) {
            stuckTicks = 0;
            return false;
        }

        // Check if the path target is significantly above us
        int depthBelow = getDepthBelowPath(player, path);
        if (depthBelow < MIN_DEPTH) {
            stuckTicks = 0;
            return false;
        }

        // Check if we're actually stuck (surrounded, can't move horizontally)
        if (!isTrappedInHole(player, world)) {
            stuckTicks = 0;
            return false;
        }

        stuckTicks++;
        if (stuckTicks >= STUCK_THRESHOLD) {
            // Start scaffolding
            active = true;
            blocksPlaced = 0;
            targetY = player.getBlockPos().getY() + depthBelow;
            if (debug) LOG.info("[ScaffoldEscape] Starting scaffold escape, depth={}, targetY={}", depthBelow, targetY);
            return performScaffold(player, world);
        }

        return false;
    }

    /**
     * Performs one tick of scaffold escape: jump + place block below feet.
     * Uses apex-window placement timing, precise foot position, and horizontal stabilization.
     *
     * @return true if scaffold is still active
     */
    private boolean performScaffold(ClientPlayerEntity player, World world) {
        // Check if we've reached the target Y or placed too many blocks
        if (player.getBlockPos().getY() >= targetY || blocksPlaced >= MAX_PILLAR_HEIGHT) {
            if (debug) LOG.info("[ScaffoldEscape] Scaffold complete, placed {} blocks, playerY={}, targetY={}",
                blocksPlaced, player.getBlockPos().getY(), targetY);
            reset();
            return false;
        }

        // Find a placeable block in hotbar
        FindItemResult block = findScaffoldBlock();
        if (!block.found()) {
            if (debug) LOG.info("[ScaffoldEscape] No scaffold blocks in hotbar, aborting");
            reset();
            return false;
        }

        // Kill horizontal drift — keep the player centered on the pillar
        player.setVelocity(0, player.getVelocity().y, 0);

        // Jump if on ground
        if (player.isOnGround()) {
            player.jump();
        }

        // Place block near jump apex for reliable timing.
        // Apex window: airborne, Y velocity positive but decelerating (0 < yVel < 0.2)
        double yVel = player.getVelocity().y;
        if (!player.isOnGround() && yVel > 0 && yVel < 0.2) {
            // Use precise foot position instead of getBlockPos().down() which floors incorrectly mid-jump
            BlockPos belowFeet = BlockPos.ofFloored(player.getX(), player.getY() - 0.2, player.getZ());
            if (BlockUtils.canPlace(belowFeet, true)) {
                if (BlockUtils.place(belowFeet, block, true, ROTATION_PRIORITY, true, true)) {
                    blocksPlaced++;
                    if (debug) LOG.info("[ScaffoldEscape] Placed block #{} at {}", blocksPlaced, belowFeet);
                }
            }
        }

        return true;
    }

    // =========================================================================
    // Pure testable static methods
    // =========================================================================

    /**
     * Computes how many blocks below the path the player currently is.
     * Checks the first few waypoints and returns the max Y difference.
     *
     * @param player the player
     * @param path   the current path
     * @return depth below path (0 if player is at or above path level)
     */
    public static int getDepthBelowPath(ClientPlayerEntity player, List<BlockPos> path) {
        if (path == null || path.isEmpty()) return 0;

        int playerY = player.getBlockPos().getY();
        int maxPathY = playerY;

        // Check first few waypoints to determine path level
        int checkCount = Math.min(path.size(), 5);
        for (int i = 0; i < checkCount; i++) {
            int wpY = path.get(i).getY();
            if (wpY > maxPathY) {
                maxPathY = wpY;
            }
        }

        return Math.max(0, maxPathY - playerY);
    }

    /**
     * Checks if the player is trapped in a hole — surrounded on all 4 sides
     * by solid blocks at foot level, making horizontal movement impossible.
     *
     * @param player the player
     * @param world  the world
     * @return true if the player is trapped
     */
    public static boolean isTrappedInHole(ClientPlayerEntity player, World world) {
        BlockPos feet = player.getBlockPos();
        int solidSides = 0;

        // Check all 4 cardinal directions at foot level
        if (world.getBlockState(feet.north()).isSolidBlock(world, feet.north())) solidSides++;
        if (world.getBlockState(feet.south()).isSolidBlock(world, feet.south())) solidSides++;
        if (world.getBlockState(feet.east()).isSolidBlock(world, feet.east())) solidSides++;
        if (world.getBlockState(feet.west()).isSolidBlock(world, feet.west())) solidSides++;

        // Trapped if 3+ sides are blocked (could be in a corner or full surround)
        return solidSides >= 3;
    }

    /**
     * Determines if scaffold escape should be attempted based on conditions.
     * Pure function for testing.
     *
     * @param stuckTicks       ticks the player has been stuck
     * @param depthBelowPath   how far below the path the player is
     * @param isTrapped        whether the player is surrounded by walls
     * @param hasBlocks        whether scaffold blocks are available
     * @return true if scaffold escape should activate
     */
    public static boolean shouldScaffold(int stuckTicks, int depthBelowPath, boolean isTrapped, boolean hasBlocks) {
        return stuckTicks >= STUCK_THRESHOLD
            && depthBelowPath >= MIN_DEPTH
            && isTrapped
            && hasBlocks;
    }

    // =========================================================================
    // Private helpers
    // =========================================================================

    /**
     * Finds a suitable block for scaffolding in the hotbar.
     * Prefers obsidian, then falls back to other solid blocks.
     */
    private static FindItemResult findScaffoldBlock() {
        // Try obsidian first (blast-resistant, ideal for PvP)
        FindItemResult obsidian = InvUtils.findInHotbar(Blocks.OBSIDIAN.asItem());
        if (obsidian.found()) return obsidian;

        // Try other common blocks
        FindItemResult cobble = InvUtils.findInHotbar(Blocks.COBBLESTONE.asItem());
        if (cobble.found()) return cobble;

        FindItemResult netherrack = InvUtils.findInHotbar(Blocks.NETHERRACK.asItem());
        if (netherrack.found()) return netherrack;

        // Try any solid block in hotbar
        return InvUtils.findInHotbar(itemStack -> {
            if (itemStack.isEmpty()) return false;
            if (!(itemStack.getItem() instanceof BlockItem blockItem)) return false;
            Block block = blockItem.getBlock();
            // Check blast resistance as a proxy for "solid enough" without needing world context
            return block.getBlastResistance() >= 2.0f;
        });
    }
}
