package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.mixin.ServerChunkCacheAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashSet;

/**
 * 跨地块方块快照。null 表示捕获失败，EMPTY 表示只有内置底座。
 * <p>Cross-plot block snapshot. A failed capture returns null, an empty base returns EMPTY.</p>
 */
record BladeSnapshot(CompoundTag template, BlockPos offset) {
    private static final BladeSnapshot EMPTY = new BladeSnapshot(null, BlockPos.ZERO);

    // 分批放置时抑制邻居更新与掉落，避免未复原的支撑方块使附件提前掉落。
    // Preserve supported blocks while their neighbours are still being placed.
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    static BladeSnapshot capture(ServerLevel level, ServerSubLevel sub, boolean legacy)
            throws ReflectiveOperationException {
        ServerLevelPlot plot = sub.getPlot();
        // Sable 1.2.2 返回 ObjectCollection，2.x 返回 Collection，不能绑定 JVM 的具体返回类型。
        // The return descriptor changed from ObjectCollection to Collection in Sable 2.x.
        Object moving = ServerLevelPlot.class.getMethod("getContraptions").invoke(plot);
        if (!(moving instanceof Collection<?> contraptions) || !contraptions.isEmpty()) return null;
        plot.updateBoundingBox();
        var bounds = plot.getBoundingBox();
        if (bounds == BoundingBox3i.EMPTY)
            return plot.getChunk(plot.toLocal(plot.getCenterChunk())) == null ? null : EMPTY;
        BlockPos min = new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ());
        BlockPos offset = min.subtract(plot.getCenterBlock());
        int sx = bounds.maxX() - min.getX() + 1;
        int sy = bounds.maxY() - min.getY() + 1;
        int sz = bounds.maxZ() - min.getZ() + 1;
        if (!BladeBase.validDimensions(offset, sx, sy, sz)) return null;

