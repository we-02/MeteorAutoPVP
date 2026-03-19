package com.tmbu.addon.modules.cpvp.movement;

import net.minecraft.util.math.Vec3d;

/**
 * Tracks the speed-hack state across ticks, modeled after Phobot's Movement.State.
 * Holds the current speed, distance traveled, delta vector, bunny hop stage, and boost flag.
 */
public class MovementState {
    public double speed;
    public double distance;
    public Vec3d delta;
    public int stage;
    public boolean boost;
    public boolean reset;

    public MovementState() {
        this(0.0, 0.0, Vec3d.ZERO, 0, false, false);
    }

    public MovementState(double speed, double distance, Vec3d delta, int stage, boolean boost, boolean reset) {
        this.speed = speed;
        this.distance = distance;
        this.delta = delta;
        this.stage = stage;
        this.boost = boost;
        this.reset = reset;
    }

    public void reset() {
        this.speed = 0.0;
        this.stage = 0;
        this.distance = 0.0;
        this.delta = Vec3d.ZERO;
        this.boost = false;
        this.reset = true;
    }

    public MovementState copy() {
        return new MovementState(speed, distance, delta, stage, boost, reset);
    }
}
