package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.block.IBE;
import io.github.y15173334444.create_schematic_compute.api.HostGraphs;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.bearing.BearingAssembly;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.Removal;
import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.Set;

import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.denied;

/** 六向物理轴承。背面连接动力，正面留给子级上的薄片。
 *  A six-way bearing with a rear input and space for the child plate on its front face. */
public final class PhysicsBearingBlock extends DirectionalKineticBlock
        implements IBE<PhysicsBearingBlockEntity>, SpecialBlockItemRequirement {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private static final VoxelShaper BODY = VoxelShaper.forDirectional(box(0, 0, 0, 16, 11.7, 16), Direction.UP);
    private static final Set<PhysicsBearingBlockEntity> REMOVING = Collections.newSetFromMap(new IdentityHashMap<>());

    public PhysicsBearingBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ACTIVE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return BODY.get(state.getValue(FACING));
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite();
    }

    @Override
    protected boolean areStatesKineticallyEquivalent(BlockState first, BlockState second) {
        return first.is(second.getBlock()) && first.getValue(FACING) == second.getValue(FACING);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        // 先让主手或副手的传动杆在输入口自动对轴。 / Allow shaft alignment from either hand.
        ItemStack held = hand == InteractionHand.MAIN_HAND && stack.isEmpty() ? player.getOffhandItem() : stack;
        if (held.getItem() instanceof BlockItem && hasShaftTowards(level, pos, state, hit.getDirection()))
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level.isClientSide) HostGraphs.openEditor(pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        // 已安装的两端共用同一根轴。 / The installed halves must keep their shared axis.
        return InteractionResult.PASS;
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity be) {
        return new ItemRequirement(new ItemRequirement.StrictNbtStackRequirement(
            new ItemStack(this), ItemRequirement.ItemUseType.CONSUME));
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        return level instanceof ServerLevel server && removeLinked(server, pos, player,
            willHarvest && !player.isCreative() ? Removal.HARVEST : Removal.DISCARD);
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        return wrench(context);
    }

    static InteractionResult wrench(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        Player player = context.getPlayer();
        return player != null && removeLinked(server, context.getClickedPos(), player, Removal.WRENCH)
            ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }

    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (level instanceof ServerLevel server) removeLinked(server, pos, null, Removal.HARVEST);
    }

    // 两端共用一次拆除。原版已检查采掘位置，扳手须自行检查两端。
    // Mining already checked the clicked block. A wrench must check both ends before detaching.
    static boolean removeLinked(ServerLevel level, BlockPos clicked, Player player, Removal path) {
        boolean plate = level.getBlockState(clicked).is(Aviation.BEARING_PLATE.get());
        var hub = plate ? BearingAssembly.owner(level, clicked)
            : Aviation.PHYSICS_BEARING.get().getBlockEntity(level, clicked);
        if (hub == null) {
            // 配对地块的本体可能尚未加载。 / A bound plate may be waiting for its owner to load.
            return plate && !BearingAssembly.bound(level, clicked)
                && (path != Removal.WRENCH || !denied(level, clicked, player))
                && level.getBlockState(clicked).is(Aviation.BEARING_PLATE.get())
                && !BearingAssembly.bound(level, clicked) && level.destroyBlock(clicked, false);
        }
        if (!REMOVING.add(hub)) return false;
        try {
            BlockPos pos = hub.getBlockPos();
            BlockPos root = hub.assembly().platePos();
            var binding = hub.assembly().bindingId();
            BlockPos other = plate ? pos : root;
            if (player != null && (path == Removal.WRENCH && denied(level, clicked, player)
                || other != null && (!level.hasChunkAt(other) || denied(level, other, player)))) return false;
            // 保护事件可能替换方块或重绑薄片，不能沿旧地址拆掉新结构。
            // Protection handlers may replace a block or rebind a plate. Recheck the original pair.
            if (hub.isRemoved() || level.getBlockEntity(pos) != hub
                || !Objects.equals(binding, hub.assembly().bindingId())
                || !Objects.equals(root, hub.assembly().platePos())
                || plate && (!clicked.equals(root) || !level.getBlockState(clicked).is(Aviation.BEARING_PLATE.get())
                    || BearingAssembly.owner(level, clicked) != hub)) return false;
            // 扳手操作可被放置事件撤销。快照须保留原配对，确认前不改动子级。
            // A placement event can roll back a wrench. Preserve the binding in the snapshot and leave the child intact.
            BlockState state = hub.getBlockState();
            boolean defer = path == Removal.WRENCH && level.captureBlockSnapshots;
            if (defer ? !hub.assembly().canDetach() : !hub.assembly().detach()) return false;
            ItemStack drop = switch (path) {
                case WRENCH -> hub.dropStack(level.registryAccess());
                case HARVEST -> new ItemStack(Aviation.PHYSICS_BEARING_ITEM.get());
                default -> ItemStack.EMPTY;
            };
            if (level.getBlockEntity(pos) != hub || !level.destroyBlock(pos, false)) return false;
            if (defer) {
                CyclicRotorBlock.afterConfirmed(level, pos, state, () -> {
                    // 旧实体仍持有原配对。不能按坐标重新获取，玩家可能已放上另一个轴承。
                    // The removed owner retains its binding. Its position may already contain a new bearing.
                    if (Objects.equals(binding, hub.assembly().bindingId())) hub.assembly().ownerRemoved(level);
                    CyclicRotorBlock.deliver(level, pos, state, player, path, drop);
                });
            } else if (!drop.isEmpty()) {
                CyclicRotorBlock.deliver(level, pos, state, player, path, drop);
            }
            return true;
        } finally {
            REMOVING.remove(hub);
        }
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        // Sable 搬移时旧址也会变成空气。只处理真正替换，且须在 IBE 移除实体前解绑。
        // Sable also clears moved blocks. Detach only on replacement, before IBE removes the owner.
        if (!moving && !next.is(this) && level instanceof ServerLevel server && !server.restoringBlockSnapshots
            && server.getBlockEntity(pos) instanceof PhysicsBearingBlockEntity hub && !REMOVING.contains(hub))
            hub.assembly().ownerRemoved(server);
        super.onRemove(state, level, pos, next, moving);
    }

    @Override
    public Class<PhysicsBearingBlockEntity> getBlockEntityClass() {
        return PhysicsBearingBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PhysicsBearingBlockEntity> getBlockEntityType() {
        return Aviation.PHYSICS_BEARING_BE.get();
    }
}
