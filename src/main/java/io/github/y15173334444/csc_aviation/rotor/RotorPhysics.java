package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePostPhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.neoforge.event.ForgeSableSubLevelContainerReadyEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.block.RotorMount;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3d;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/** 服务端只跟踪已加载的核心。 / Track only live server hubs, never schematic previews. */
@EventBusSubscriber(modid = Aviation.MOD_ID)
public final class RotorPhysics {
    private static final Set<CyclicRotorBlockEntity> HUBS = Collections.newSetFromMap(new WeakHashMap<>());
    // 客户端只用同步的薄片地址处理中键取物，不能参与服务端配对或结算。
    // Client anchors only identify the pick-block item. Server ownership always requires a binding.
    private static final Set<CyclicRotorBlockEntity> CLIENT_COAXIAL = Collections.newSetFromMap(new WeakHashMap<>());

    private RotorPhysics() {}

    public static void register(CyclicRotorBlockEntity hub) {
        if (hub.getLevel() instanceof ServerLevel) HUBS.add(hub);
        else if (hub.isCoaxial() && hub.getLevel() != null && hub.getLevel().isClientSide) CLIENT_COAXIAL.add(hub);
    }

    public static boolean isClientCoaxialPlate(LevelReader level, BlockPos pos) {
        if (!level.isClientSide()) return false;
        for (var hub : CLIENT_COAXIAL) {
            if (hub.getLevel() != level || hub.isRemoved()) continue;
            for (var base : hub.bases().bases())
                if (base.assembled && pos.equals(base.renderRoot())) return true;
        }
        return false;
    }

    /** 只在玩家操作或拆除时查找，不能仅凭会被复用的地块地址认领。
     *  Resolve on interaction only. A reused plot address alone never authorizes a break. */
    public record PlateLink(CyclicRotorBlockEntity hub, BladeBase base, ServerSubLevel blade) {}

    public static PlateLink plateOwner(ServerLevel level, BlockPos pos) {
        return plateOwner(level, pos, false);
    }

    public static PlateLink plateOwner(ServerLevel level, BlockPos pos, boolean removingPlate) {
        var sub = SableCompanion.INSTANCE.getContaining(level, pos);
        if (!(sub instanceof ServerSubLevel blade) || !removingPlate && blade.isRemoved()
            || !pos.equals(blade.getPlot().getCenterBlock())) return null;
        PlateLink link = null;
        for (var hub : List.copyOf(HUBS)) {
            if (hub.getLevel() != level || hub.isRemoved() || !level.hasChunkAt(hub.getBlockPos())
                || level.getBlockEntity(hub.getBlockPos()) != hub) continue;
            for (var base : hub.bases().bases()) {
                if (base.binding == null || !blade.getUniqueId().equals(base.subLevelId)
                    || RotorBaseManager.resolveBinding(level, base, removingPlate) != blade) continue;
                if (link != null) return null;
                link = new PlateLink(hub, base, blade);
            }
        }
        return link;
    }

    public static void unregister(CyclicRotorBlockEntity hub) {
        if (hub.getLevel() instanceof ServerLevel) {
            HUBS.remove(hub);
            hub.bases().bases().forEach(BladeBase::releaseContacts);
        } else if (hub.getLevel() != null && hub.getLevel().isClientSide) CLIENT_COAXIAL.remove(hub);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (var hub : List.copyOf(HUBS)) {
            if (hub.getLevel() != level) continue;
            hub.bases().bases().forEach(BladeBase::forgetContacts);
            HUBS.remove(hub);
        }
    }

    @SubscribeEvent
    public static void onReady(ForgeSableSubLevelContainerReadyEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        event.getContainer().addObserver(new SubLevelObserver() {
            @Override
            public void onSubLevelRemoved(SubLevel sub, SubLevelRemovalReason reason) {
                // 暂时卸载不能清除 UUID。 / A missing or unloaded body is not a destroyed blade.
                for (var hub : List.copyOf(HUBS)) {
                    if (hub.getLevel() != level) continue;
                    for (var base : hub.bases().bases()) base.onBodyRemoved(sub.getUniqueId());
                    if (reason == SubLevelRemovalReason.REMOVED && !hub.isRemoved()
                        && hub.bases().onDestroyed(sub.getUniqueId())) hub.layoutChanged();
                }
            }
        });
    }

    /** 同机多旋翼先按相同来流求和，再给机身施加一次冲量。
     *  Sample every hub against the same carrier motion before applying one combined impulse. */
    @SubscribeEvent
    public static void beforePhysics(ForgeSablePrePhysicsTickEvent event) {
        var system = event.getPhysicsSystem();
        ServerLevel level = system.getLevel();
        if (HUBS.isEmpty() || level == null) return;
        var carriers = new IdentityHashMap<ServerSubLevel, RotorAerodynamics>();
        for (var hub : List.copyOf(HUBS)) {
            if (hub.getLevel() != level || hub.isRemoved()) continue;
            var parent = SableCompanion.INSTANCE.getContaining(level, hub.getBlockPos());
            if (!(parent instanceof ServerSubLevel ship) || ship.isRemoved()) {
                hub.bases().bases().forEach(BladeBase::releaseContacts);
                continue;
            }
            if (!RotorAerodynamics.usable(ship.getMassTracker())) continue;
            carriers.computeIfAbsent(ship, key -> new RotorAerodynamics(key, system.getPhysicsHandle(key)))
                .collect(hub, event.getTimeStep(), system.getPipeline());
        }
        carriers.values().forEach(RotorAerodynamics::apply);
    }

