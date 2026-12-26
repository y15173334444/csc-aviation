package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.Removal;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import io.github.y15173334444.csc_aviation.rotor.RotorPhysics;
import io.github.y15173334444.csc_aviation.rotor.RotorPhysics.PlateLink;
import net.minecraft.core.BlockPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.denied;

/** 桨叶地块的 +X 永远朝外，变距和装配方位均由地块姿态决定。
 *  Local +X faces outwards. The blade plot supplies both azimuth and pitch. */
public final class BladePlateBlock extends Block implements IWrenchable {
    private static final VoxelShape FACE = box(12.1, 0, 0, 16, 16, 16);
    private static final VoxelShape COLLISION = box(12, 3, 3, 16, 13, 13);

    public BladePlateBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FACE;
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return FACE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISION;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        if (level instanceof ServerLevel server) {
            var link = RotorPhysics.plateOwner(server, pos);
            if (link != null) return new ItemStack(link.hub().getBlockState().getBlock());
        }
        return new ItemStack(RotorPhysics.isClientCoaxialPlate(level, pos)
            ? Aviation.COAXIAL_ROTOR_ITEM.get() : Aviation.CYCLIC_ROTOR_ITEM.get());
    }

    private static boolean remove(ServerLevel level, BlockPos pos, Player player, Removal path) {
        PlateLink link = RotorPhysics.plateOwner(level, pos);
        if (link == null) {
            if (!RotorBaseManager.isLoosePlate(level, pos)) return false;
            if (path == Removal.WRENCH && denied(level, pos, player)) return false;
            return level.getBlockState(pos).is(Aviation.BLADE_BASE.get())
                && RotorBaseManager.isLoosePlate(level, pos) && level.destroyBlock(pos, false);
        }
        // 镐挖已触发薄片事件。扳手还要检查薄片本身。两种路径都须尊重核心所在地的保护。
        // Mining already checked the plate. Check both positions for a wrench, and always protect the hub.
        if (player != null && ((path == Removal.WRENCH && denied(level, pos, player))
            || denied(level, link.hub().getBlockPos(), player))) return false;
        if (!level.getBlockState(pos).is(Aviation.BLADE_BASE.get())
            || !link.equals(RotorPhysics.plateOwner(level, pos))) return false;
        return CyclicRotorBlock.removeLinked(level, link.hub(), player, path, pos);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        if (!(level instanceof ServerLevel server)) return false;
        return remove(server, pos, player, willHarvest && !player.isCreative() ? Removal.HARVEST : Removal.DISCARD);
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        return context.getPlayer() != null && remove(server, context.getClickedPos(), context.getPlayer(), Removal.WRENCH)
            ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (level instanceof ServerLevel server) remove(server, pos, null, Removal.HARVEST);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (moving || next.is(this) || !(level instanceof ServerLevel server) || server.restoringBlockSnapshots) return;
        var link = RotorPhysics.plateOwner(server, pos, true);
        if (link == null) return;
        // 命令替换时区块尚在写入。等 Sable 更新质量后再处理，不能在写入过程中销毁地块。
        // Commands can bypass player hooks. Finish the block write before removing its plot.
        var root = pos.immutable();
        var host = server.getServer();
        host.tell(new TickTask(host.getTickCount(), () -> finishReplacement(server, root, link)));
    }

    private static void finishReplacement(ServerLevel level, BlockPos pos, PlateLink link) {
        var hub = link.hub();
        if (hub.isRemoved() || !hub.bases().bases().contains(link.base())) return;
        if (link.blade().isRemoved()) {
            // 空地块已被 Sable 清理。不可拆除之后重新组装的另一片。
            // Sable removes empty plots. Never follow a slot into a different assembly.
            if (link.base().assembled) {
                if (!link.equals(RotorPhysics.plateOwner(level, pos, true))) return;
                hub.bases().onDestroyed(link.blade().getUniqueId());
            }
            if (link.base().hasStructure()) return;
        } else {
            if (!link.equals(RotorPhysics.plateOwner(level, pos))) return;
            var replacement = level.getBlockState(pos);
            if (replacement.is(Aviation.BLADE_BASE.get())) return;
            // 留住新方块及所在载荷，避免还原薄片时覆盖它。
            // Detach a replaced root as a free body instead of overwriting its new block.
            if (!replacement.isAir()) hub.bases().onDestroyed(link.blade().getUniqueId());
        }
        CyclicRotorBlock.removeLinked(level, hub, null, Removal.HARVEST, pos);
    }
}
