package io.github.y15173334444.csc_aviation.bearing;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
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
import io.github.y15173334444.csc_aviation.PlotChunks;
import io.github.y15173334444.csc_aviation.block.BearingPlateBlock;
import io.github.y15173334444.csc_aviation.block.BearingPlateBlockEntity;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlock;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import io.github.y15173334444.csc_aviation.rotor.RotorKinematics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.joml.Vector3d;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** 一对一的物理薄片。只保存身份，方块、载荷、运动由 Sable 保存。
 *  One physical plate per bearing. Sable owns the live blocks, cargo and motion. */
@EventBusSubscriber(modid = Aviation.MOD_ID)
public final class BearingAssembly {
    private static final String BODY = "BearingBody";
    private static final String KEY = "csc_aviation:bearing_binding";
    private static final Set<BearingAssembly> LIVE = Collections.newSetFromMap(new WeakHashMap<>());
    private final PhysicsBearingBlockEntity hub;
    private final BearingJoint joint = new BearingJoint();
    private UUID id;
    private UUID binding;

    public BearingAssembly(PhysicsBearingBlockEntity hub) { this.hub = hub; }
    public UUID bindingId() { return binding; }
    public boolean connected() { return joint.connected(); }
    public float angle() { return joint.angle(); }
    public float rpm() { return joint.rpm(); }

    public void save(CompoundTag tag) {
        if (id != null && binding != null) {
            tag.putUUID(BODY, id);
            tag.putUUID(KEY, binding);
        }
    }

    public void load(CompoundTag tag) {
        joint.close();
        id = tag.hasUUID(BODY) ? tag.getUUID(BODY) : null;
        binding = tag.hasUUID(KEY) ? tag.getUUID(KEY) : null;
    }

    public void onLoad() {
        if (hub.getLevel() instanceof ServerLevel) LIVE.add(this);
    }

    public void unload() {
        if (LIVE.remove(this)) joint.close();
    }

    private boolean matches(ServerSubLevel body) {
        return body.getUniqueId().equals(id) && matchesKey(body, binding);
    }

    static boolean matchesKey(ServerSubLevel body, UUID binding) {
        var data = body.getUserDataTag();
        return binding != null && data != null && data.hasUUID(KEY) && binding.equals(data.getUUID(KEY));
    }

