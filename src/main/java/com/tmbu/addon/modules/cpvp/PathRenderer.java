package com.tmbu.addon.modules.cpvp;

import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * Renders the A* path as colored line segments and the destination as a highlighted box.
 */
public class PathRenderer {

    /**
     * Renders the current path as connected line segments and the destination as a box.
     *
     * @param event            the Render3DEvent providing the renderer
     * @param path             the list of BlockPos waypoints to draw
     * @param destination      the destination BlockPos to highlight
     * @param pathColor        color for path line segments
     * @param destinationColor color for the destination box
     * @param enabled          whether rendering is enabled
     */
    public void render(Render3DEvent event, List<BlockPos> path, BlockPos destination,
                       Color pathColor, Color destinationColor, boolean enabled) {
        if (!enabled) return;
        if (path == null || path.isEmpty()) return;

        // Draw line segments between consecutive waypoints
        for (int i = 0; i < path.size() - 1; i++) {
            double[] from = computeRenderCoords(path.get(i));
            double[] to = computeRenderCoords(path.get(i + 1));
            event.renderer.line(from[0], from[1], from[2], to[0], to[1], to[2], pathColor);
        }

        // Draw destination box
        if (destination != null) {
            event.renderer.box(destination, destinationColor, pathColor, ShapeMode.Both, 0);
        }
    }

    /**
     * Computes render coordinates for a waypoint: block center with slight Y offset.
     *
     * @param waypoint the block position
     * @return double array {x+0.5, y+0.1, z+0.5}
     */
    public static double[] computeRenderCoords(BlockPos waypoint) {
        return new double[]{
            waypoint.getX() + 0.5,
            waypoint.getY() + 0.1,
            waypoint.getZ() + 0.5
        };
    }
}