        StructureTemplate template = new StructureTemplate();
        // Sable 在移除时已迁出实体，只捕获方块及其 BE。
        // Sable ejects entities on removal. Capture only blocks and block entities.
        template.fillFromWorld(level, min, new Vec3i(sx, sy, sz), false, Blocks.AIR);
        CompoundTag data = template.save(new CompoundTag());
        return normalize(data, offset, legacy);
    }

    /** 仅整理私有快照。 / Normalize a private copy. */
    static BladeSnapshot normalize(CompoundTag data, BlockPos offset, boolean legacy) {
        if (!BladeBase.validStructure(data, offset, true)) return null;
        ListTag palette = data.getList("palette", Tag.TAG_COMPOUND);
        ListTag blocks = data.getList("blocks", Tag.TAG_COMPOUND);
        CompoundTag[] slots = new CompoundTag[BladeBase.LEGACY_LENGTH];
        for (Tag row : blocks) {
            CompoundTag block = (CompoundTag) row;
            int slot = BladeBase.legacySlot(offset, block.getList("pos", Tag.TAG_INT));
            if (slot >= 0) slots[slot] = block;
        }
        CompoundTag root = slots[0];
        int plate = -1;
        for (int i = 0; i < palette.size(); i++) {
            if (BladeBase.PREFAB_BLOCK.equals(palette.getCompound(i).getString("Name"))) plate = i;
        }
        if (root != null && root.getInt("state") != plate) {
            // 只识别无偏移旧档的完整白混凝土排。缺格、同色载荷或已占用的根都不能当预制件删除。
            // Only a complete, pre-offset concrete row is integral. Never consume an occupied root or white cargo.
            int white = root.getInt("state");
            CompoundTag state = palette.getCompound(white);
            if (!legacy || plate >= 0 || state.size() != 1
                || !"minecraft:white_concrete".equals(state.getString("Name"))) return null;
            for (CompoundTag slot : slots)
                if (slot == null || slot.size() != 2 || slot.getInt("state") != white) return null;
            CompoundTag replacement = new CompoundTag();
            replacement.putString("Name", BladeBase.PREFAB_BLOCK);
            long uses = blocks.stream().filter(row -> ((CompoundTag) row).getInt("state") == white).count();
            if (uses == slots.length) {
                plate = white;
                palette.set(white, replacement);
            } else {
                plate = palette.size();
                palette.add(replacement);
                for (CompoundTag slot : slots) slot.putInt("state", plate);
            }
        }
        if (plate < 0) return new BladeSnapshot(data, offset);
        BitSet removed = new BitSet(slots.length);
        for (int x = 1; x < slots.length; x++) {
            CompoundTag slot = slots[x];
            if (slot != null && slot.getInt("state") == plate) {
                blocks.remove(slot);
                removed.set(x);
            }
        }
        if (blocks.isEmpty() || root != null && blocks.size() == 1) return EMPTY;
        if (root != null && !removed.isEmpty() && !closeSparGaps(blocks, offset, removed)) return null;
        if (root == null) {
            // 根被强制清空时，剩余载荷可以位于原点之外。移除空调色板项，恢复时单独补根。
            // A forced removal can leave cargo outside the origin. Drop the unused state and restore the root separately.
            palette.remove(plate);
            for (Tag row : blocks) {
                CompoundTag block = (CompoundTag) row;
                int state = block.getInt("state");
                if (state > plate) block.putInt("state", state - 1);
            }
        }
        return new BladeSnapshot(data, offset);
    }

    // 只合拢完全由旧梁占用的列，不压缩玩家结构内部的空隙。按 Sable 的面、棱邻接规则检查连通性。
    // Close only columns occupied solely by the old spar. Check Sable's face and edge connectivity before commit.
    private static boolean closeSparGaps(ListTag blocks, BlockPos offset, BitSet removed) {
        for (Tag row : blocks) {
            int x = offset.getX() + ((CompoundTag) row).getList("pos", Tag.TAG_INT).getInt(0);
            if (x > 0) removed.clear(x);
        }
        var remaining = new HashSet<BlockPos>();
        for (Tag row : blocks) {
            ListTag pos = ((CompoundTag) row).getList("pos", Tag.TAG_INT);
            int x = offset.getX() + pos.getInt(0);
            if (x > 0) {
                int shift = removed.get(0, x).cardinality();
                if (shift > 0) pos.set(0, IntTag.valueOf(pos.getInt(0) - shift));
            }
            remaining.add(offset.offset(pos.getInt(0), pos.getInt(1), pos.getInt(2)));
        }
        var queue = new ArrayDeque<BlockPos>();
        remaining.remove(BlockPos.ZERO);
        queue.add(BlockPos.ZERO);
        while (!queue.isEmpty() && !remaining.isEmpty()) {
            BlockPos p = queue.remove();
            for (BlockPos next : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
                if (p.distManhattan(next) <= 2 && remaining.remove(next)) queue.add(next.immutable());
            }
        }
        return remaining.isEmpty();
    }

    enum Migration { RETRY, DONE, REBUILD }

    /** 旧梁旁有载荷时先收起再组装，避免 Sable 拆出无主子级。
     *  Rebuild loaded legacy spars as a unit so Sable can't split off an orphaned payload. */
    static Migration migrateLivePlate(ServerLevel level, ServerLevelPlot plot) {
        ChunkPos center = plot.getCenterChunk();
        var chunk = plot.getChunk(plot.toLocal(center));
        if (chunk == null || level.getChunk(center.x, center.z) != chunk) return Migration.RETRY;
        BlockPos root = plot.getCenterBlock();
        var plate = Aviation.BLADE_BASE.get();
        if (!chunk.getBlockState(root).is(plate)) return Migration.DONE;
        for (int x = 1; x < BladeBase.LEGACY_LENGTH; x++) {
            BlockPos part = root.east(x);
            if (!chunk.getBlockState(part).is(plate)) continue;
            for (BlockPos pos : BlockPos.betweenClosed(part.offset(-1, -1, -1), part.offset(1, 1, 1))) {
                if (pos.distManhattan(root) <= 1 || pos.distManhattan(part) > 2) continue;
                var state = chunk.getBlockState(pos);
                if (!state.isAir() && !state.is(plate)) return Migration.REBUILD;
            }
        }
        for (int x = 1; x < BladeBase.LEGACY_LENGTH; x++) {
            BlockPos pos = root.offset(x, 0, 0);
            if (chunk.getBlockState(pos).is(plate) && !level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS))
                return Migration.RETRY;
        }
        return Migration.DONE;
    }

    private static boolean placePlate(ServerLevel level, ServerLevelPlot plot) {
        if (!prepareChunks(level, plot, BlockPos.ZERO, new Vec3i(BladeBase.PREFAB_LENGTH, 1, 1))) return false;
        var embedded = plot.getEmbeddedLevelAccessor();
        return embedded.getBlockState(BlockPos.ZERO).isAir()
            && embedded.setBlock(BlockPos.ZERO, Aviation.BLADE_BASE.get().defaultBlockState(), FLAGS);
    }

    static boolean restore(ServerLevel level, ServerLevelPlot plot, BladeBase base) {
        if (!base.hasStructure()) return placePlate(level, plot);

        if (!BladeBase.validStructure(base.structure, base.offset)) return false;
        ListTag palette = base.structure.getList("palette", Tag.TAG_COMPOUND);
        Block[] expected = new Block[palette.size()];
        boolean hasPlate = false;
        for (int i = 0; i < palette.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(palette.getCompound(i).getString("Name"));
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) return false;
            expected[i] = BuiltInRegistries.BLOCK.get(id);
            if (expected[i] == Blocks.AIR) return false;
            if (expected[i] == Aviation.BLADE_BASE.get()) hasPlate = true;
        }

        // 原版会更改部分容器的战利品种子，失败回滚前须保留原 NBT。
        // Vanilla may rewrite container loot seeds. Preserve the original NBT until commit.
        StructureTemplate template = new StructureTemplate();
        CompoundTag copy = base.structure.copy();
        copy.remove("entities");
        template.load(level.holderLookup(Registries.BLOCK), copy);
        if (!prepareChunks(level, plot, base.offset, template.getSize())) return false;
        var embedded = plot.getEmbeddedLevelAccessor();
        if (!hasPlate && !placePlate(level, plot)) return false;
        StructurePlaceSettings settings = new StructurePlaceSettings().setIgnoreEntities(true).setKnownShape(true);
        if (!template.placeInWorld(embedded, base.offset, base.offset, settings, RandomSource.create(), FLAGS))
            return false;

        // placeInWorld 在部分方块写入失败时仍可能返回 true。
        // Vanilla can report success even when individual writes failed.
        ListTag blocks = base.structure.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag entry = blocks.getCompound(i);
            ListTag pos = entry.getList("pos", Tag.TAG_INT);
            BlockPos local = base.offset.offset(pos.getInt(0), pos.getInt(1), pos.getInt(2));
            if (!embedded.getBlockState(local).is(expected[entry.getInt("state")])) return false;
            if (entry.contains("nbt") && embedded.getBlockEntity(local) == null) return false;
        }
        return embedded.getBlockState(BlockPos.ZERO).is(Aviation.BLADE_BASE.get());
    }

    static boolean prepareChunks(ServerLevel level, ServerLevelPlot plot, BlockPos offset, Vec3i size) {
        // getCenterBlock 位于中心区块内的 (+8,+8)，先相加再求区块。
        // Add the center block's in-chunk offset (+8,+8) before converting to global chunks.
        BlockPos min = plot.getCenterBlock().offset(offset);
        BlockPos max = min.offset(size).offset(-1, -1, -1);
        if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)) return false;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return false;
        for (int cx = min.getX() >> 4; cx <= max.getX() >> 4; cx++) {
            for (int cz = min.getZ() >> 4; cz <= max.getZ() >> 4; cz++) {
                ChunkPos global = new ChunkPos(cx, cz);
                if (container.getPlot(global) != plot) return false;
                if (plot.getChunkHolder(plot.toLocal(global)) == null) plot.newEmptyChunk(global);
                // Sable 可在同刻复用已释放的地块，但原版四项缓存仍可能指向旧区块。
                // Sable reuses freed plots immediately, before vanilla forgets the old chunk.
                var expected = plot.getChunk(plot.toLocal(global));
                if (expected == null) return false;
                if (level.getChunk(cx, cz) != expected) {
                    ((ServerChunkCacheAccessor) level.getChunkSource()).cscAviation$clearCache();
                    if (level.getChunk(cx, cz) != expected) return false;
                }
            }
        }
        return true;
    }
}