    /** Sable 积分后取母体新姿态，每子步只推进一次。 / Follow the integrated parent exactly once. */
    @SubscribeEvent
    public static void afterPhysics(ForgeSablePostPhysicsTickEvent event) {
        ServerLevel level = event.getPhysicsSystem().getLevel();
        if (HUBS.isEmpty() || level == null) return;
        for (var hub : List.copyOf(HUBS)) {
            if (hub.getLevel() != level || hub.isRemoved()) continue;
            hub.advanceRotor(event.getTimeStep());
            boolean changed = false;
            for (var base : hub.bases().bases()) {
                if (!base.assembled) continue;
                ServerSubLevel child = RotorBaseManager.resolve(level, base);
                // 延后加载或地块重分配时重发一次定位。 / Refresh late or reassigned plots once.
                var anchor = child == null ? null : child.getPlot().getCenterBlock();
                if (!Objects.equals(anchor, base.renderRoot)) {
                    base.renderRoot = anchor;
                    changed = true;
                }
                if (child != null) place(hub, base, child);
            }
            if (changed) hub.settingsChanged();
        }
    }

    static Vector3d axis(CyclicRotorBlockEntity hub) {
        return JOMLConversion.atLowerCornerOf(RotorMount.outward(hub.getBlockState()).getNormal());
    }

    static Vector3d center(CyclicRotorBlockEntity hub) {
        return center(hub, 0);
    }

    /** 各层轴心在核心所在地块中的位置。 / Disk center in the hub's plot coordinates. */
    public static Vector3d center(CyclicRotorBlockEntity hub, int layer) {
        return JOMLConversion.atCenterOf(hub.getBlockPos()).fma(hub.diskDistanceFromInput(layer) - .5, axis(hub));
    }

    // 差动时两层转角不再互为相反数。 / Differential RPM lets the two phases drift independently.
    static double phase(CyclicRotorBlockEntity hub, BladeBase base) {
        return hub.rotorAngleRadians(base.layer) + base.mountAngle;
    }

    /** 由支撑面的几何中心定位，不能把整个格子的中心当作薄片中心。
     *  Anchor to the plate's midplane, offset from the block center along local +X. */
    public static Vector3d plateCenter(BlockPos root) {
        return JOMLConversion.atCenterOf(root).add(CyclicPitchMath.PLATE_OFFSET, 0, 0);
    }

    public static Pose3d initialPose(CyclicRotorBlockEntity hub, BladeBase base) {
        var parent = SableCompanion.INSTANCE.getContaining(hub.getLevel(), hub.getBlockPos());
        double phase = phase(hub, base);
        var mount = RotorMount.rotation(hub.getBlockState());
        double radius = CyclicPitchMath.mountRadius(hub.baseCount());
        // 方位角与变距始终以箭头为前，再将整个桨盘变换到母体和世界。
        // Sample azimuth and pitch in the arrow frame, then map the disk into the carrier and world.
        var local = center(hub, base.layer).add(RotorKinematics.radial(phase, radius).rotate(mount));
        var result = new Pose3d();
        if (parent == null) result.position().set(local);
        else {
            parent.logicalPose().transformPosition(local, result.position());
            result.orientation().set(parent.logicalPose().orientation());
        }
        var frame = result.orientation().mul(mount);
        result.orientation().set(RotorKinematics.orientation(frame, phase, hub.control(base.layer).pitchAt(phase)));
        return result;
    }

    public static boolean place(CyclicRotorBlockEntity hub, BladeBase base, ServerSubLevel child) {
        if (child.isRemoved() || child.getMassTracker().isInvalid()
            || child.getMassTracker().getCenterOfMass() == null
            || child == SableCompanion.INSTANCE.getContaining(hub.getLevel(), hub.getBlockPos())) return false;
        RigidBodyHandle handle = RigidBodyHandle.of(child);
        if (handle == null || !handle.isValid()) return false;
        var root = initialPose(hub, base);
        var com = child.getMassTracker().getCenterOfMass();
        Vector3d world = RotorKinematics.centerOfMass(root.position(),
            plateCenter(child.getPlot().getCenterBlock()), com,
            child.logicalPose().scale(), root.orientation());
        if (!world.isFinite() || !root.orientation().isFinite()) return false;
        child.logicalPose().rotationPoint().set(com);
        handle.teleport(world, root.orientation());
        // 帆面速度在积分前解析求出。清掉独立刚体漂移，避免重复积分和重复施力。
        // Use analytic motion before integration. Cancel child drift to avoid integrating the same motion twice.
        var linear = handle.getLinearVelocity(new Vector3d());
        var spin = handle.getAngularVelocity(new Vector3d());
        if (linear.isFinite() && spin.isFinite())
            handle.addLinearAndAngularVelocity(linear.negate(), spin.negate());
        return true;
    }
}
