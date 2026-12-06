package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.kinetics.transmission.SplitShaftBlockEntity;
import io.github.y15173334444.csc_aviation.node.CyclicPitchNodes;
import io.github.y15173334444.csc_aviation.rotor.CyclicPitchMath;
import io.github.y15173334444.csc_aviation.rotor.RotorControl;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import io.github.y15173334444.csc_aviation.rotor.RotorPhysics;
import io.github.y15173334444.csc_aviation.rotor.BladeBase;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import io.github.y15173334444.create_schematic_compute.api.HostGraphBehavior;
import io.github.y15173334444.create_schematic_compute.api.HostGraphHandle;
import io.github.y15173334444.create_schematic_compute.api.HostGraphs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 旋翼核心 BE：Create 内置变速（①）+ CSC 图宿主（④/⑧）+ 叶片底座管理器（②③）。
 *
 * <p><b>变速</b>：{@link SplitShaftBlockEntity#getRotationSpeedModifier} 在输出面返回
 * 「目标转速 / 输入转速」——输出转速恰为图里给的目标值，与输入转速无关；应力按
 * 「常量 + 输出转速曲线」计算，并用 {@code updateStressFor} 就地刷新（网络再乘输入转速，
 * 所以基值先除以输入转速，总应力 = 常量 + 曲线）。</p>
 *
 * <p><b>图宿主</b>：构造期 {@code HostGraphs.bind} 拿引擎柄；周期变距节点在求值回调里
 * 提供方直连写 {@link #applyControl}（自持图批空 pos = 本宿主，远程图按 pos 寻址）。</p>
 *
 * <p>The rotor hub BE: Create's built-in variable gearbox (①), the CSC graph host (④/⑧)
 * and the blade-base manager (②③). The gearbox returns "target RPM / input RPM" on the
 * output face, so the output speed is exactly the graph's target regardless of the input;
 * stress is "constant + output-speed curve", refreshed in place via {@code updateStressFor}
 * (the network multiplies by the input speed again, so the base value divides by it first
 * — total = constant + curve). The graph host binds at construction and the cyclic-pitch
 * node writes {@link #applyControl} provider-direct from its evaluation callback.</p>
 */
public class CyclicRotorBlockEntity extends SplitShaftBlockEntity {

    private static final org.slf4j.Logger LOGGER =
        org.slf4j.LoggerFactory.getLogger("csc_aviation");

    /** 应力常量项（SU，与输出转速无关）。/ the constant stress term (SU, independent of output speed). */
    public static final float BASE_STRESS = 4f;
    /** 应力曲线斜率（SU per RPM of output）。/ the stress curve slope (SU per output RPM). */
    public static final float STRESS_PER_RPM = 0.02f;

    /** 变速比上下限（防除零/爆表）。/ the gearbox ratio clamp (guards divide-by-zero and blow-ups). */
    private static final float MAX_RATIO = 32f;

    /** 宿主套件引擎柄。/ the graph-suite engine handle. */
    private final HostGraphHandle graph;

    /** 图上一次写入的控制量。/ the control last written by the graph. */
    private RotorControl control = RotorControl.IDLE;

    /** 旋翼累计转角（弧度，含方向）。/ the accumulated rotor angle (radians, direction included). */
    private double rotorAngleRad;

    /** tick 探针计数。/ tick-probe counter. */
    private long tickProbe;

    /** 物理叶片底座管理器（②③④：独立 Sable 子级 + 逐底座攻角 + 结构 NBT）。
     *  The physical blade-base manager (②③④: independent Sable sub-levels, per-base
     *  pitch, structure NBT). */
    private final RotorBaseManager bases;

    /**
     * 注册期构造（{@code BlockEntityType.Builder} 的供应商形态）。/ Registration-time
     * constructor (the {@code BlockEntityType.Builder} supplier shape).
     * @param pos 坐标 / the position
     * @param state 方块状态 / the block state
     */
    @SuppressWarnings("unchecked")
    public CyclicRotorBlockEntity(BlockPos pos, BlockState state) {
        this((BlockEntityType<? extends CyclicRotorBlockEntity>)
            io.github.y15173334444.csc_aviation.Aviation.CYCLIC_ROTOR_BE.get(), pos, state);
    }

    /**
     * 构造。/ Constructor.
     * @param type 方块实体类型 / the block entity type
     * @param pos 坐标 / the position
     * @param state 方块状态 / the block state
     */
    public CyclicRotorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.graph = HostGraphs.bind(this, CyclicPitchNodes.HOST_SPEC, new HostGraphBehavior() {});
        // 自声明键登记（bind 已声明该键；归属两路放行的第二路）。幂等。
        // Enrol the self-declared key (bind declared it; path 2 of the ownership rules).
        // Idempotent.
        io.github.y15173334444.create_schematic_compute.api.CustomNodes.admitToHost(
            CyclicPitchNodes.NODE_ID, CyclicPitchNodes.HOST_KEY);
        this.bases = new RotorBaseManager(this, 4);
        RotorPhysics.register(this);
    }

    // ── 图宿主转发 / graph-host forwards ──

    @Override
    public void tick() {
        super.tick();
        graph.tick();
        if (!level.isClientSide && (++tickProbe % 100) == 0) {
            var containing = dev.ryanhcode.sable.companion.SableCompanion.INSTANCE
                .getContaining(level, worldPosition);
            LOGGER.info("[aviation] hub tick: speed={} theoretical={} network={} target={} subLevel={}",
                getSpeed(), getTheoreticalSpeed(), hasNetwork(), control.targetRpm(),
                containing != null ? containing.getUniqueId() : "world");
        }
        // 旋翼角由物理子步推进（RotorBaseManager.tickPhysics），这里不再重复。
        // The rotor angle advances per physics substep (RotorBaseManager.tickPhysics);
        // never twice.
    }

    @Override
    public void onLoad() {
        super.onLoad();
        graph.onHostLoad();
    }

    @Override
    public void onChunkUnloaded() {
        graph.onHostChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void invalidate() {
        RotorPhysics.unregister(this);
        graph.onHostRemoved();
        super.invalidate();
    }

    // ── 图 NBT / 客户端同步（SmartBlockEntity 的 write/read 管线，clientPacket 同门控）──
    //    Graph NBT / client sync (SmartBlockEntity's write/read pipeline, clientPacket gated).

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        graph.save(tag, registries, false);
        writeControl(tag);
        if (clientPacket) {
            bases.writeClient(tag);
        } else {
            bases.save(tag);
            tag.putDouble("RotorAngle", rotorAngleRad);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        graph.load(tag, registries);
        readControl(tag);
        if (clientPacket) {
            bases.loadClient(tag);
        } else {
            if (tag.contains("RotorAngle")) rotorAngleRad = tag.getDouble("RotorAngle");
            if (tag.contains("Bases")) bases.load(tag);
        }
    }

    private void writeControl(CompoundTag tag) {
        CompoundTag c = new CompoundTag();
        c.putFloat("x", control.x());
        c.putFloat("y", control.y());
        c.putFloat("s", control.maxTiltDeg());
        c.putFloat("a", control.basePitchDeg());
        c.putFloat("rpm", control.rpm());
        c.putFloat("throttle", control.throttle());
        c.putByte("mode", (byte) control.mode().ordinal());
        c.putBoolean("reverse", control.reverse());
        tag.put("Control", c);
    }

    private void readControl(CompoundTag tag) {
        if (!tag.contains("Control")) return;
        CompoundTag c = tag.getCompound("Control");
        control = new RotorControl(
            c.getFloat("x"), c.getFloat("y"), c.getFloat("s"), c.getFloat("a"),
            c.getFloat("rpm"), c.getFloat("throttle"),
            c.getByte("mode") == 1 ? RotorControl.Mode.RPM : RotorControl.Mode.THROTTLE,
            c.getBoolean("reverse"));
    }

    // ── 控制面 / the control face ──

    /** 图侧写入口（提供方直连、同 tick 双向）：存控制量、刷新应力、同步客户端。
     *  The graph-side write (provider-direct, same tick both ways): store the control,
     *  refresh stress and sync the client.
     *  @param next 控制量 / the control */
    public void applyControl(RotorControl next) {
        if (next == null || next.equals(control)) return;
        control = next;
        setChanged();
        syncActive();
        // 转速比变了：Create 的邻居速度是传播时缓存的，只改 modifier 不会重算——
        // 必须重挂动力网络（ChainGearshift 同款）。
        // The ratio changed: Create caches neighbour speeds at propagation time, so
        // changing the modifier alone never recomputes — detach/attach the network
        // (the ChainGearshift pattern).
        if (hasNetwork()) {
            detachKinetics();
            attachKinetics();
        }
        refreshStress();
        LOGGER.info("[aviation] control -> targetRpm={} base={} tilt={} x={} y={} mode={} rev={}",
            control.targetRpm(), control.basePitchDeg(), control.maxTiltDeg(),
            control.x(), control.y(), control.mode(), control.reverse());
        Level level = getLevel();
        if (level != null && !level.isClientSide)
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** 当前控制量（客户端反馈/侧栏读）。/ the current control (client feedback / sidebar read).
     *  @return 控制量 / the control */
    public RotorControl control() {
        return control;
    }

    /** 带符号目标转速。/ the signed target RPM.
     *  @return 目标转速 / the target RPM */
    public float targetRpm() {
        return control.targetRpm();
    }

    /** 代表攻角 = 首叶（方位角 = 当前旋翼角）的攻角；无底座时退化为基础攻角。
     *  The representative pitch = the first blade's pitch at the current rotor angle;
     *  falls back to the base pitch with no bases.
     *  @return 攻角（度）/ the pitch (degrees) */
    public float representativePitch() {
        return CyclicPitchMath.pitchDegrees(control.basePitchDeg(), control.maxTiltDeg(),
            control.x(), control.y(), rotorAngleRad);
    }

    /** 底座数量（侧栏设置）。/ the base count (sidebar setting).
     *  @return 数量 / the count */
    public int baseCount() {
        return bases.count();
    }

    /** 调整底座数量（带结构/已组装的底座不可删）。/ Adjusts the base count (assembled or
     *  structure-carrying bases cannot be deleted).
     *  @param wanted 目标数量 / the wanted count
     *  @return 是否落地 / whether the count reached the target */
    public boolean setBaseCount(int wanted) {
        boolean ok = bases.ensureCount(wanted);
        if (ok) setChanged();
        return ok;
    }

    /** 底座管理器（物理步/侧栏）。/ the base manager (physics step / sidebar).
     *  @return 管理器 / the manager */
    public RotorBaseManager bases() {
        return bases;
    }

    /** 旋翼累计转角（弧度）。/ the accumulated rotor angle (radians).
     *  @return 转角 / the angle */
    public double rotorAngleRadians() {
        return rotorAngleRad;
    }

    /** 物理子步推进旋翼角：按带符号目标转速（过载即停）。/ Advances the rotor angle per
     *  physics substep by the signed target RPM (stopped while overstressed).
     *  @param dt 子步时长（秒）/ the substep duration (seconds) */
    public void advanceRotor(double dt) {
        float speed = isOverStressed() ? 0f : control.targetRpm();
        rotorAngleRad = CyclicPitchMath.advanceAzimuth(rotorAngleRad, speed, dt);
    }

    private void syncActive() {
        Level level = getLevel();
        if (level == null) return;
        BlockState state = getBlockState();
        boolean active = Math.abs(control.targetRpm()) > 1e-3f;
        if (state.hasProperty(CyclicRotorBlock.ACTIVE)
            && state.getValue(CyclicRotorBlock.ACTIVE) != active) {
            level.setBlock(worldPosition, state.setValue(CyclicRotorBlock.ACTIVE, active), 3);
        }
    }

    // ── 内置变速 / the built-in gearbox ──

    @Override
    public float getRotationSpeedModifier(Direction face) {
        // 输入面（源方向）恒 1；输出面 = 目标/输入——邻居拉到的转速恰为目标值。
        // The input face (the source direction) is always 1; the output face is
        // target/input — neighbours pull exactly the target speed.
        if (!hasSource() || face == getSourceFacing()) return 1f;
        float input = getTheoreticalSpeed();
        if (Math.abs(input) < 1e-3f) return 1f;
        float ratio = control.targetRpm() / input;
        return CyclicPitchMath.clamp(ratio, -MAX_RATIO, MAX_RATIO);
    }

    /** 动态应力基值：总应力 = 常量 + 曲线(输出转速)，网络再乘 |输入转速|，故基值先除以
     *  输入转速。无网络（输入 0）时返回未除的基值。Dynamic stress base: total stress =
     *  constant + curve(output RPM); the network multiplies by |input speed| again, so the
     *  base divides by it first. At zero input the undivided value is returned.
     *  @return 应力基值（CREATE 的 calculateStressApplied 口径）/ the stress base for
     *          Create's calculateStressApplied */
    @Override
    public float calculateStressApplied() {
        float total = BASE_STRESS + STRESS_PER_RPM * Math.abs(control.targetRpm());
        float input = Math.abs(getTheoreticalSpeed());
        float applied = input < 0.5f ? total : total / input;
        this.lastStressApplied = applied;
        return applied;
    }

    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        refreshStress();
    }

    /** 把当前应力基值推进网络（目标转速/输入转速变化时调用）。/ Pushes the current stress
     *  base into the network (on target or input speed changes). */
    private void refreshStress() {
        if (hasNetwork()) {
            getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
            getOrCreateNetwork().updateStress();
        }
    }

    // ── 破坏结算（⑥：任何路径都保结构）/ destruction settlement (⑥: every path keeps
    //    the structures) ──

    /** 掉落物：带方块实体数据的核心物品（结构/底座布局/控制量/图）。/ the drop: the
     *  hub item carrying the block-entity data (structures / base layout / control / graph).
     *  @param registries 注册表 / the registries
     *  @return 物品 / the item */
    public ItemStack dropStack(HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(io.github.y15173334444.csc_aviation.Aviation
            .CYCLIC_ROTOR_ITEM.get());
        CompoundTag tag = new CompoundTag();
        tag.putString("id", net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE
            .getKey(getType()).toString());
        tag.putInt("x", worldPosition.getX());
        tag.putInt("y", worldPosition.getY());
        tag.putInt("z", worldPosition.getZ());
        bases.save(tag);
        writeControl(tag);
        graph.save(tag, registries, false);
        stack.set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA,
            net.minecraft.world.item.component.CustomData.of(tag));
        return stack;
    }

    // ── 蓝图大印（⑤：搭载结构进打印需求清单）/ blueprint cannon (⑤: carried structures
    //    join the printing requirements) ──

    /** 安全 NBT（打印/剪贴板捕获）：结构与图都随件带走，否则打印出来的核心丢结构。
     *  Safe NBT (printing/clipboard capture): structures and the graph ride along,
     *  otherwise a printed hub would lose its structure.
     *  @param tag 目标标签 / the destination tag
     *  @param registries 注册表 / the registries */
    @Override
    public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
        super.writeSafe(tag, registries);
        // 打印/剪贴板捕获时按活底座重算消耗清单（玩家可能刚改过结构）。
        // Recount consumables from the live bases while capturing for printing/clipboard
        // (players may have just edited a structure).
        bases.refreshRequirements();
        graph.save(tag, registries, false);
        writeControl(tag);
        bases.save(tag);
    }

    /** 打印需求：本方块自身由 Create 自动合并，这里补上每个底座搭载结构的消耗清单。
     *  Printing requirements: Create unions the block itself; this adds every base's
     *  carried-structure consumables.
     *  @param state 方块状态 / the block state
     *  @return 需求并集 / the requirement union */
    @Override
    public ItemRequirement getRequiredItems(BlockState state) {
        // 服务端活 BE：按当前底座重算；打印机里的临时 BE 没有世界，用安全 NBT 里的清单。
        // A live server BE recounts from the current bases; the printer's temporary BE has
        // no level and uses the list carried in the safe NBT.
        bases.refreshRequirements();
        ItemRequirement requirement = super.getRequiredItems(state);
        for (BladeBase base : bases.bases())
            for (ItemStack stack : base.required)
                if (!stack.isEmpty())
                    requirement = requirement.union(new ItemRequirement(
                        ItemRequirement.ItemUseType.CONSUME, stack));
        return requirement;
    }
}
