package io.github.y15173334444.csc_aviation.bearing;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 只有本体确认移除、子级暂时不可用时才记账。不能仅因找不到本体就拆掉薄片。
 * Persist confirmed removals while their plot is unavailable. A missing owner alone proves nothing.
 */
final class BearingReleases extends SavedData {
    private final Map<UUID, UUID> pending = new HashMap<>();

    static BearingReleases get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
            new Factory<>(BearingReleases::new, BearingReleases::load, null), "csc_aviation_bearing_releases");
    }

    void defer(UUID body, UUID binding) {
        pending.put(body, binding);
        setDirty();
    }

    void finish(ServerLevel level, SubLevelContainer container) {
        if (pending.isEmpty()) return;
        for (var pair : Map.copyOf(pending).entrySet()) {
            UUID id = pair.getKey();
            if (!(container.getSubLevel(id) instanceof ServerSubLevel plate) || plate.isRemoved()) continue;
            // 绝不跟随旧坐标或新绑定。 / Never follow a recycled address or a different binding.
            if (BearingAssembly.matchesKey(plate, pair.getValue())
                && !BearingAssembly.releasePlate(level, plate, pair.getValue())) continue;
            pending.remove(id, pair.getValue());
            setDirty();
        }
    }

    private static BearingReleases load(CompoundTag tag, HolderLookup.Provider provider) {
        var data = new BearingReleases();
        for (var row : tag.getList("Pairs", Tag.TAG_COMPOUND)) {
            var pair = (CompoundTag) row;
            if (pair.hasUUID("Body") && pair.hasUUID("Binding"))
                data.pending.put(pair.getUUID("Body"), pair.getUUID("Binding"));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        var pairs = new ListTag();
        pending.forEach((id, binding) -> {
            var pair = new CompoundTag();
            pair.putUUID("Body", id);
            pair.putUUID("Binding", binding);
            pairs.add(pair);
        });
        tag.put("Pairs", pairs);
        return tag;
    }
}
