package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.api.HostGraphBehavior;
import io.github.y15173334444.create_schematic_compute.api.HostGraphHandle;
import io.github.y15173334444.create_schematic_compute.api.HostGraphs;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.node.CyclicPitchNodes;
import io.github.y15173334444.csc_aviation.rotor.CyclicPitchMath;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import io.github.y15173334444.csc_aviation.rotor.RotorControl;
import io.github.y15173334444.csc_aviation.rotor.RotorDrive;
import io.github.y15173334444.csc_aviation.rotor.RotorPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * 输入轴向独立的变速旋翼供能。控制量来自服务端图，每个物理子步读取实际转速。
 * The input shaft powers an independent variable-speed rotor. Server graphs command it,
 * and each Sable substep samples the effective speed.
 */
public class CyclicRotorBlockEntity extends KineticBlockEntity implements BlockEntitySubLevelActor {
    private final boolean coaxial;
    private final RotorDrive drive;
    private final RotorBaseManager bases;
    private final HostGraphHandle graph;
    private double rotorAngleRad;
    private double upperAngleRad;
    private boolean remoteEnabled;
    private boolean printRejected;
    private CompoundTag clientPrint;
    private boolean sendingUpdate;
    private boolean payloadDirty = true;
    private boolean layoutDirty = true;
    private long panelRevision;
    private float lastDemand = Float.NaN;
    private float lastInput = Float.NaN;

    public CyclicRotorBlockEntity(BlockPos pos, BlockState state) {
        this(Aviation.CYCLIC_ROTOR_BE.get(), pos, state);
    }

