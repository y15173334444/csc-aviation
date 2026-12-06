package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 旋翼核心的物理叶片底座管理器（②③④）。每个底座 = 一个独立 Sable 子级；姿态每物理子步
 * 由核心的运动学驱动（位置 = 轮毂 + 径向偏移，朝向 = 旋翼方位角 × 攻角），不参与自由体
 * 求解；攻击角逐底座独立下发。组装/收起按底座粒度写读结构 NBT（StructureTemplate 跨
 * plot 快照，块实体随放置在新位置重建——不会带上旧 plot 的绝对坐标）。
 *
 * <p>The hub's physical blade-base manager (②③④). Each base is an independent Sable
 * sub-level whose pose is driven kinematically every physics substep (position = hub +
 * radial offset, orientation = rotor azimuth × attack angle) rather than solved as a free
 * body; the attack angle is applied per base. Assemble/retract writes and reads structure
 * NBT per base (a cross-plot StructureTemplate snapshot — block entities are recreated at
 * their new positions, never carrying the old plot's absolute coordinates).</p>
 */
public final class RotorBaseManager {

    private static final org.slf4j.Logger LOGGER =
        org.slf4j.LoggerFactory.getLogger("csc_aviation");

    /** 底座数量上限（侧栏可调）。/ the base-count ceiling (sidebar-adjustable). */
    public static final int MAX_BASES = 8;

    private final CyclicRotorBlockEntity hub;
    private final List<BladeBase> bases = new ArrayList<>();
    private long poseProbe;

    /**
     * 构造。/ Constructor.
     * @param hub 旋翼核心 / the rotor hub
     * @param count 初始底座数 / the initial base count
     */
    public RotorBaseManager(CyclicRotorBlockEntity hub, int count) {
        this.hub = hub;
        ensureCount(count);
    }

    /** 底座列表（只读视图，供侧栏/物理步使用）。/ the base list (a read-only view for the
     *  sidebar and the physics step).
     *  @return 底座列表 / the base list */
    public List<BladeBase> bases() {
        return java.util.Collections.unmodifiableList(bases);
    }

    /** 底座数量。/ the base count.
     *  @return 数量 / the count */
    public int count() {
        return bases.size();
    }

    /**
     * 把底座数调整到 {@code wanted}：扩张补新底座；收缩只允许删「未组装且无结构」的底座
     * （带结构的叶片不能删除——先收回/清空）。
     * <p>Adjusts the base count to {@code wanted}: growth appends new bases; shrinking only
     * removes bases that are neither assembled nor carrying a structure (a blade with a
     * structure cannot be deleted — retract/clear it first).</p>
     *
     * @param wanted 目标数量 / the wanted count
     * @return 是否按要求落地 / whether the count reached the target
     */
    public boolean ensureCount(int wanted) {
        int target = Math.max(1, Math.min(MAX_BASES, wanted));
        while (bases.size() < target) {
            bases.add(new BladeBase(CyclicPitchMath.mountAzimuth(bases.size(), target)));
        }
        while (bases.size() > target) {
            BladeBase last = bases.get(bases.size() - 1);
            if (last.assembled || last.hasStructure()) break;
            bases.remove(bases.size() - 1);
        }
        // 数量变化后安装角重新等分。
        // Re-space the mount angles after a count change.
        int n = bases.size();
        for (int i = 0; i < n; i++) bases.get(i).mountAngle = CyclicPitchMath.mountAzimuth(i, n);
        return bases.size() == target;
    }

    /**
     * 组装一个底座：放出独立 Sable 子级；有结构快照则还原，否则放预置叶片。
     * <p>Assembles one base: allocates an independent Sable sub-level, restores a saved
     * structure when present, otherwise places the prefab blade.</p>
     *
     * @param index 底座序位 / the base index
     * @param level 服务端世界 / the server level
     * @return 组装成功 / whether assembly succeeded
     */
    public boolean assemble(int index, ServerLevel level) {
        if (index < 0 || index >= bases.size()) return false;
        BladeBase base = bases.get(index);
        if (base.assembled) return true;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            LOGGER.warn("[aviation] assemble {}: no sub-level container on {}", index, level);
            return false;
        }

        Pose3d pose = new Pose3d();
        pose.position().set(hubRootWorld(base));
        LOGGER.info("[aviation] assemble {}: hub={} root={} radius={}",
            index, hub.getBlockPos(), pose.position(), base.radius);
        if (!(container.allocateNewSubLevel(pose) instanceof ServerSubLevel sub)) {
            LOGGER.warn("[aviation] assemble {}: allocate returned a non-server sub-level", index);
            return false;
        }
        ServerLevelPlot plot = sub.getPlot();
        // 关键：先建中心区块。EmbeddedPlotLevelAccessor.setBlock 不会替目标区块生成，
        // 区块缺席时方块静默丢失 → 空子级质量 0 → Sable 移除 + Rapier 空体 panic
        // （实机 2026-12-07 复现）。
        // Critical: create the centre chunk first. EmbeddedPlotLevelAccessor.setBlock never
        // generates the target chunk; with the chunk absent the blocks are silently lost →
        // a massless sub-level → Sable removal + the Rapier empty-body panic (measured
        // 2026-12-07).
        ensureChunk(plot, plot.getCenterChunk());

        boolean placed = false;
        if (base.hasStructure()) {
            StructureTemplate template = new StructureTemplate();
            template.load(level.holderLookup(Registries.BLOCK), base.structure);
            if (template.getSize().getX() > 0 && template.getSize().getY() > 0
                && template.getSize().getZ() > 0) {
                BoundingBox box = template.getBoundingBox(BlockPos.ZERO, Rotation.NONE,
                    BlockPos.ZERO, Mirror.NONE);
                preCreateChunks(plot, box);
                template.placeInWorld(plot.getEmbeddedLevelAccessor(), BlockPos.ZERO, BlockPos.ZERO,
                    new StructurePlaceSettings(), RandomSource.create(), 3);
                placed = true;
            }
        }
        if (!placed) {
            // 成品叶片（暂代）：一排占位方块，保证子级有质量不被自动回收。
            // The prefab blade (stand-in): a row of placeholder blocks so the sub-level has
            // mass and is not auto-collected.
            BladeBase.placePrefab(plot.getEmbeddedLevelAccessor());
        }
        sub.updateLastPose();
        // 空体守卫：不给物理管线送质量 0 的刚体（Sable 的浮力步会 panic）。
        // Empty-body guard: never hand a zero-mass rigid body to the physics pipeline
        // (Sable's buoyancy step panics).
        if (sub.getMassTracker().isInvalid()) {
            LOGGER.warn("[aviation] assemble {}: sub-level {} still has no mass; removing",
                index, sub.getUniqueId());
            container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            return false;
        }
        LOGGER.info("[aviation] assemble {}: sub={} mass={}", index, sub.getUniqueId(),
            sub.getMassTracker().getMass());
        base.subLevelId = sub.getUniqueId();
        base.assembled = true;
        hub.setChanged();
        return true;
    }

    /**
     * 收起一个底座：把搭载结构快照进 NBT，然后移除子级。
     * <p>Retracts one base: snapshots the carried structure into NBT, then removes the
     * sub-level.</p>
     *
     * @param index 底座序位 / the base index
     * @param level 服务端世界 / the server level
     * @return 收起成功 / whether retraction succeeded
     */
    public boolean retract(int index, ServerLevel level) {
        if (index < 0 || index >= bases.size()) return false;
        BladeBase base = bases.get(index);
        if (!base.assembled) return true;
        ServerSubLevel sub = resolve(level, base);
        if (sub != null) {
            base.structure = capture(level, sub, base);
            SubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container != null) container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
        }
        base.subLevelId = null;
        base.assembled = false;
        hub.setChanged();
        return true;
    }

    /** 全部组装。/ Assembles every base.
     *  @param level 服务端世界 / the server level */
    public void assembleAll(ServerLevel level) {
        for (int i = 0; i < bases.size(); i++) assemble(i, level);
    }

    /** 全部收起。/ Retracts every base.
     *  @param level 服务端世界 / the server level */
    public void retractAll(ServerLevel level) {
        for (int i = 0; i < bases.size(); i++) retract(i, level);
    }

    /**
     * 每物理子步：推进旋翼角，逐底座下发运动学姿态（位置 + 方位角 × 攻角，速度清零）。
     * <p>Per physics substep: advance the rotor angle and drive each base's kinematic pose
     * (position + azimuth × attack angle, velocities zeroed).</p>
     *
     * @param level 服务端世界 / the server level
     * @param dt 子步时长（秒）/ the substep duration (seconds)
     */
    public void tickPhysics(ServerLevel level, double dt) {
        boolean any = false;
        for (BladeBase base : bases) if (base.assembled) { any = true; break; }
        if (!any) return;
        hub.advanceRotor(dt);
        if ((++poseProbe % 200) == 0) {
            LOGGER.info("[aviation] pose tick: angle={} targetRpm={} base0={}",
                hub.rotorAngleRadians(), hub.control().targetRpm(), hub.control().basePitchDeg());
        }
        for (BladeBase base : bases) {
            if (!base.assembled) continue;
            ServerSubLevel sub = resolve(level, base);
            if (sub == null) {
                base.assembled = false;
                base.subLevelId = null;
                continue;
            }
            applyPose(sub, base);
        }
    }

    // ── 姿态 / pose ──

    private void applyPose(ServerSubLevel sub, BladeBase base) {
        RigidBodyHandle handle = RigidBodyHandle.of(sub);
        if (handle == null || !handle.isValid()) return;
        double psi = hub.rotorAngleRadians() + base.mountAngle;
        float pitch = CyclicPitchMath.pitchDegrees(
            hub.control().basePitchDeg(), hub.control().maxTiltDeg(),
            hub.control().x(), hub.control().y(), psi);

        Quaterniond orientation = hubFrame()
            .mul(new Quaterniond().rotateY(-psi))
            .mul(new Quaterniond().rotateX(Math.toRadians(pitch)));

        Vector3d rootWorld = hubRootWorld(base);
        Pose3d pose = sub.logicalPose();
        // 质心以质量表为准：手工分配的子级 pose.rotationPoint 可能还是 0（未组装路径），
        // 拿它当偏移会把底座扔到极远坐标（实测：Y 越界被 Sable 移除后 Rapier panic）。
        // The mass table is the source of COM: a hand-allocated sub-level may still carry
        // rotationPoint 0 (no assembly pass), and using it as the offset throws the base to
        // an extreme coordinate (measured: extreme-Y removal, then the Rapier panic).
        var mass = sub.getMassTracker();
        if (mass.isInvalid()) return;
        Vector3d rootPlot = new Vector3d(sub.getPlot().getCenterBlock().getX(),
            sub.getPlot().getCenterBlock().getY(), sub.getPlot().getCenterBlock().getZ());
        Vector3d delta = rootPlot.sub(new Vector3d(mass.getCenterOfMass()), new Vector3d());
        delta.mul(pose.scale());
        Vector3d worldPos = rootWorld.sub(orientation.transform(delta, new Vector3d()));

        handle.teleport(worldPos, orientation);
        // 运动学驱动：清掉上一子步攒下的速度，避免积分漂移。
        // Kinematic drive: clear the velocities accumulated last substep to avoid
        // integration drift.
        Vector3dc lin = handle.getLinearVelocity();
        Vector3dc ang = handle.getAngularVelocity();
        handle.addLinearAndAngularVelocity(
            new Vector3d(-lin.x(), -lin.y(), -lin.z()),
            new Vector3d(-ang.x(), -ang.y(), -ang.z()));
        sub.updateLastPose();
    }

    /** 核心所在子级的朝向（核心在普通世界 = 单位四元数）。/ The orientation of the
     *  sub-level containing the hub (identity when the hub sits in the ordinary world). */
    private Quaterniond hubFrame() {
        Level level = hub.getLevel();
        if (level == null) return new Quaterniond();
        var containing = dev.ryanhcode.sable.companion.SableCompanion.INSTANCE
            .getContaining(level, hub.getBlockPos());
        if (containing == null) return new Quaterniond();
        return new Quaterniond(containing.logicalPose().orientation());
    }

    /** 核心的世界中心（在子级里时经 Sable 投影出世界坐标）。/ The hub's world centre
     *  (projected out of the sub-level when it sits inside one). */
    private Vector3d hubWorldCenter() {
        Level level = hub.getLevel();
        Vector3d local = JOMLConversion.atCenterOf(hub.getBlockPos());
        local.y += 0.6;
        if (level == null) return local;
        return dev.ryanhcode.sable.companion.SableCompanion.INSTANCE
            .projectOutOfSubLevel(level, local, new Vector3d());
    }

    private Vector3d hubRootWorld(BladeBase base) {
        double psi = hub.rotorAngleRadians() + base.mountAngle;
        Vector3d radial = new Vector3d(Math.cos(psi) * base.radius, 0.0,
            Math.sin(psi) * base.radius);
        hubFrame().transform(radial);
        return hubWorldCenter().add(radial);
    }

    private static ServerSubLevel resolve(ServerLevel level, BladeBase base) {
        if (base.subLevelId == null) return null;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return null;
        if (container.getSubLevel(base.subLevelId) instanceof ServerSubLevel sub && !sub.isRemoved())
            return sub;
        return null;
    }

    // ── 结构快照 / structure snapshots ──

    private static CompoundTag capture(ServerLevel level, ServerSubLevel sub, BladeBase base) {
        var bounds = sub.getPlot().getBoundingBox();
        int sx = bounds.maxX() - bounds.minX() + 1;
        int sy = bounds.maxY() - bounds.minY() + 1;
        int sz = bounds.maxZ() - bounds.minZ() + 1;
        if (sx <= 0 || sy <= 0 || sz <= 0) return new CompoundTag();
        if (sx > BladeBase.MAX_STRUCTURE_AXIS || sy > BladeBase.MAX_STRUCTURE_AXIS
            || sz > BladeBase.MAX_STRUCTURE_AXIS) {
            // 超限结构不落快照（宁拒绝不截断）；返回空 = 无结构。
            // Oversized structures are refused rather than truncated; empty = no
            // structure.
            return new CompoundTag();
        }
        countRequired(level, bounds, base);

        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, new net.minecraft.core.BlockPos(bounds.minX(), bounds.minY(), bounds.minZ()),
            new net.minecraft.core.Vec3i(sx, sy, sz), true, Blocks.AIR);
        return template.save(new CompoundTag());
    }

    /** 建区块（幂等：已存在的跳过；newEmptyChunk 对重复创建会抛异常）。
     *  Creates a chunk (idempotent: existing ones are skipped; newEmptyChunk throws on a
     *  duplicate).
     *  @param plot 绘图 / the plot
     *  @param global 全局区块坐标 / the global chunk position */
    private static void ensureChunk(ServerLevelPlot plot, ChunkPos global) {
        if (plot.getChunkHolder(plot.toLocal(global)) == null) plot.newEmptyChunk(global);
    }

    private static void preCreateChunks(ServerLevelPlot plot, BoundingBox box) {
        ChunkPos center = plot.getCenterChunk();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++)
                ensureChunk(plot, new ChunkPos(center.x + cx, center.z + cz));
    }

    /**
     * 删除一个底座（仅未组装且无结构——带结构的叶片不能删除，先收回/清空）。
     * <p>Deletes one base (only while retracted and structure-free — a blade with a
     * structure cannot be deleted; retract/clear it first).</p>
     *
     * @param index 底座序位 / the base index
     * @return 删除成功 / whether deletion succeeded
     */
    public boolean deleteBase(int index) {
        if (index < 0 || index >= bases.size()) return false;
        BladeBase base = bases.get(index);
        if (base.assembled || base.hasStructure()) return false;
        bases.remove(index);
        respace();
        hub.setChanged();
        return true;
    }

    /**
     * 调整一个底座的位置：半径 + 安装方位角（绝对角度，弧度）。
     * <p>Adjusts one base's position: radius + mount azimuth (absolute, radians).</p>
     *
     * @param index 底座序位 / the base index
     * @param radius 半径（方块，1..8）/ the radius (1..8 blocks)
     * @param mountAngle 安装方位角（弧度）/ the mount azimuth (radians)
     */
    public void moveBase(int index, double radius, double mountAngle) {
        if (index < 0 || index >= bases.size()) return;
        BladeBase base = bases.get(index);
        base.radius = Math.max(1.0, Math.min(8.0, radius));
        base.mountAngle = mountAngle;
        hub.setChanged();
    }

    private void respace() {
        int n = bases.size();
        for (int i = 0; i < n; i++) bases.get(i).mountAngle = CyclicPitchMath.mountAzimuth(i, n);
    }

    /** 重新统计每个已组装底座的结构消耗（打印需求；玩家在底座上加/拆方块后需刷新）。
     *  Recounts every assembled base's structure consumables (printing requirements;
     *  refresh after players add/remove blocks on a base).
     *  @return 是否有刷新 / whether anything was refreshed */
    public boolean refreshRequirements() {
        if (!(hub.getLevel() instanceof ServerLevel level)) return false;
        boolean any = false;
        for (BladeBase base : bases) {
            if (!base.assembled) continue;
            ServerSubLevel sub = resolve(level, base);
            if (sub == null) continue;
            countRequired(level, sub.getPlot().getBoundingBox(), base);
            any = true;
        }
        return any;
    }

    private static void countRequired(ServerLevel level, dev.ryanhcode.sable.companion.math.BoundingBox3ic bounds,
                                      BladeBase base) {
        java.util.Map<net.minecraft.world.item.Item, Integer> counts = new java.util.HashMap<>();
        for (int x = bounds.minX(); x <= bounds.maxX(); x++)
            for (int y = bounds.minY(); y <= bounds.maxY(); y++)
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    var state = level.getBlockState(new net.minecraft.core.BlockPos(x, y, z));
                    var item = state.getBlock().asItem();
                    if (item == net.minecraft.world.item.Items.AIR) continue;
                    counts.merge(item, 1, Integer::sum);
                }
        base.required.clear();
        base.required.addAll(counts.entrySet().stream()
            .map(e -> new net.minecraft.world.item.ItemStack(e.getKey(), e.getValue()))
            .toList());
    }

    // ── NBT ──

    /** 写底座表 NBT。/ Writes the base table.
     *  @param tag 目标标签 / the destination tag */
    public void save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (BladeBase base : bases) {
            CompoundTag one = new CompoundTag();
            base.save(one);
            list.add(one);
        }
        tag.put("Bases", list);
    }

    /** 读底座表 NBT（保存时的布局优先；缺省按当前数量重建）。/ Reads the base table
     *  (the saved layout wins; otherwise rebuilds from the current count).
     *  @param tag 源标签 / the source tag */
    public void load(CompoundTag tag) {
        bases.clear();
        if (tag.contains("Bases", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Bases", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) bases.add(BladeBase.load(list.getCompound(i)));
        }
        if (bases.isEmpty()) ensureCount(4);
    }

    /** 客户端同步（只发元数据，不发结构快照）。/ Client sync (metadata only, never the
     *  structure snapshots).
     *  @param tag 目标标签 / the destination tag */
    public void writeClient(CompoundTag tag) {
        ListTag list = new ListTag();
        for (BladeBase base : bases) {
            CompoundTag one = new CompoundTag();
            one.putBoolean("Assembled", base.assembled);
            one.putBoolean("HasStructure", base.hasStructure());
            one.putDouble("Radius", base.radius);
            one.putDouble("Mount", base.mountAngle);
            list.add(one);
        }
        tag.put("Bases", list);
    }

    /** 客户端读元数据（结构快照不外发）。/ Reads the client metadata (snapshots stay
     *  server-side).
     *  @param tag 源标签 / the source tag */
    public void loadClient(CompoundTag tag) {
        if (!tag.contains("Bases", Tag.TAG_LIST)) return;
        ListTag list = tag.getList("Bases", Tag.TAG_COMPOUND);
        while (bases.size() < list.size()) bases.add(new BladeBase(0));
        while (bases.size() > list.size()) bases.remove(bases.size() - 1);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            BladeBase base = bases.get(i);
            base.assembled = one.getBoolean("Assembled");
            base.radius = one.getDouble("Radius");
            base.mountAngle = one.getDouble("Mount");
        }
    }
}
