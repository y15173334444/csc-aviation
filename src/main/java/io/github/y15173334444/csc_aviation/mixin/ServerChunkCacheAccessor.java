package io.github.y15173334444.csc_aviation.mixin;

import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 仅在同刻复用地块命中旧区块时刷新。 / Invalidate stale chunks on same-tick plot reuse only. */
@Mixin(ServerChunkCache.class)
public interface ServerChunkCacheAccessor {
    @Invoker("clearCache")
    void cscAviation$clearCache();
}
