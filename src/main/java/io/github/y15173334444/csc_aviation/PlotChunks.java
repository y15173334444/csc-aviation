package io.github.y15173334444.csc_aviation;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import io.github.y15173334444.csc_aviation.mixin.ServerChunkCacheAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** 复用 Sable 地块时先校验区块归属与缓存。 / Verify plot ownership and chunk caches before writing. */
public final class PlotChunks {
    private PlotChunks() {}

    public static boolean prepare(ServerLevel level, ServerLevelPlot plot, BlockPos offset, Vec3i size) {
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