    public ServerSubLevel child() {
        if (id == null || !(hub.getLevel() instanceof ServerLevel level)) return null;
        var container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(id) instanceof ServerSubLevel plate)
            || plate.isRemoved() || !matches(plate)) return null;
        return plate;
    }

    public BlockPos platePos() {
        var plate = child();
        return plate == null ? null : plate.getPlot().getCenterBlock();
    }

    private ServerSubLevel parent() {
        return SableCompanion.INSTANCE.getContaining(hub.getLevel(), hub.getBlockPos()) instanceof ServerSubLevel sub
            ? sub : null;
    }

    public Iterable<SubLevel> dependencies() {
        var plate = child();
        return plate == null || plate == parent() ? List.of() : List.of(plate);
    }

    private static ServerSubLevel atRoot(ServerLevel level, BlockPos pos) {
        var containing = SableCompanion.INSTANCE.getContaining(level, pos);
        return containing instanceof ServerSubLevel sub && pos.equals(sub.getPlot().getCenterBlock()) ? sub : null;
    }

    public static boolean bound(ServerLevel level, BlockPos pos) {
        var sub = atRoot(level, pos);
        return sub != null && sub.getUserDataTag() != null && sub.getUserDataTag().contains(KEY);
    }

    // 地块坐标可复用。包括移除最后一块的回调在内，必须核对双方保存的配对键。
    // Plot addresses are reusable. Even removal of the last block must match the paired identity.
    public static PhysicsBearingBlockEntity owner(ServerLevel level, BlockPos pos) {
        var sub = atRoot(level, pos);
        if (sub == null) return null;
        PhysicsBearingBlockEntity result = null;
        for (var assembly : List.copyOf(LIVE)) {
            var host = assembly.hub;
            if (host.getLevel() != level || host.isRemoved() || !assembly.matches(sub)
                || !level.hasChunkAt(host.getBlockPos()) || level.getBlockEntity(host.getBlockPos()) != host) continue;
            if (result != null) return null;
            result = host;
        }
        return result;
    }

    public void tick() {
        if (!(hub.getLevel() instanceof ServerLevel level) || hub.isRemoved()) return;
        var parent = parent();
        if (parent != null && parent.isRemoved()) return;
        // 暂时卸载时必须等原地块，不能再造一片。 / Never replace an unloaded plate.
        if (id == null && binding == null) create(level, parent);
        var plate = child();
        if (plate == null || plate == parent) return;
        var root = plate.getPlot().getCenterBlock();
        if (level.hasChunkAt(root) && level.getBlockEntity(root) instanceof BearingPlateBlockEntity block)
            block.follow(parent);
    }

    private void create(ServerLevel level, ServerSubLevel parent) {
        var container = SubLevelContainer.getContainer(level);
        if (container == null) return;
        var local = JOMLConversion.atCenterOf(hub.getBlockPos());
        Pose3d pose = new Pose3d();
        if (parent == null) pose.position().set(local);
        else {
            parent.logicalPose().transformPosition(local, pose.position());
            pose.orientation().set(parent.logicalPose().orientation());
        }
        var center = new Vector3d(pose.position());
        if (!center.isFinite() || !pose.orientation().isFinite()
            || !(container.allocateNewSubLevel(pose) instanceof ServerSubLevel plate)) return;
        boolean committed = false;
        try {
            var plot = plate.getPlot();
            if (!PlotChunks.prepare(level, plot, BlockPos.ZERO, new Vec3i(1, 1, 1))) return;
            var state = Aviation.BEARING_PLATE.get().defaultBlockState().setValue(BearingPlateBlock.FACING,
                hub.getBlockState().getValue(PhysicsBearingBlock.FACING));
            if (!plot.getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, state,
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)) return;
            plot.updateBoundingBox();
            var mass = plate.getMassTracker();
            if (mass.isInvalid() || mass.getCenterOfMass() == null) return;
            // 仅新建时定位一次并继承机身运动。此后完全交给约束求解。
            // Initialize once with the carrier's motion. Never teleport a running joint.
            var poseNow = plate.logicalPose();
            var com = RotorKinematics.centerOfMass(center, JOMLConversion.atCenterOf(plot.getCenterBlock()),
                mass.getCenterOfMass(), poseNow.scale(), poseNow.orientation());
            var handle = RigidBodyHandle.of(plate);
            if (!com.isFinite() || handle == null || !handle.isValid()) return;
            poseNow.rotationPoint().set(mass.getCenterOfMass());
            handle.teleport(com, poseNow.orientation());
            if (parent != null) {
                var carrier = container.physicsSystem().getPhysicsHandle(parent);
                var spin = carrier.getAngularVelocity(new Vector3d());
                var velocity = spin.cross(com.sub(parent.logicalPose().position(), new Vector3d()), new Vector3d())
                    .add(carrier.getLinearVelocity(new Vector3d()));
                handle.addLinearAndAngularVelocity(velocity, spin);
            }
            plate.updateLastPose();
            plate.updateBoundingBox();
            var data = plate.getUserDataTag();
            if (data == null) data = new CompoundTag();
            binding = UUID.randomUUID();
            data.putUUID(KEY, binding);
            plate.setUserDataTag(data);
            id = plate.getUniqueId();
            committed = true;
            LIVE.add(this);
            hub.setChanged();
        } finally {
            if (!committed && container.getSubLevel(plate.getUniqueId()) == plate)
                container.removeSubLevel(plate, SubLevelRemovalReason.REMOVED);
        }
    }

    public boolean canDetach() {
        if (id == null) return true;
        if (!(hub.getLevel() instanceof ServerLevel level)) return false;
        var plate = child();
        return plate != null && parent() != plate && level.hasChunkAt(plate.getPlot().getCenterBlock());
    }

    /** 只移除薄片。载荷和方块实体原地保留，继承释放瞬间的动量。
     *  Remove just the plate. The payload stays in the same moving plot. */
    public boolean detach() {
        if (id == null) return true;
        if (!(hub.getLevel() instanceof ServerLevel level)) return false;
        var container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(id) instanceof ServerSubLevel plate)
            || !matches(plate) || parent() == plate) return false;
        joint.close();
        if (!releasePlate(level, plate, binding)) return false;
        unbind();
        return true;
    }

    public void ownerRemoved(ServerLevel level) {
        if (!detach() && id != null && binding != null) {
            BearingReleases.get(level).defer(id, binding);
            joint.close();
        }
    }

    static boolean releasePlate(ServerLevel level, ServerSubLevel plate, UUID binding) {
        BlockPos root = plate.getPlot().getCenterBlock();
        if (!plate.isRemoved() && !level.hasChunkAt(root)) return false;
        var data = plate.getUserDataTag();
        data.remove(KEY);
        if (!plate.isRemoved() && level.getBlockState(root).is(Aviation.BEARING_PLATE.get())
            && !level.setBlock(root, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS)) {
            data.putUUID(KEY, binding);
            return false;
        }
        return true;
    }

    private void unbind() {
        id = binding = null;
        hub.setChanged();
    }

    @SubscribeEvent
    public static void beforePhysics(ForgeSablePrePhysicsTickEvent event) {
        var system = event.getPhysicsSystem();
        for (var link : List.copyOf(LIVE)) {
            if (link.hub.getLevel() != system.getLevel() || link.hub.isRemoved()) continue;
            var parent = link.parent();
            var plate = link.child();
            if (plate == null || plate == parent || parent != null && parent.isRemoved()
                || plate.getMassTracker().isInvalid() || parent != null && parent.getMassTracker().isInvalid()) {
                link.joint.close();
                continue;
            }
            link.joint.drive(system.getPipeline(), link.hub, parent, plate, event.getTimeStep());
        }
    }

    @SubscribeEvent
    public static void afterPhysics(ForgeSablePostPhysicsTickEvent event) {
        var system = event.getPhysicsSystem();
        for (var link : List.copyOf(LIVE))
            if (link.hub.getLevel() == system.getLevel() && !link.hub.isRemoved())
                link.joint.sample(system.getPipeline());
    }

    @SubscribeEvent
    public static void ready(ForgeSableSubLevelContainerReadyEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        event.getContainer().addObserver(new SubLevelObserver() {
            private BearingReleases releases;

            @Override public void tick(SubLevelContainer container) {
                if (releases == null) releases = BearingReleases.get(level);
                releases.finish(level, container);
            }

            @Override public void onSubLevelRemoved(SubLevel body, SubLevelRemovalReason reason) {
                if (!(body instanceof ServerSubLevel sub)) return;
                for (var link : List.copyOf(LIVE)) {
                    if (link.hub.getLevel() != level) continue;
                    if (link.joint.touches(sub)) link.joint.forget();
                    if (reason == SubLevelRemovalReason.REMOVED && link.matches(sub)) link.unbind();
                }
            }
        });
    }

    @SubscribeEvent
    public static void shutdown(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        for (var link : List.copyOf(LIVE)) {
            if (link.hub.getLevel() != level) continue;
            link.joint.forget();
            LIVE.remove(link);
        }
    }
}
