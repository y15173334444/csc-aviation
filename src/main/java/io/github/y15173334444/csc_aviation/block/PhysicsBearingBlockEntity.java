package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.api.HostGraphBehavior;
import io.github.y15173334444.create_schematic_compute.api.HostGraphHandle;
import io.github.y15173334444.create_schematic_compute.api.HostGraphs;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.bearing.BearingAssembly;
import io.github.y15173334444.csc_aviation.bearing.BearingControl;
import io.github.y15173334444.csc_aviation.bearing.BearingDrive;
import io.github.y15173334444.csc_aviation.node.BearingNodes;
import io.github.y15173334444.csc_aviation.rotor.RotorDrive;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 轴承只从背面取动力。指令由服务端图提供，角度与转速由关节实测。
 *  Rear-powered bearing. The server graph commands the joint and reads back its actual motion. */
public final class PhysicsBearingBlockEntity extends KineticBlockEntity implements BlockEntitySubLevelActor {
    public static final double CONTROL_RANGE_SQUARED = 64.0 * 64.0;
    private static final String REMOTE = "RemoteControl";
    private final BearingAssembly assembly = new BearingAssembly(this);
    private final BearingDrive drive = new BearingDrive();
    private final HostGraphHandle graph;
    private boolean remoteEnabled;
    private long panelRevision;
    private boolean sendingUpdate;
    private boolean settingsDirty = true;
    private float lastDemand = Float.NaN;
    private float lastInput = Float.NaN;

    public PhysicsBearingBlockEntity(BlockPos pos, BlockState state) {
        super(Aviation.PHYSICS_BEARING_BE.get(), pos, state);
        graph = HostGraphs.bind(this, BearingNodes.HOST_SPEC, new HostGraphBehavior() {
            // 图在服务端每刻末尾求值，空图或删掉节点应撤销本机指令。
            // Evaluation runs at tick end. An empty graph or a removed node releases local control.
            @Override public void beforeEval() { drive.beginEvaluation(); }
            @Override public void afterEval() { drive.finishEvaluation(); }
            @Override public void stopBody(HostGraphHandle handle) {
                drive.stopLocal();
                handle.stopRunning();
            }
        });
        CustomNodes.admitToHost(BearingNodes.NODE_ID, BearingNodes.HOST_KEY);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel server)) return;
        drive.expire(server.getGameTime());
        graph.tick();
        float demand = drive.demandRpm();
        float input = Math.abs(getTheoreticalSpeed());
        if (!hasNetwork()) {
            lastInput = Float.NaN;
        } else if (demand != lastDemand || input != lastInput) {
            lastDemand = demand;
            lastInput = input;
            getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
        }
        assembly.tick();
        BlockState state = getBlockState();
        boolean active = poweredControl() != null;
        if (state.hasProperty(PhysicsBearingBlock.ACTIVE) && state.getValue(PhysicsBearingBlock.ACTIVE) != active)
            server.setBlock(worldPosition, state.setValue(PhysicsBearingBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = RotorDrive.stressPerInput(getTheoreticalSpeed(), drive.demandRpm());
        return lastStressApplied;
    }

    public BearingAssembly assembly() { return assembly; }
    public float actualAngle() { return assembly.angle(); }
    public float actualRpm() { return assembly.rpm(); }
    public boolean remoteEnabled() { return remoteEnabled; }
    public long panelRevision() { return panelRevision; }

    public boolean arrived() {
        BearingControl control = poweredControl();
        return control != null && assembly.connected() && control.arrived(actualAngle(), actualRpm());
    }

    /** 无有效指令时关节自由转动，零速指令则保持制动。
     *  A missing command allows free motion. A zero-speed command keeps the brake engaged. */
    public BearingControl poweredControl() {
        if (isRemoved() || !(level instanceof ServerLevel)) return null;
        var rear = getBlockState().getValue(PhysicsBearingBlock.FACING).getOpposite();
        boolean connected = hasNetwork() && hasSource() && worldPosition.relative(rear).equals(source);
        return drive.poweredControl(connected, getSpeed(), isOverStressed());
    }

    public boolean applyControl(BearingControl control, BlockPos from) {
        if (!(level instanceof ServerLevel server) || isRemoved() || from == null) return false;
        boolean local = worldPosition.equals(from);
        if (!local) {
            if (!remoteEnabled || from.distSqr(worldPosition) > CONTROL_RANGE_SQUARED
                || server.isOutsideBuildHeight(from) || !server.hasChunkAt(from)) return false;
            var sable = SableCompanion.INSTANCE;
            if (sable.getContaining(server, from) != sable.getContaining(server, worldPosition)) return false;
        }
        return drive.accept(control, local ? null : from, server.getGameTime());
    }

    public void setRemoteEnabled(boolean enabled) {
        if (!(level instanceof ServerLevel) || isRemoved()) return;
        remoteEnabled = enabled;
        if (!enabled) drive.stopRemote();
        settingsDirty = true;
        notifyUpdate();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        graph.onHostLoad();
        assembly.onLoad();
    }

    @Override
    public void onChunkUnloaded() {
        drive.reset();
        assembly.unload();
        graph.onHostChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void remove() {
        graph.onHostRemoved();
        super.remove();
    }

    @Override
    public void invalidate() {
        drive.reset();
        assembly.unload();
        super.invalidate();
    }

    @Override
    public Iterable<SubLevel> sable$getLoadingDependencies() {
        return assembly.dependencies();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        // 初次跟踪始终带设置。普通动力包无需重建侧栏。
        // Send settings on initial tracking and keep routine speed updates out of the sidebar.
        sendingUpdate = true;
        try {
            var packet = super.getUpdatePacket();
            settingsDirty = false;
            return packet;
        } finally {
            sendingUpdate = false;
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        graph.save(tag, registries, clientPacket);
        if (clientPacket) {
            if (!sendingUpdate || settingsDirty) tag.putBoolean(REMOTE, remoteEnabled);
        } else if (level == null || !level.isClientSide) {
            tag.putBoolean(REMOTE, remoteEnabled);
            assembly.save(tag);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        graph.load(tag, registries);
        if (clientPacket) {
            if (tag.contains(REMOTE)) {
                remoteEnabled = tag.getBoolean(REMOTE);
                panelRevision++;
            }
        } else {
            // 只有世界存档可保留活动配对，载入后必须等待图重新发令。
            // Only world saves retain the live binding. Wait for a fresh command after loading.
            drive.reset();
            lastInput = Float.NaN;
            remoteEnabled = tag.getBoolean(REMOTE);
            settingsDirty = true;
            assembly.load(tag);
        }
    }

    public ItemStack dropStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        saveToItem(stack, registries);
        return stack;
    }

    /** 扳手搬迁只带图和设置，避免复制子级或动力网络。
     *  Wrench relocation carries the graph and settings without a child or kinetic network. */
    @Override
    public void saveToItem(ItemStack stack, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        graph.save(tag, registries, false);
        tag.putBoolean(REMOTE, remoteEnabled);
        BlockItem.setBlockEntityData(stack, getType(), tag);
    }

    /** 蓝图只带图，不授予远程控制权。 / Schematics copy the graph without granting remote control. */
    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        graph.save(tag, registries, false);
        tag.remove(REMOTE);
    }
}
