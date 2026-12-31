package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.Removal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;

import static io.github.y15173334444.csc_aviation.block.CoaxialRotorBlock.matches;
import static io.github.y15173334444.csc_aviation.block.CoaxialRotorBlock.paired;
import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.FACING;
import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.HORIZONTAL;
import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.denied;
import static io.github.y15173334444.csc_aviation.block.RotorMount.outward;

/** 共轴外端无轴、无独立实体、无战利品。 / No outer shaft, block entity or independent loot. */
public final class CoaxialRotorTopBlock extends Block implements IWrenchable, SpecialBlockItemRequirement {
    public CoaxialRotorTopBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HORIZONTAL, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, HORIZONTAL);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return RotorMount.rotate(state, rotation);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return RotorMount.mirror(state, mirror);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(Aviation.COAXIAL_ROTOR_ITEM.get());
    }

    // 大炮从下层一次生成两格，不允许单独打印上层。
    // The lower item places both blocks. Never print a loose upper casing.
    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity be) {
        return ItemRequirement.INVALID;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        BlockPos input = pos.relative(outward(state), -1);
        if (!level.hasChunkAt(input)) return InteractionResult.PASS;
        BlockState lower = level.getBlockState(input);
        return matches(lower, state)
            ? Aviation.COAXIAL_ROTOR.get().useWithoutItem(lower, level, input, player, hit.withPosition(input))
            : InteractionResult.PASS;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos input = context.getClickedPos().relative(outward(state), -1);
        if (!level.hasChunkAt(input)) return InteractionResult.PASS;
        BlockState lower = level.getBlockState(input);
        if (!matches(lower, state)) return InteractionResult.PASS;
        var hit = new BlockHitResult(context.getClickLocation().relative(outward(state), -1),
            context.getClickedFace(), input, context.isInside());
        return Aviation.COAXIAL_ROTOR.get().onWrenched(lower, new UseOnContext(level, context.getPlayer(),
            context.getHand(), context.getItemInHand(), hit));
    }

    private boolean remove(ServerLevel level, BlockPos pos, Player player, Removal path) {
        if (path == Removal.WRENCH && denied(level, pos, player)) return false;
        var state = level.getBlockState(pos);
        if (!state.is(this)) return false;
        BlockPos input = pos.relative(outward(state), -1);
        if (!level.hasChunkAt(input)) return false;
        if (!paired(level.getBlockState(input), state)) return level.destroyBlock(pos, false);
        if (!(level.getBlockEntity(input) instanceof CyclicRotorBlockEntity hub)
            || player != null && denied(level, input, player) || level.getBlockState(pos) != state) return false;
        return CyclicRotorBlock.removeLinked(level, hub, player, path, pos);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        return level instanceof ServerLevel server && remove(server, pos, player,
            willHarvest && !player.isCreative() ? Removal.HARVEST : Removal.DISCARD);
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        Player player = context.getPlayer();
        return player != null && remove(server, context.getClickedPos(), player, Removal.WRENCH)
            ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (level instanceof ServerLevel server) remove(server, pos, null, Removal.HARVEST);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        if (moving || !(level instanceof ServerLevel server) || server.restoringBlockSnapshots) return;
        BlockPos input = pos.relative(outward(state), -1);
        if (!server.hasChunkAt(input) || !matches(server.getBlockState(input), state))
            server.scheduleTick(pos, this, 1);
    }

    // 结构模板可先写上层。等待整批写入后再清理孤立外壳或纠正朝向。
    // A template can write the casing first. Validate it only after the full batch.
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        BlockPos input = pos.relative(outward(state), -1);
        if (!level.hasChunkAt(input)) {
            level.scheduleTick(pos, this, 20);
            return;
        }
        BlockState lower = level.getBlockState(input);
        if (!paired(lower, state)) level.removeBlock(pos, false);
        else if (lower.getValue(FACING) != state.getValue(FACING))
            level.setBlock(pos, state.setValue(FACING, lower.getValue(FACING)), UPDATE_CLIENTS);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        // 强制替换已写入，等待下一刻再拆下层。移动、回滚及正常整体拆除不触发。
        // Let forced replacements finish. Ignore moves, snapshot rollback and paired removal.
        if (moving || !(level instanceof ServerLevel server) || server.restoringBlockSnapshots
            || next.is(this) && outward(state) == outward(next)) return;
        BlockPos input = pos.relative(outward(state), -1);
        if (paired(server.getBlockState(input), state)) server.scheduleTick(input, Aviation.COAXIAL_ROTOR.get(), 1);
    }
}
