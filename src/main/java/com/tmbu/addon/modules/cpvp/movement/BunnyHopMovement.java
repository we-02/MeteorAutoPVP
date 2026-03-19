package com.tmbu.addon.modules.cpvp.movement;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.Vec3d;

/**
 * NCP-style bunny hop speed calculation, adapted from Phobot's BunnyHop and
 * Meteor's Strafe mode. Computes per-tick movement deltas using staged speed
 * with jump boosting and friction modeling.
 *
 * Stage 0: reset/init
 * Stage 1: pre-jump speed set
 * Stage 2: jump tick — applies Y boost and speed multiplier
 * Stage 3: post-jump friction slope
 * Stage 4+: friction decay
 */
public class BunnyHopMovement {
    public static final double BASE_SPEED = 0.2873;
    public static final double BUNNY_FRICTION = 0.01;
    public static final double BUNNY_SLOPE = 0.66;
    public static final double BUNNY_DIV_FRICTION = 159.0;
    public static final double JUMP_Y = 0.4;
    public static final double GRAVITY = 0.08;
    public static final double DRAG = 0.98;

    /**
     * Computes the base movement speed accounting for potion effects.
     */
    public static double getBaseSpeed(ClientPlayerEntity player) {
        double speed = BASE_SPEED;
        if (player.hasStatusEffect(StatusEffects.SPEED)) {
            int amp = player.getStatusEffect(StatusEffects.SPEED).getAmplifier();
            speed *= 1.0 + 0.2 * (amp + 1);
        }
        if (player.hasStatusEffect(StatusEffects.SLOWNESS)) {
            int amp = player.getStatusEffect(StatusEffects.SLOWNESS).getAmplifier();
            speed /= 1.0 + 0.2 * (amp + 1);
        }
        return speed;
    }

    /**
     * Returns true if the player is in a state where movement hacks should not be applied.
     */
    public static boolean shouldNotUseMovementHacks(ClientPlayerEntity player) {
        return player.fallDistance > 5.0f
            || player.isTouchingWater()
            || player.isInLava()
            || player.isClimbing()
            || player.isGliding();
    }

    /**
     * Computes the next movement state using bunny hop logic.
     *
     * @param player    the local player
     * @param previous  the previous movement state
     * @param direction normalized horizontal direction vector (x, yDelta, z)
     * @return the new movement state with computed delta
     */
    public static MovementState computeBunnyHop(ClientPlayerEntity player, MovementState previous, double dirX, double dirZ, double yDelta) {
        MovementState state = previous.copy();
        state.reset = false;

        if (shouldNotUseMovementHacks(player)) {
            state.reset();
            return state;
        }

        double speed = state.speed;
        double ySpeed = yDelta;
        double baseSpeed = getBaseSpeed(player);

        if (state.stage == 1) {
            speed = 1.35 * baseSpeed - BUNNY_FRICTION;
        } else if (state.stage == 2 && player.isOnGround()) {
            ySpeed = JUMP_Y;
            speed = speed * (state.boost ? 1.6835 : 1.395);
            state.boost = !state.boost;
        } else if (state.stage == 3) {
            speed = state.distance - (BUNNY_SLOPE * (state.distance - baseSpeed));
        } else {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (player.isOnGround() || (mc.world != null && player.verticalCollision)) {
                state.stage = 1;
            }
            speed = state.distance - state.distance / BUNNY_DIV_FRICTION;
        }

        speed = Math.max(speed, baseSpeed);
        state.delta = new Vec3d(speed * dirX, ySpeed, speed * dirZ);
        state.speed = speed;
        state.stage += 1;
        return state;
    }

    /**
     * Computes a simple strafe movement (no bunny hop, just base speed).
     */
    public static MovementState computeStrafe(ClientPlayerEntity player, MovementState previous, double dirX, double dirZ, double yDelta) {
        MovementState state = previous.copy();
        state.reset = false;

        if (shouldNotUseMovementHacks(player)) {
            state.reset();
            return state;
        }

        double baseSpeed = getBaseSpeed(player);
        state.speed = baseSpeed;
        state.delta = new Vec3d(baseSpeed * dirX, yDelta, baseSpeed * dirZ);
        state.stage = 0;
        return state;
    }

}
