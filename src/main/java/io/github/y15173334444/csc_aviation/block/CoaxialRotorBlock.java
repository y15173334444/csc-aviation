package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import io.github.y15173334444.csc_aviation.Aviation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

/** 两层共用下方的动力接口、图和存档。 / Both rotors share the lower shaft, graph and saved data. */
public final class CoaxialRotorBlock extends CyclicRotorBlock {
    public CoaxialRotorBlock(Properties properties) {
        super(properties);
    }

    // 原版活塞不能单推上层。Create 移动装置则要能从任一半收集到另一半。
    // Pistons cannot push the casing alone. Create must collect both halves from either end.
    public static void registerMovementChecks() {
        BlockMovementChecks.registerAttachedCheck((state, level, pos, face) ->
            (face == Direction.UP && state.is(Aviation.COAXIAL_ROTOR.get())
                && level.getBlockState(pos.above()).is(Aviation.COAXIAL_ROTOR_TOP.get())
                || face == Direction.DOWN && state.is(Aviation.COAXIAL_ROTOR_TOP.get())
                && level.getBlockState(pos.below()).is(Aviation.COAXIAL_ROTOR.get()))
                ? CheckResult.SUCCESS : CheckResult.PASS);
        BlockMovementChecks.registerMovementAllowedCheck((state, level, pos) ->
            state.is(Aviation.COAXIAL_ROTOR_TOP.get()) && level.getBlockState(pos.below()).is(Aviation.COAXIAL_ROTOR.get())
                ? CheckResult.SUCCESS : CheckResult.PASS);
    }

    private static BlockState top(BlockState lower) {
        return Aviation.COAXIAL_ROTOR_TOP.get().defaultBlockState().setValue(FACING, lower.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos above = context.getClickedPos().above();
        if (level.isOutsideBuildHeight(above)) return null;
        BlockState old = level.getBlockState(above);
        if (old.hasBlockEntity() || !old.canBeReplaced()
            || !old.canBeReplaced(BlockPlaceContext.at(context, above, Direction.UP))) return null;
        Player player = context.getPlayer();
        if (player != null && (!level.mayInteract(player, above)
            || !player.mayUseItemAt(above, Direction.UP, context.getItemInHand()))) return null;
        BlockState lower = super.getStateForPlacement(context);
        return level.isUnobstructed(top(lower), above, player == null ? CollisionContext.empty() : CollisionContext.of(player))
            ? lower : null;
    }

    // 普通放置在 NeoForge 的双格快照内完成，蓝图大炮也调用 setPlacedBy。
    // Place inside NeoForge's multi-block snapshot. Create's printer calls setPlacedBy too.
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        installTop(level, pos, state);
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (moving || level.restoringBlockSnapshots || !(level instanceof ServerLevel)) return;
        if (!old.is(this)) installTop(level, pos, state);
        else if (old.getValue(FACING) != state.getValue(FACING)
            && level.getBlockState(pos.above()).is(Aviation.COAXIAL_ROTOR_TOP.get()))
            level.setBlock(pos.above(), top(state), UPDATE_CLIENTS);
    }

    private void installTop(Level level, BlockPos pos, BlockState state) {
        BlockPos above = pos.above();
        BlockState old = level.getBlockState(above);
        BlockState next = top(state);
        if (old == next || !level.getBlockState(pos).is(this)) return;
        // 命令或打印可能绕开放置预检，不能覆盖已有实体或方块。
        // Commands and prints can bypass item checks. Keep occupied space intact.
        if (!old.hasBlockEntity() && (old.canBeReplaced() || old.is(next.getBlock()))
            && level.setBlock(above, next, UPDATE_ALL)) return;
        if (level instanceof ServerLevel server) server.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!level.getBlockState(pos.above()).is(Aviation.COAXIAL_ROTOR_TOP.get())
            && level.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub)
            removeLinked(level, hub, null, Removal.HARVEST, pos);
    }

    @Override
    boolean mayBreakCompanion(ServerLevel level, BlockPos pos, Player player, BlockPos clicked) {
        BlockPos above = pos.above();
        return above.equals(clicked) || !level.getBlockState(above).is(Aviation.COAXIAL_ROTOR_TOP.get())
            || !denied(level, above, player);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (!moving && !next.is(this) && level instanceof ServerLevel && !level.restoringBlockSnapshots
            && level.getBlockState(pos.above()).is(Aviation.COAXIAL_ROTOR_TOP.get()))
            level.removeBlock(pos.above(), false);
    }
}
