package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.bearing.BearingAssembly;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.Removal;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 正面可直接搭建。薄片的朝向在子级内固定，实际转角由物理关节给出。
 *  Build on the outward face. The plate stays fixed in its plot while the joint turns the plot. */
public final class BearingPlateBlock extends Block implements EntityBlock, IWrenchable, SpecialBlockItemRequirement {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    private static final VoxelShaper FACE = VoxelShaper.forDirectional(box(0, 12, 0, 16, 16, 16), Direction.UP);
    private static final VoxelShaper COLLISION = VoxelShaper.forDirectional(box(3, 12, 3, 13, 16, 13), Direction.UP);

    public BearingPlateBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BearingPlateBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FACE.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return FACE.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISION.get(state.getValue(FACING));
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(Aviation.PHYSICS_BEARING_ITEM.get());
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity be) {
        return ItemRequirement.INVALID;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        return PhysicsBearingBlock.wrench(context);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        return level instanceof ServerLevel server && PhysicsBearingBlock.removeLinked(server, pos, player,
            willHarvest && !player.isCreative() ? Removal.HARVEST : Removal.DISCARD);
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (level instanceof ServerLevel server) PhysicsBearingBlock.removeLinked(server, pos, null, Removal.HARVEST);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (moving || next.is(this) || !(level instanceof ServerLevel server) || server.restoringBlockSnapshots) return;
        var hub = BearingAssembly.owner(server, pos);
        if (hub == null) return;
        // 最后一块被替换时空地块可能已无坐标。用绑定身份识别原装配，等写入完成再拆。
        // Removing the last block may erase the plot address. Track the binding across the pending write.
        var binding = hub.assembly().bindingId();
        if (binding == null) return;
        var root = pos.immutable();
        var host = server.getServer();
        host.tell(new TickTask(host.getTickCount(), () -> {
            if (hub.isRemoved() || !server.hasChunkAt(hub.getBlockPos())
                || server.getBlockEntity(hub.getBlockPos()) != hub) return;
            var current = hub.assembly().bindingId();
            if (current != null && !binding.equals(current)) return;
            var restored = hub.assembly().platePos();
            if (restored != null && (!root.equals(restored) || server.hasChunkAt(root)
                && server.getBlockState(root).is(this) && BearingAssembly.owner(server, root) == hub)) return;
            PhysicsBearingBlock.removeLinked(server, hub.getBlockPos(), null, Removal.HARVEST);
        }));
    }
}
