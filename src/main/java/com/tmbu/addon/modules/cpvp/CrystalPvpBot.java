package com.tmbu.addon.modules.cpvp;

import com.tmbu.addon.CpvpAddon;
import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.*;
import meteordevelopment.meteorclient.systems.modules.movement.Anchor;
import meteordevelopment.meteorclient.systems.modules.player.SpeedMine;
import meteordevelopment.meteorclient.systems.modules.world.PacketMine;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.List;

public class CrystalPvpBot extends Module {

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTargeting = settings.createGroup("Targeting");
    private final SettingGroup sgMovement = settings.createGroup("Movement");
    private final SettingGroup sgOrchestration = settings.createGroup("Orchestration");
    private final SettingGroup sgPause = settings.createGroup("Pause");
    private final SettingGroup sgRender = settings.createGroup("Render");
    private final SettingGroup sgDebug = settings.createGroup("Debug");

    // General
    public final Setting<Double> retreatHealth = sgGeneral.add(new DoubleSetting.Builder()
        .name("retreat-health").description("Health threshold below which the bot retreats.")
        .defaultValue(6.0).range(1, 20).build());

    // Targeting
    public final Setting<Double> targetRange = sgTargeting.add(new DoubleSetting.Builder()
        .name("target-range").description("How far to scan for enemy players.")
        .defaultValue(12.0).range(0, 20).build());
    public final Setting<TargetSelector.Priority> targetPriority = sgTargeting.add(
        new EnumSetting.Builder<TargetSelector.Priority>()
        .name("target-priority").description("How to prioritize targets.")
        .defaultValue(TargetSelector.Priority.Closest).build());
    public final Setting<Boolean> ignoreNakeds = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-nakeds").description("Exclude players with no equipped armor.")
        .defaultValue(false).build());
    public final Setting<Integer> targetLockTime = sgTargeting.add(new IntSetting.Builder()
        .name("target-lock-time").description("Ticks to lock onto a target before allowing a switch.")
        .defaultValue(40).range(0, 100).build());

    // Movement
    public final Setting<Double> engageRange = sgMovement.add(new DoubleSetting.Builder()
        .name("engage-range").description("Distance at which the bot considers itself close enough.")
        .defaultValue(6.0).range(1, 10).build());
    public final Setting<Integer> holeSearchRadius = sgMovement.add(new IntSetting.Builder()
        .name("hole-search-radius").description("How far to scan for holes.")
        .defaultValue(5).range(1, 8).build());
    public final Setting<Boolean> autoMove = sgMovement.add(new BoolSetting.Builder()
        .name("auto-move").description("Enable or disable automated movement.")
        .defaultValue(true).build());
    public final Setting<Boolean> useAnchor = sgMovement.add(new BoolSetting.Builder()
        .name("use-anchor").description("Enable Anchor module for automatic hole-snap behavior.")
        .defaultValue(true).build());
    public final Setting<Boolean> scaffoldEscape = sgMovement.add(new BoolSetting.Builder()
        .name("scaffold-escape").description("Pillar out of deep holes by placing blocks under feet.")
        .defaultValue(true).build());

    // Orchestration
    public final Setting<Boolean> useCrystalAura = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-crystal-aura").description("Allow the bot to enable CrystalAura.")
        .defaultValue(true).build());
    public final Setting<Boolean> useOffhand = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-offhand").description("Allow the bot to enable Offhand.")
        .defaultValue(true).build());
    public final Setting<Boolean> useSurround = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-surround").description("Allow the bot to enable Surround.")
        .defaultValue(true).build());
    public final Setting<Boolean> useAutoCity = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-auto-city").description("Allow the bot to enable AutoCity when target is surrounded.")
        .defaultValue(true).build());
    public final Setting<Boolean> useHoleFiller = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-hole-filler").description("Allow the bot to enable HoleFiller in combat.")
        .defaultValue(false).build());

    public final Setting<Boolean> useSpeedMine = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-speed-mine").description("Allow the bot to enable SpeedMine during city operations.")
        .defaultValue(true).build());
    public final Setting<Boolean> usePacketMine = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-packet-mine").description("Allow the bot to enable PacketMine during city operations.")
        .defaultValue(true).build());
    public final Setting<Boolean> useAutoTrap = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-auto-trap").description("Allow the bot to enable AutoTrap when target is close.")
        .defaultValue(false).build());
    public final Setting<Boolean> useSelfTrap = sgOrchestration.add(new BoolSetting.Builder()
        .name("use-self-trap").description("Allow the bot to enable SelfTrap when in a hole.")
        .defaultValue(false).build());

    // Pause
    public final Setting<Boolean> pauseOnUse = sgPause.add(new BoolSetting.Builder()
        .name("pause-on-use").description("Pause the bot when using an item.")
        .defaultValue(true).build());
    public final Setting<Boolean> pauseOnMine = sgPause.add(new BoolSetting.Builder()
        .name("pause-on-mine").description("Pause the bot when mining a block.")
        .defaultValue(true).build());
    public final Setting<Boolean> pauseOnLag = sgPause.add(new BoolSetting.Builder()
        .name("pause-on-lag").description("Pause the bot when server TPS drops below 10.")
        .defaultValue(true).build());
    public final Setting<List<Module>> pauseModules = sgPause.add(new ModuleListSetting.Builder()
        .name("pause-modules").description("Modules that pause the bot when active.").build());
    // Render
    public final Setting<Boolean> renderPath = sgRender.add(new BoolSetting.Builder()
        .name("render-path").description("Render the bot's planned path in the world.")
        .defaultValue(true).build());
    public final Setting<SettingColor> pathColor = sgRender.add(new ColorSetting.Builder()
        .name("path-color").description("Color of path line segments.")
        .defaultValue(new SettingColor(0, 255, 255)).build());
    public final Setting<SettingColor> destinationColor = sgRender.add(new ColorSetting.Builder()
        .name("destination-color").description("Color of the destination highlight box.")
        .defaultValue(new SettingColor(0, 255, 0, 128)).build());
    // Debug
    public final Setting<Boolean> debug = sgDebug.add(new BoolSetting.Builder()
        .name("debug").description("Print debug logs for pathfinding and movement to chat.")
        .defaultValue(false).build());

    // Subsystem instances
    public final StateMachine stateMachine = new StateMachine();
    public final TargetSelector targetSelector = new TargetSelector();
    public final MovementEngine movementEngine = new MovementEngine();
    public final ModuleOrchestrator orchestrator = new ModuleOrchestrator();
    public final PathRenderer pathRenderer = new PathRenderer();

    public CrystalPvpBot() {
        super(CpvpAddon.CATEGORY, "crystal-pvp-bot",
            "Automated crystal PVP bot that orchestrates combat modules.");
    }
    // Getters for HUD and external access
    public CombatState getState() { return stateMachine.getState(); }
    public Object getTarget() { return targetSelector.getCurrentTarget(); }
    public List<BlockPos> getPath() { return movementEngine.currentPath; }
    public BlockPos getDestination() { return movementEngine.destinationPos; }
    public boolean isBotEnabledCrystalAura() { return orchestrator.botEnabledCrystalAura; }
    public boolean isBotEnabledAutoCity() { return orchestrator.botEnabledAutoCity; }
    public boolean isBotEnabledOffhand() { return orchestrator.botEnabledOffhand; }
    public boolean isBotEnabledSurround() { return orchestrator.botEnabledSurround; }
    public boolean isBotEnabledHoleFiller() { return orchestrator.botEnabledHoleFiller; }
    public boolean isBotEnabledSpeedMine() { return orchestrator.botEnabledSpeedMine; }
    public boolean isBotEnabledPacketMine() { return orchestrator.botEnabledPacketMine; }
    public boolean isBotEnabledAutoTrap() { return orchestrator.botEnabledAutoTrap; }
    public boolean isBotEnabledSelfTrap() { return orchestrator.botEnabledSelfTrap; }
    public boolean isBotEnabledAnchor() { return orchestrator.botEnabledAnchor; }

    // =========================================================================
    // LIFECYCLE METHODS
    // =========================================================================

    @Override
    public void onActivate() {
        stateMachine.setState(CombatState.IDLE);
        targetSelector.setCurrentTarget(null);
        targetSelector.setLockTicksRemaining(0);
        movementEngine.reset();
    }

    @Override
    public void onDeactivate() {
        orchestrator.disableAllBotModules(
            Modules.get().get(CrystalAura.class),
            Modules.get().get(AutoCity.class),
            Modules.get().get(Offhand.class),
            Modules.get().get(Surround.class),
            Modules.get().get(HoleFiller.class),
            Modules.get().get(SpeedMine.class),
            Modules.get().get(PacketMine.class),
            Modules.get().get(AutoTrap.class),
            Modules.get().get(SelfTrap.class),
            Modules.get().get(Anchor.class)
        );
        stateMachine.setState(CombatState.IDLE);
    }

    // =========================================================================
    // EVENT HANDLERS
    // =========================================================================

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;

        // Check pause conditions
        boolean isUsing = mc.player.isUsingItem();
        boolean isMining = mc.interactionManager != null && mc.interactionManager.isBreakingBlock();
        double tps = TickRate.INSTANCE.getTickRate();
        boolean pauseModulesActive = pauseModules.get().stream().anyMatch(Module::isActive);
        if (MovementEngine.shouldPause(pauseOnUse.get(), pauseOnMine.get(), pauseOnLag.get(),
            isUsing, isMining, tps, pauseModulesActive)) return;

        // Build target info list from world players
        List<TargetSelector.TargetInfo> playerInfos = new ArrayList<>();
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player) continue;
            double dist = mc.player.distanceTo(player);
            double health = player.getHealth() + player.getAbsorptionAmount();
            boolean hasArmor = !player.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD).isEmpty()
                || !player.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST).isEmpty()
                || !player.getEquippedStack(net.minecraft.entity.EquipmentSlot.LEGS).isEmpty()
                || !player.getEquippedStack(net.minecraft.entity.EquipmentSlot.FEET).isEmpty();
            boolean alive = player.isAlive();
            playerInfos.add(new TargetSelector.TargetInfo(player.getName().getString(), dist, health, hasArmor, alive));
        }

        // Check if current target is still valid
        boolean isCurrentValid = false;
        if (targetSelector.getCurrentTarget() != null) {
            TargetSelector.TargetInfo current = (TargetSelector.TargetInfo) targetSelector.getCurrentTarget();
            PlayerEntity currentEntity = findPlayerByName(current.name());
            isCurrentValid = currentEntity != null && currentEntity.isAlive()
                && mc.player.distanceTo(currentEntity) <= targetRange.get();
        }

        // Run target selector
        TargetSelector.TargetInfo target = targetSelector.findTarget(
            playerInfos, targetRange.get(), ignoreNakeds.get(),
            info -> {
                PlayerEntity p = findPlayerByName(info.name());
                return p != null && !Friends.get().shouldAttack(p);
            },
            info -> {
                PlayerEntity p = findPlayerByName(info.name());
                if (p == null) return true;
                GameMode gm = EntityUtils.getGameMode(p);
                return gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR;
            },
            targetPriority.get(), targetLockTime.get(), isCurrentValid
        );

        // Evaluate state machine
        boolean hasTarget = target != null;
        double distance = 0;
        PlayerEntity targetEntity = null;
        if (hasTarget) {
            targetEntity = findPlayerByName(target.name());
            distance = targetEntity != null ? mc.player.distanceTo(targetEntity) : 0;
        }
        boolean inHole = PlayerUtils.isInHole(true);
        double health = PlayerUtils.getTotalHealth();

        CombatState newState = stateMachine.evaluateState(hasTarget, distance, inHole, health,
            retreatHealth.get(), engageRange.get(), stateMachine.getState());

        if (debug.get() && newState != stateMachine.getState()) {
            CpvpAddon.LOG.info("[CPVP] State: {} -> {} | target={} dist={} inHole={} hp={}",
                stateMachine.getState(), newState,
                target != null ? target.name() : "none",
                String.format("%.1f", distance), inHole, String.format("%.1f", health));
        }
        stateMachine.setState(newState);

        // Check if target is surrounded
        boolean targetSurrounded = false;
        if (targetEntity != null) {
            BlockPos targetFeet = targetEntity.getBlockPos();
            double[] blastResistances = new double[]{
                mc.world.getBlockState(targetFeet.north()).getBlock().getBlastResistance(),
                mc.world.getBlockState(targetFeet.south()).getBlock().getBlastResistance(),
                mc.world.getBlockState(targetFeet.east()).getBlock().getBlastResistance(),
                mc.world.getBlockState(targetFeet.west()).getBlock().getBlastResistance()
            };
            targetSurrounded = TargetSelector.isTargetSurrounded(blastResistances);
        }

        // Apply orchestration
        ModuleOrchestrator.OrchestrationSettings orchSettings = new ModuleOrchestrator.OrchestrationSettings(
            useCrystalAura.get(), useOffhand.get(), useSurround.get(), useAutoCity.get(),
            useHoleFiller.get(), useSpeedMine.get(), usePacketMine.get(), useAutoTrap.get(),
            useSelfTrap.get(), useAnchor.get()
        );
        orchestrator.applyOrchestration(newState, orchSettings, targetSurrounded, distance, inHole,
            Modules.get().get(CrystalAura.class),
            Modules.get().get(AutoCity.class),
            Modules.get().get(Offhand.class),
            Modules.get().get(Surround.class),
            Modules.get().get(HoleFiller.class),
            Modules.get().get(SpeedMine.class),
            Modules.get().get(PacketMine.class),
            Modules.get().get(AutoTrap.class),
            Modules.get().get(SelfTrap.class),
            Modules.get().get(Anchor.class)
        );

        // Tick the PathFollower (updates distance tracking, advances waypoints, stuck detection)
        movementEngine.pathFollower.onTick();

        // Handle movement
        movementEngine.setDebug(debug.get());
        movementEngine.setScaffoldEnabled(scaffoldEscape.get());
        movementEngine.handleMovement(newState, targetEntity, mc.world,
            autoMove.get(), holeSearchRadius.get(), engageRange.get());
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        pathRenderer.render(event, movementEngine.currentPath, movementEngine.destinationPos,
            pathColor.get(), destinationColor.get(), renderPath.get());
    }

    /**
     * Handles PlayerMoveEvent to inject computed movement deltas.
     * This is the core of the Phobot-style movement system — instead of pressing
     * forward/sprint keys, we directly override the movement vector each tick.
     */
    @EventHandler
    private void onPlayerMove(PlayerMoveEvent event) {
        if (event.type != MovementType.SELF) return;
        if (mc.player == null || !autoMove.get()) return;
        movementEngine.pathFollower.onPlayerMove(event);
    }

    /**
     * Detects server position corrections (lagbacks) and resets movement state.
     * Like Phobot's LagbackEvent handler — prevents the bot from fighting the server.
     */
    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (event.packet instanceof PlayerPositionLookS2CPacket) {
            movementEngine.pathFollower.onLagback();
        }
    }

    // =========================================================================
    // HELPER METHODS
    // =========================================================================

    /**
     * Finds a PlayerEntity in the world by their name.
     */
    private PlayerEntity findPlayerByName(String name) {
        if (mc.world == null || name == null) return null;
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player.getName().getString().equals(name)) return player;
        }
        return null;
    }
}
