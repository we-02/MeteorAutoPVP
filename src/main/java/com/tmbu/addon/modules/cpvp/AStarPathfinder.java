package com.tmbu.addon.modules.cpvp;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.*;
import java.util.function.Predicate;

/**
 * Grid-based A* pathfinder with corner-clipping prevention and iteration limit.
 * Uses a Predicate&lt;BlockPos&gt; for walkability so the core algorithm is testable
 * without a Minecraft World instance.
 *
 * Requirements: 3.5, 3.6, 3.7, 3.8, 3.9, 3.10
 */
public class AStarPathfinder {

    public static final double CARDINAL_COST = 1.0;
    public static final double DIAGONAL_COST = 1.414;
    public static final int DEFAULT_MAX_ITERATIONS = 200;

    /**
     * Internal node for A* search.
     */
    static class PathNode implements Comparable<PathNode> {
        final BlockPos pos;
        PathNode parent;
        double gCost;
        double hCost;
        double fCost;

        PathNode(BlockPos pos, PathNode parent, double gCost, double hCost) {
            this.pos = pos;
            this.parent = parent;
            this.gCost = gCost;
            this.hCost = hCost;
            this.fCost = gCost + hCost;
        }

        @Override
        public int compareTo(PathNode other) {
            return Double.compare(this.fCost, other.fCost);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PathNode other)) return false;
            return pos.equals(other.pos);
        }

        @Override
        public int hashCode() {
            return pos.hashCode();
        }
    }

    // Cardinal direction offsets: N, S, E, W
    private static final int[][] CARDINAL_OFFSETS = {
        {0, 0, -1},  // North (Z-)
        {0, 0, 1},   // South (Z+)
        {1, 0, 0},   // East  (X+)
        {-1, 0, 0}   // West  (X-)
    };

    // Diagonal direction offsets with their required cardinal indices:
    // {dx, dz, cardinalIndex1, cardinalIndex2}
    // NE = N(0) + E(2), NW = N(0) + W(3), SE = S(1) + E(2), SW = S(1) + W(3)
    private static final int[][] DIAGONAL_OFFSETS = {
        {1, -1, 0, 2},   // NE: requires N and E
        {-1, -1, 0, 3},  // NW: requires N and W
        {1, 1, 1, 2},    // SE: requires S and E
        {-1, 1, 1, 3}    // SW: requires S and W
    };

    /**
     * Computes an A* path from start to goal on a 3D block grid.
     * Uses the provided walkability predicate so tests can supply their own grid
     * without needing a Minecraft World.
     *
     * @param start              starting position
     * @param goal               goal position
     * @param maxIterations      maximum node expansions before returning partial path
     * @param walkabilityChecker predicate returning true if a BlockPos is walkable
     * @return ordered list of BlockPos from start to goal (or best partial path), empty if no path
     */
    public List<BlockPos> computePath(BlockPos start, BlockPos goal, int maxIterations,
                                      Predicate<BlockPos> walkabilityChecker) {
        if (start.equals(goal)) {
            return List.of(start);
        }

        PriorityQueue<PathNode> openSet = new PriorityQueue<>();
        Map<BlockPos, PathNode> openMap = new HashMap<>();
        Set<BlockPos> closedSet = new HashSet<>();

        double startH = euclideanDistance(start, goal);
        PathNode startNode = new PathNode(start, null, 0, startH);
        openSet.add(startNode);
        openMap.put(start, startNode);

        PathNode bestPartialNode = startNode; // track node closest to goal (lowest hCost)
        int iterations = 0;

        while (!openSet.isEmpty() && iterations < maxIterations) {
            PathNode current = openSet.poll();
            openMap.remove(current.pos);
            iterations++;

            // Goal reached
            if (current.pos.equals(goal)) {
                return reconstructPath(current);
            }

            closedSet.add(current.pos);

            // Track best partial (lowest hCost = closest to goal)
            if (current.hCost < bestPartialNode.hCost) {
                bestPartialNode = current;
            }

            // Expand neighbors
            List<BlockPos> neighbors = getNeighbors(current.pos, walkabilityChecker);
            for (BlockPos neighborPos : neighbors) {
                if (closedSet.contains(neighborPos)) {
                    continue;
                }

                double moveCost = computeMoveCost(current.pos, neighborPos);
                double tentativeG = current.gCost + moveCost;
                double h = euclideanDistance(neighborPos, goal);

                PathNode existing = openMap.get(neighborPos);
                if (existing != null) {
                    // Already in open set — update if better path found
                    if (tentativeG < existing.gCost) {
                        openSet.remove(existing);
                        existing.gCost = tentativeG;
                        existing.fCost = tentativeG + existing.hCost;
                        existing.parent = current;
                        openSet.add(existing);
                    }
                } else {
                    PathNode neighborNode = new PathNode(neighborPos, current, tentativeG, h);
                    openSet.add(neighborNode);
                    openMap.put(neighborPos, neighborNode);
                }
            }
        }

        // Iteration limit reached or no path — return best partial path
        if (bestPartialNode.parent != null || bestPartialNode.pos.equals(start)) {
            return reconstructPath(bestPartialNode);
        }
        return List.of();
    }

    /**
     * Returns walkable neighbor positions including:
     * - 4 cardinal directions at same Y
     * - 4 diagonal directions at same Y (with corner-clipping prevention)
     * - ±1 vertical transitions for cardinal directions (step up / step down)
     *
     * Diagonal corner-clipping prevention: to move NE, both N and E must be walkable.
     *
     * @param pos                the current position
     * @param walkabilityChecker predicate returning true if a BlockPos is walkable
     * @return list of walkable neighbor positions
     */
    public List<BlockPos> getNeighbors(BlockPos pos, Predicate<BlockPos> walkabilityChecker) {
        List<BlockPos> neighbors = new ArrayList<>();
        boolean[] cardinalWalkable = new boolean[4];

        // Cardinal directions at same Y level
        for (int i = 0; i < CARDINAL_OFFSETS.length; i++) {
            int dx = CARDINAL_OFFSETS[i][0];
            int dz = CARDINAL_OFFSETS[i][2];
            BlockPos neighbor = pos.add(dx, 0, dz);
            if (walkabilityChecker.test(neighbor)) {
                cardinalWalkable[i] = true;
                neighbors.add(neighbor);
            }

            // Step up (+1 Y): check if the block one level up in that direction is walkable
            BlockPos stepUp = pos.add(dx, 1, dz);
            if (walkabilityChecker.test(stepUp)) {
                neighbors.add(stepUp);
            }

            // Step down (-1 Y): check if the block one level down in that direction is walkable
            BlockPos stepDown = pos.add(dx, -1, dz);
            if (walkabilityChecker.test(stepDown)) {
                neighbors.add(stepDown);
            }
        }

        // Diagonal directions at same Y level with corner-clipping prevention
        for (int[] diag : DIAGONAL_OFFSETS) {
            int dx = diag[0];
            int dz = diag[1];
            int card1 = diag[2];
            int card2 = diag[3];

            // Both adjacent cardinal directions must be walkable to prevent corner clipping
            if (cardinalWalkable[card1] && cardinalWalkable[card2]) {
                BlockPos neighbor = pos.add(dx, 0, dz);
                if (walkabilityChecker.test(neighbor)) {
                    neighbors.add(neighbor);
                }
            }
        }

        return neighbors;
    }

    /**
     * Checks if a block position is walkable in the Minecraft world.
     * Walkable means: foot and head blocks are non-solid, block below is solid.
     * For runtime use with a real World instance.
     *
     * @param pos   the foot-level position to check
     * @param world the Minecraft world
     * @return true if the position is walkable
     */
    public static boolean isWalkable(BlockPos pos, World world) {
        BlockState foot = world.getBlockState(pos);
        BlockState head = world.getBlockState(pos.up());
        BlockState below = world.getBlockState(pos.down());

        boolean footClear = !foot.isSolidBlock(world, pos);
        boolean headClear = !head.isSolidBlock(world, pos.up());
        boolean groundSolid = below.isSolidBlock(world, pos.down());

        return footClear && headClear && groundSolid && !isHazard(pos, world);
    }

    /**
     * Checks if a block position is hazardous.
     * Hazards: lava at foot, fire at foot, or no solid block within 3 blocks below.
     * For runtime use with a real World instance.
     *
     * @param pos   the foot-level position to check
     * @param world the Minecraft world
     * @return true if the position is hazardous
     */
    public static boolean isHazard(BlockPos pos, World world) {
        BlockState foot = world.getBlockState(pos);

        // Lava or fire at foot level
        if (foot.isOf(Blocks.LAVA) || foot.isOf(Blocks.FIRE) || foot.isOf(Blocks.SOUL_FIRE)) {
            return true;
        }

        // No solid block within 3 blocks below
        for (int dy = 1; dy <= 3; dy++) {
            BlockPos checkPos = pos.down(dy);
            if (world.getBlockState(checkPos).isSolidBlock(world, checkPos)) {
                return false; // Found solid ground within 3 below
            }
        }
        return true; // No solid ground within 3 below — hazardous fall
    }

    // --- Private helpers ---

    /**
     * Euclidean distance heuristic between two BlockPos.
     */
    private static double euclideanDistance(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Computes the movement cost between two adjacent positions.
     * Cardinal (same Y or ±1 Y) = CARDINAL_COST, diagonal = DIAGONAL_COST.
     */
    private static double computeMoveCost(BlockPos from, BlockPos to) {
        int dx = Math.abs(from.getX() - to.getX());
        int dz = Math.abs(from.getZ() - to.getZ());
        if (dx + dz == 2) {
            // Diagonal move (dx=1, dz=1)
            return DIAGONAL_COST;
        }
        return CARDINAL_COST;
    }

    /**
     * Reconstructs the path from goal node back to start by following parent pointers.
     */
    private static List<BlockPos> reconstructPath(PathNode node) {
        List<BlockPos> path = new ArrayList<>();
        PathNode current = node;
        while (current != null) {
            path.add(current.pos);
            current = current.parent;
        }
        Collections.reverse(path);
        return path;
    }
}
