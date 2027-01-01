package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 轴承只从背面取动力。指令由服务端图提供，角度与转速由关节实测。
 *  Rear-powered bearing. The server graph commands the joint and reads back its actual motion. */
public final class PhysicsBearingBlockEntity extends KineticBlockEntity implements BlockEntitySubLevelActor {
    private final BearingAssembly assembly = new BearingAssembly(this);
    private final BearingDrive drive = new BearingDrive();
    private final HostGraphHandle graph;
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
                drive.reset();
                handle.stopRunning();
            }
        });
        CustomNodes.admitToHost(BearingNodes.NODE_ID, BearingNodes.HOST_KEY);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel server)) return;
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

    public boolean applyControl(BearingControl control) {
        return level instanceof ServerLevel && !isRemoved() && drive.accept(control);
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
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        graph.save(tag, registries, clientPacket);
        if (!clientPacket && (level == null || !level.isClientSide)) assembly.save(tag);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        graph.load(tag, registries);
        if (!clientPacket) {
            // 只有世界存档可保留活动配对，载入后必须等待图重新发令。
            // Only world saves retain the live binding. Wait for a fresh command after loading.
            drive.reset();
            lastInput = Float.NaN;
            assembly.load(tag);
        }
    }

    public ItemStack dropStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        saveToItem(stack, registries);
        return stack;
    }

    /** 扳手搬迁只带图，避免复制子级或动力网络。
     *  Wrench relocation carries the graph without a child or kinetic network. */
    @Override
    public void saveToItem(ItemStack stack, HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        graph.save(tag, registries, false);
        BlockItem.setBlockEntityData(stack, getType(), tag);
    }

    /** 蓝图只带节点图。 / Schematics copy only the graph. */
    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        graph.save(tag, registries, false);
    }
}
