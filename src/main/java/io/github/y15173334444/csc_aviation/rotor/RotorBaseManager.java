package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 每个底座独立持有一个子级或一份模板。批量操作先准备全部数据再移交所有权。
 * <p>Each base owns one sub-level or one template. Prepare a whole batch before transferring ownership.</p>
 */
public final class RotorBaseManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("csc_aviation");
    private static final String BINDING_KEY = "csc_aviation:blade_binding";
    /** 侧栏底座上限。/ Maximum number of blade bases. */
    public static final int MAX_BASES = 8;

    private final CyclicRotorBlockEntity hub;
    private final int layers;
    private final List<BladeBase> bases = new ArrayList<>();
    private final List<BladeBase> view = Collections.unmodifiableList(bases);

    public RotorBaseManager(CyclicRotorBlockEntity hub, int count) {
        this(hub, count, false);
    }

    public RotorBaseManager(CyclicRotorBlockEntity hub, int count, boolean coaxial) {
        this.hub = hub;
        this.layers = coaxial ? 2 : 1;
        if (!ensureCount(count)) throw new IllegalArgumentException("Invalid blade count: " + count);
    }

    /** 先下后上，整机收起、存档和打印共用这一份列表。 / Lower then upper, shared by packing, saves and printing. */
    public List<BladeBase> bases() {
        return view;
    }

    /** 每层配置数量，包含收起的底座。 / Mounts per disk, including retracted blades. */
    public int count() {
        return bases.size() / layers;
    }

    public List<BladeBase> layer(int layer) {
        if (layer < 0 || layer >= layers) throw new IndexOutOfBoundsException(layer);
        return view.subList(layer * count(), (layer + 1) * count());
    }

    /** 缩量时先校验两层，再一起改动。 / Check every affected slot before resizing either disk. */
    public boolean ensureCount(int wanted) {
        if (wanted < 1 || wanted > MAX_BASES) return false;
        int old = count();
        if (wanted == old) return true;
        if (wanted < old) {
            for (int layer = 0; layer < layers; layer++)
                if (!layer(layer).subList(wanted, old).stream().allMatch(BladeBase::deletable)) return false;
        }
        // 倒序操作，旧层起点保持有效。 / Work backwards so the old offsets stay valid.
        for (int layer = layers - 1; layer >= 0; layer--) {
            int start = layer * old;
            if (wanted < old) bases.subList(start + wanted, start + old).clear();
            else for (int i = old; i < wanted; i++) bases.add(start + i, new BladeBase(0, layer));
        }
        respace();
        return true;
    }

    public boolean canDelete(int index) {
        if (!validIndex(index) || count() <= 1) return false;
        int slot = index % count();
        for (int i = slot; i < bases.size(); i += count())
            if (!bases.get(i).deletable()) return false;
        return true;
    }

    /** 共轴删除同号的一对空底座。 / Delete an empty matched pair on a coaxial hub. */
    public boolean deleteBase(int index) {
        if (!canDelete(index)) return false;
        int old = count();
        for (int layer = layers - 1; layer >= 0; layer--) bases.remove(layer * old + index % old);
        respace();
        if (hub != null) hub.setChanged();
        return true;
    }

    /** 调整安装方位角（弧度）。/ Set the mount azimuth in radians. */
    public boolean setMountAngle(int index, double mountAngle) {
        if (!validIndex(index) || !Double.isFinite(mountAngle)) return false;
        bases.get(index).mountAngle = CyclicPitchMath.normalizeRadians(mountAngle);
        if (hub != null) hub.setChanged();
        return true;
    }

    private boolean validIndex(int index) {
        return index >= 0 && index < bases.size();
    }

    private void respace() {
        for (int layer = 0; layer < layers; layer++)
            for (int i = 0; i < count(); i++)
                bases.get(layer * count() + i).mountAngle =
                    CyclicPitchMath.mountAzimuth(i, count()) + layer * Math.PI / count();
    }

    /** 从核心服务端 tick 调用，绝不在物理子步、卸载依赖查询或预览世界中写方块。
     *  Run from the server hub tick, never a physics substep, dependency lookup or preview. */
    public void migrateLoadedBlades(ServerLevel level) {
        if (level == null || hub.getLevel() != level || hub.isRemoved() || !level.getServer().isSameThread()) return;
        for (BladeBase base : bases) {
            if (!base.needsPlateMigration || base.binding == null) continue;
            ServerSubLevel sub = resolveLoaded(level, base);
            if (sub == null) continue;
            var migration = BladeSnapshot.migrateLivePlate(level, sub.getPlot());
            if (migration == BladeSnapshot.Migration.RETRY) continue;
            base.needsPlateMigration = false;
            if (migration == BladeSnapshot.Migration.REBUILD && retract(level, List.of(base))) {
                // 放置失败时仍由核心保管完整快照。 / A failed restore leaves the snapshot in the hub.
                assemble(level, List.of(base));
                hub.layoutChanged();
            }
        }
    }

    /** 组装指定底座。/ Assemble one base. */
    public boolean assemble(int index, ServerLevel level) {
        return validIndex(index) && assemble(level, List.of(bases.get(index)));
    }

    /** 只操作指定桨盘。 / Only operate on the requested disk. */
    public boolean assembleLayer(int layer, ServerLevel level) {
        return layer >= 0 && layer < layers && assemble(level, layer(layer));
    }

    public boolean retractLayer(int layer, ServerLevel level) {
        return layer >= 0 && layer < layers && retract(level, layer(layer));
    }

    /** 组装全部底座。/ Assemble all bases. */
    public boolean assembleAll(ServerLevel level) {
        return assemble(level, bases);
    }

    private record Mount(BladeBase base, ServerSubLevel sub, UUID binding) {}

    private boolean assemble(ServerLevel level, List<BladeBase> selected) {
        if (level == null || hub.getLevel() != level || hub.isRemoved() || !hub.intact()) return false;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return false;
        List<Mount> pending = new ArrayList<>();
        boolean committed = false;
        try {
            for (BladeBase base : selected) {
                if (base.assembled) {
                    if (resolve(level, base) == null) return false;
                    continue;
                }
                if (base.subLevelId != null) return false;
                var pose = RotorPhysics.initialPose(hub, base);
                if (!pose.position().isFinite() || !pose.orientation().isFinite()) return false;
                if (!(container.allocateNewSubLevel(pose) instanceof ServerSubLevel sub)) return false;
                UUID binding = UUID.randomUUID();
                pending.add(new Mount(base, sub, binding));
                CompoundTag data = sub.getUserDataTag();
                if (data == null) data = new CompoundTag();
                data.putUUID(BINDING_KEY, binding);
                sub.setUserDataTag(data);

                if (!BladeSnapshot.restore(level, sub.getPlot(), base)) return false;
                sub.getPlot().updateBoundingBox();
                var mass = sub.getMassTracker();
                if (mass.isInvalid() || !Double.isFinite(mass.getMass()) || mass.getCenterOfMass() == null
                    || !mass.getCenterOfMass().isFinite() || !RotorPhysics.place(hub, base, sub)) return false;
                sub.updateLastPose();
                sub.updateBoundingBox();
            }
            for (Mount mount : pending) {
                BladeBase base = mount.base();
                base.subLevelId = mount.sub().getUniqueId();
                base.binding = mount.binding();
                base.renderRoot = mount.sub().getPlot().getCenterBlock();
                base.assembled = true;
                base.structure = null;
                base.offset = BlockPos.ZERO;
            }
            committed = true;
            if (!pending.isEmpty()) {
                // 同刻放置并组装时，方块实体的 onLoad 可能晚于第一个物理子步。
                // Assembly can precede onLoad. Include the new hub in the very first physics step.
                RotorPhysics.register(hub);
                hub.setChanged();
            }
            return true;
        } catch (RuntimeException failure) {
            LOGGER.warn("Failed to assemble rotor at {}", hub.getBlockPos(), failure);
            return false;
        } finally {
            // 失败仅撤销本次新建的子级，原模板与已组装的其他叶片均不变。
            // Roll back only newly allocated plots. Original templates and existing blades are untouched.
            if (!committed) for (Mount mount : pending) {
                ServerSubLevel sub = mount.sub();
                if (container.getSubLevel(sub.getUniqueId()) == sub)
                    container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            }
        }
    }

    /** 收起指定底座。/ Retract one base. */
    public boolean retract(int index, ServerLevel level) {
        return validIndex(index) && retract(level, List.of(bases.get(index)));
    }

    /** 收起全部底座。/ Retract all bases. */
    public boolean retractAll(ServerLevel level) {
        return retract(level, bases);
    }

    private record Retraction(BladeBase base, ServerSubLevel sub, BladeSnapshot snapshot) {}

    private boolean retract(ServerLevel level, List<BladeBase> selected) {
        if (level == null || hub.getLevel() != level) return false;
        List<Retraction> pending = new ArrayList<>();
        try {
            for (BladeBase base : selected) {
                if (!base.assembled) continue;
                ServerSubLevel sub = resolve(level, base);
                if (sub == null) return false;
                BladeSnapshot snapshot = BladeSnapshot.capture(level, sub, base.binding == null);
                if (snapshot == null) return false;
                pending.add(new Retraction(base, sub, snapshot));
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            LOGGER.warn("Failed to capture rotor at {}", hub.getBlockPos(), failure);
            return false;
        }
        if (pending.isEmpty()) return true;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return false;
        for (Retraction retraction : pending) {
            if (resolve(level, retraction.base()) != retraction.sub()) return false;
        }
        for (Retraction retraction : pending) {
            BladeBase base = retraction.base();
            ServerSubLevel sub = retraction.sub();
            // removeSubLevel 同步通知观察者，先解绑以保住刚写好的快照。
            // Removal observers run synchronously. Unbind before publishing the snapshot.
            UUID binding = base.binding;
            base.unbind();
            base.structure = retraction.snapshot().template();
            base.offset = retraction.snapshot().offset();
            try {
                container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
            } catch (RuntimeException failure) {
                // 仍在容器中的活子级拥有数据，绝不同时留下可再次放置的模板。
                // A surviving live plot owns its contents. Do not leave a second restorable copy.
                if (container.getSubLevel(sub.getUniqueId()) == sub && !sub.isRemoved()) {
                    base.assembled = true;
                    base.subLevelId = sub.getUniqueId();
                    base.binding = binding;
                    base.structure = null;
                    base.offset = BlockPos.ZERO;
                }
                hub.setChanged();
                LOGGER.warn("Failed to remove blade {}", sub.getUniqueId(), failure);
                return false;
            }
        }
        hub.setChanged();
        return true;
    }

    /**
     * 仅查已加载映射与配对标记，用于卸载依赖。旧存档还须在操作前核实底座。
     * <p>Lookup for loading dependencies only. No block or chunk access, even for legacy saves.</p>
     */
    public static ServerSubLevel resolveLoaded(ServerLevel level, BladeBase base) {
        return resolveBinding(level, base, false);
    }

    /** 可单独清理的旧梁残块。配对根即便暂时找不到核心也不能拆散。
     *  A missing hub alone never makes a paired root safe to discard. */
    public static boolean isLoosePlate(ServerLevel level, BlockPos pos) {
        var sub = SableCompanion.INSTANCE.getContaining(level, pos);
        if (!(sub instanceof ServerSubLevel blade) || !pos.equals(blade.getPlot().getCenterBlock())) return true;
        var data = blade.getUserDataTag();
        return data == null || !data.contains(BINDING_KEY);
    }

    // 最后一块被写成空气时，Sable 先标为移除再调用方块的 onRemove，仅该回调可查待移除的映射。
    // When the last block becomes air, Sable marks its plot before onRemove. Only that hook may inspect it.
    static ServerSubLevel resolveBinding(ServerLevel level, BladeBase base, boolean removingPlate) {
        if (!base.assembled || base.subLevelId == null || level == null) return null;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(base.subLevelId) instanceof ServerSubLevel sub)
            || !removingPlate && sub.isRemoved()) return null;
        CompoundTag data = sub.getUserDataTag();
        if (base.binding != null)
            return data != null && data.hasUUID(BINDING_KEY) && base.binding.equals(data.getUUID(BINDING_KEY))
                ? sub : null;

        return data == null || !data.contains(BINDING_KEY) ? sub : null;
    }

    /** 物理与收起操作额外核实旧版白混凝土底座。/ Verify unpaired legacy spars before driving or removing. */
    public static ServerSubLevel resolve(ServerLevel level, BladeBase base) {
        ServerSubLevel sub = resolveLoaded(level, base);
        if (sub == null || base.binding != null) return sub;
        var plot = sub.getPlot();
        var chunk = plot.getChunk(plot.toLocal(plot.getCenterChunk()));
        if (chunk == null) return null;
        BlockPos root = plot.getCenterBlock();
        for (int x = 0; x < BladeBase.LEGACY_LENGTH; x++) {
            if (!chunk.getBlockState(root.offset(x, 0, 0)).is(Blocks.WHITE_CONCRETE)) return null;
        }
        return sub;
    }

    /** 只接收 Sable 的永久移除通知。/ Called only for confirmed permanent removals. */
    public boolean onDestroyed(UUID id) {
        if (id == null) return false;
        for (BladeBase base : bases) {
            if (!id.equals(base.subLevelId)) continue;
            base.unbind();
            hub.setChanged();
            return true;
        }
        return false;
    }

    /** 完整世界存档。/ Save world data. */
    public void save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (BladeBase base : bases) {
            CompoundTag one = new CompoundTag();
            base.save(one);
            list.add(one);
        }
        tag.put("Bases", list);
    }

    /** 恢复存档，重复 UUID 仅首个底座可保留。/ Retain only the first reference to each UUID. */
    public void load(CompoundTag tag) {
        bases.forEach(BladeBase::releaseContacts);
        bases.clear();
        ListTag list = tag.getList("Bases", Tag.TAG_COMPOUND);
        Set<UUID> seen = new HashSet<>();
        int slots = Math.min(MAX_BASES, (list.size() + layers - 1) / layers);
        for (int i = 0; i < slots * layers; i++) {
            BladeBase base = BladeBase.load(list.getCompound(i), i / slots);
            if (base.subLevelId != null && !seen.add(base.subLevelId)) base.unbind();
            bases.add(base);
        }
        if (bases.isEmpty()) ensureCount(4);
    }

    /** 用最新安装角和已核价模板生成蓝图。/ Combine current mount angles with the priced templates. */
    public boolean copyPrintableLayout(CompoundTag tag, CompoundTag printable) {
        ListTag list = printable.getList("Bases", Tag.TAG_COMPOUND);
        if (list.size() != bases.size()) return false;
        for (int i = 0; i < bases.size(); i++) {
            if (bases.get(i).assembled || bases.get(i).hasStructure() != list.getCompound(i).contains("Structure"))
                return false;
        }
        ListTag copy = new ListTag();
        for (int i = 0; i < bases.size(); i++) {
            CompoundTag one = new CompoundTag();
            bases.get(i).writeLayout(one);
            CompoundTag source = list.getCompound(i);
            if (source.contains("Structure")) one.put("Structure", source.get("Structure").copy());
            if (source.contains("Offset")) one.put("Offset", source.get("Offset").copy());
            copy.add(one);
        }
        tag.put("Bases", copy);
        return true;
    }

    /** 只发渲染定位，子级的实时姿态由 Sable 插值。 / Send only the anchor. Sable interpolates the blade. */
    public void writeClient(CompoundTag tag) {
        ListTag list = new ListTag();
        for (BladeBase base : bases) {
            CompoundTag one = new CompoundTag();
            base.writeLayout(one);
            one.putBoolean("HasStructure", base.hasStructure());
            if (base.assembled && hub != null && hub.getLevel() instanceof ServerLevel server) {
                var blade = resolveLoaded(server, base);
                if (blade != null) one.putLong("RenderRoot", blade.getPlot().getCenterBlock().asLong());
            }
            list.add(one);
        }
        tag.put("Bases", list);
    }

    /** 从服务端标记更新侧栏，不推断结构内容。/ Read sidebar flags without inferring contents. */
    public void loadClient(CompoundTag tag) {
        ListTag list = tag.getList("Bases", Tag.TAG_COMPOUND);
        if (list.isEmpty() || list.size() > layers * MAX_BASES || list.size() % layers != 0) return;
        int slots = list.size() / layers;
        bases.clear();
        for (int i = 0; i < list.size(); i++)
            bases.add(BladeBase.readLayout(list.getCompound(i), true, i / slots));
    }
}
