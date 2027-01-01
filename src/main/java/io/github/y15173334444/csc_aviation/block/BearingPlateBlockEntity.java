package io.github.y15173334444.csc_aviation.block;

import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import io.github.y15173334444.csc_aviation.Aviation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** 薄片只记录反向加载依赖，控制权归本体。 / A reverse loading dependency, never a second controller. */
public final class BearingPlateBlockEntity extends BlockEntity implements BlockEntitySubLevelActor {
    private UUID carrier;

    public BearingPlateBlockEntity(BlockPos pos, BlockState state) {
        super(Aviation.BEARING_PLATE_BE.get(), pos, state);
    }

    public void follow(ServerSubLevel parent) {
        UUID next = parent == null ? null : parent.getUniqueId();
        if (!Objects.equals(carrier, next)) {
            carrier = next;
            setChanged();
        }
    }

    @Override
    public Iterable<SubLevel> sable$getLoadingDependencies() {
        if (carrier == null || !(level instanceof ServerLevel server)) return List.of();
        var container = SubLevelContainer.getContainer(server);
        SubLevel parent = container == null ? null : container.getSubLevel(carrier);
        return parent == null || parent.isRemoved() ? List.of() : List.of(parent);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (carrier != null) tag.putUUID("BearingCarrier", carrier);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        carrier = tag.hasUUID("BearingCarrier") ? tag.getUUID("BearingCarrier") : null;
    }
}