    public CyclicRotorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        coaxial = state.is(Aviation.COAXIAL_ROTOR.get());
        drive = new RotorDrive(coaxial);
        bases = new RotorBaseManager(this, 4, coaxial);
        graph = HostGraphs.bind(this, CyclicPitchNodes.HOST_SPEC, new HostGraphBehavior() {
            // 求值发生在服务器 tick 尾部，不能在 graph.tick() 返回时清掉指令。
            // Evaluation runs at server tick end, after graph.tick() has returned.
            @Override public void beforeEval() { drive.beginEvaluation(); }
            @Override public void afterEval() { drive.finishEvaluation(); }
            @Override public void stopBody(HostGraphHandle handle) {
                drive.stopLocal();
                handle.stopRunning();
            }
        });
        CustomNodes.admitToHost(CyclicPitchNodes.NODE_ID, CyclicPitchNodes.HOST_KEY);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel server)) return;
        bases.migrateLoadedBlades(server);
        drive.expire(server.getGameTime());
        graph.tick();
        // 只在需求或供速改变后更新网络，俯仰和变距不重挂动力轴。
        // A pitch-only change must not detach the kinetic network.
        float demand = Math.abs(control().targetRpm()) + (coaxial ? Math.abs(control(1).targetRpm()) : 0);
        float input = Math.abs(getTheoreticalSpeed());
        if (hasNetwork()) {
            if (demand != lastDemand || input != lastInput) {
                lastDemand = demand;
                lastInput = input;
                getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
            }
        } else lastInput = Float.NaN;
        BlockState state = getBlockState();
        boolean active = actualRpm() != 0;
        if (state.hasProperty(CyclicRotorBlock.ACTIVE) && state.getValue(CyclicRotorBlock.ACTIVE) != active)
            server.setBlock(worldPosition, state.setValue(CyclicRotorBlock.ACTIVE, active), Block.UPDATE_CLIENTS);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        graph.onHostLoad();
        RotorPhysics.register(this);
    }

    @Override
    public void onChunkUnloaded() {
        RotorPhysics.unregister(this);
        drive.reset();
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
        RotorPhysics.unregister(this);
        super.invalidate();
    }

    public RotorControl control() { return drive.control(); }
    public RotorControl control(int layer) { return drive.control(layer); }
    public boolean isCoaxial() { return coaxial; }
    public boolean intact() {
        if (!coaxial) return true;
        var other = worldPosition.relative(RotorMount.outward(getBlockState()));
        return level != null && level.hasChunkAt(other)
            && CoaxialRotorBlock.matches(getBlockState(), level.getBlockState(other));
    }

    /** 从动力面沿轴量到各层桨盘的距离。 / Axial distance from the input face to each disk. */
    public double diskDistanceFromInput(int layer) {
        return coaxial ? .25 + 1.5 * layer : .5;
    }
    public RotorBaseManager bases() { return bases; }
    public int baseCount() { return bases.count(); }
    public double rotorAngleRadians() { return rotorAngleRad; }
    public double rotorAngleRadians(int layer) { return layer == 0 ? rotorAngleRad : upperAngleRad; }
    public long panelRevision() { return panelRevision; }
    public boolean remoteEnabled() { return remoteEnabled; }
    public void setRemoteEnabled(boolean value) {
        remoteEnabled = value;
        if (!value) drive.stopRemote();
    }

    public boolean applyControl(RotorControl next, BlockPos from) {
        if (!(level instanceof ServerLevel server) || from == null || isRemoved() || !intact()) return false;
        boolean local = from.equals(worldPosition);
        if (!local && (!remoteEnabled || from.distSqr(worldPosition) > 64.0 * 64.0)) return false;
        return drive.accept(next, local ? null : from, server.getGameTime());
    }

    public float actualRpm() {
        return actualRpm(0);
    }

    public float actualRpm(int layer) {
        boolean connected = hasNetwork() && hasSource()
            && worldPosition.relative(RotorMount.outward(getBlockState()).getOpposite()).equals(source) && intact();
        return drive.actualRpm(layer, connected, getSpeed(), isOverStressed());
    }

    public float representativePitch() {
        return bases.count() == 0 ? control().basePitchDeg()
            : control().pitchAt(rotorAngleRad + bases.bases().getFirst().mountAngle);
    }

    public void advanceRotor(double dt) {
        float rpm = actualRpm();
        if (rpm == 0f) return;
        rotorAngleRad = CyclicPitchMath.normalizeRadians(CyclicPitchMath.advanceAzimuth(rotorAngleRad, rpm, dt));
        // 差动期间两层累积的相位差必须在回中、停机和重载后保留。
        // Preserve relative phase through yaw commands, neutral, stops and reloads.
        if (coaxial)
            upperAngleRad = CyclicPitchMath.normalizeRadians(CyclicPitchMath.advanceAzimuth(upperAngleRad, actualRpm(1), dt));
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = drive.stress(getTheoreticalSpeed());
        return lastStressApplied;
    }

    @Override
    public Iterable<SubLevel> sable$getLoadingDependencies() {
        // 可能在宿主区块卸载后调用，只查子级映射。 / Do not touch chunks during unload.
        if (!(level instanceof ServerLevel server)) return List.of();
        var parent = SableCompanion.INSTANCE.getContaining(server, worldPosition);
        List<SubLevel> children = new ArrayList<>();
        for (var base : bases.bases()) {
            if (!base.assembled) continue;
            var sub = RotorBaseManager.resolveLoaded(server, base);
            if (sub != null && sub != parent)
                children.add(sub);
        }
        return children;
    }

    /** 布局修改只由服务端确认。 / Publish only authoritative layout changes. */
    public void layoutChanged() {
        payloadDirty = true;
        settingsChanged();
    }

    /** 安装角、渲染定位和开关不会改变结构。 / Angle, render anchors and switches keep the same template. */
    public void settingsChanged() {
        layoutDirty = true;
        notifyUpdate();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        // 首次跟踪通过 getUpdateTag 取完整布局，转速包跳过结构。
        // Chunk joins use getUpdateTag. Ordinary speed updates omit the printable payload.
        sendingUpdate = true;
        try {
            var result = super.getUpdatePacket();
            layoutDirty = payloadDirty = false;
            return result;
        } finally {
            sendingUpdate = false;
        }
    }

    private void writeSettings(CompoundTag tag) {
        tag.putBoolean("RemoteControl", remoteEnabled);
    }

    private void writeAngles(CompoundTag tag) {
        tag.putDouble("RotorAngle", rotorAngleRad);
        if (coaxial) tag.putDouble("UpperRotorAngle", upperAngleRad);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        graph.save(tag, registries, clientPacket);
        if (clientPacket && sendingUpdate && !layoutDirty) return;
        writeSettings(tag);
        if (clientPacket) {
            bases.writeClient(tag);
            if (sendingUpdate && !payloadDirty) return;
            CompoundTag printable = new CompoundTag();
            if (printRejected) printable.putBoolean(RotorPrinting.REJECTED, true);
            else RotorPrinting.write(printable, bases);
            tag.put("RotorPrint", printable);
            if (!RotorPrinting.fitsPayload(tag)) {
                CompoundTag rejected = new CompoundTag();
                rejected.putBoolean(RotorPrinting.REJECTED, true);
                tag.put("RotorPrint", rejected);
            }
        } else if (level != null && level.isClientSide) {
            // 羽毛笔从客户端取材，严禁泄漏原始方块实体或活子级 UUID。
            // The client quill may copy only the sanitized, retracted template.
            writePrintable(tag);
        } else {
            bases.save(tag);
            writeAngles(tag);
            if (printRejected) tag.putBoolean(RotorPrinting.REJECTED, true);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        graph.load(tag, registries);
        if (clientPacket && !tag.contains("Bases")) return;
        remoteEnabled = tag.getBoolean("RemoteControl");
        printRejected = tag.getBoolean(RotorPrinting.REJECTED);
        if (clientPacket) {
            bases.loadClient(tag);
            if (tag.contains("RotorPrint")) clientPrint = tag.getCompound("RotorPrint").copy();
            panelRevision++;
        } else {
            // 旧 Control 只是瞬时输出，重载后等图重新确认。 / Never replay stale throttle on load.
            drive.reset();
            rotorAngleRad = CyclicPitchMath.normalizeRadians(tag.getDouble("RotorAngle"));
            if (coaxial) upperAngleRad = CyclicPitchMath.normalizeRadians(tag.getDouble("UpperRotorAngle"));
            if (tag.contains("Bases")) bases.load(tag);
            clientPrint = null;
            layoutDirty = payloadDirty = true;
        }
    }

    /** 破坏路径先完成收起，物品中不携带运行中的控制权。 / Drop only after a successful retract. */
    public ItemStack dropStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        CompoundTag tag = new CompoundTag();
        tag.putString("id", BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(getType()).toString());
        bases.save(tag);
        writeSettings(tag);
        graph.save(tag, registries, false);
        writeAngles(tag);
        stack.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag));
        return stack;
    }

    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        graph.save(tag, registries, false);
        tag.remove("RemoteControl");
        writePrintable(tag);
    }

    private void writePrintable(CompoundTag tag) {
        tag.remove("Bases");
        if (printRejected) {
            tag.putBoolean(RotorPrinting.REJECTED, true);
        } else if (clientPrint == null) {
            RotorPrinting.write(tag, bases);
        } else if (clientPrint.getBoolean(RotorPrinting.REJECTED) || !bases.copyPrintableLayout(tag, clientPrint)) {
            tag.putBoolean(RotorPrinting.REJECTED, true);
        }
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state) {
        if (printRejected) return ItemRequirement.INVALID;
        return super.getRequiredItems(state).union(RotorPrinting.requirements(bases));
    }
}
