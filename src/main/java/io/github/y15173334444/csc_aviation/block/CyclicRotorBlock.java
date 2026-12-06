package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.foundation.block.IBE;
import io.github.y15173334444.create_schematic_compute.api.HostGraphs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 旋翼核心方块（⑦）：底部 = Create 真实传动接口，顶部 = 输出 + 方向指示，其余面为贴图。
 * 本体是图宿主（右键打开周期变距图）与内置变速的载体（逻辑在
 * {@link CyclicRotorBlockEntity}）。
 *
 * <p>The rotor hub block (⑦): the bottom face is the real Create kinetic interface, the
 * top face is the output plus the direction indicator, the other faces are wrapped in
 * textures. The block hosts the cyclic-pitch graph (right-click opens it) and the built-in
 * variable gearbox (logic in {@link CyclicRotorBlockEntity}).</p>
 */
public class CyclicRotorBlock extends KineticBlock implements IBE<CyclicRotorBlockEntity> {

    /** 水平朝向（顶部方向指示的朝向）。/ the horizontal facing (the top direction indicator). */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** 图上有非零目标转速时点亮。/ Lit while the graph asks for a non-zero target RPM. */
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    /**
     * 构造。/ Constructor.
     * @param properties 方块属性 / the block properties
     */
    public CyclicRotorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
            .setValue(FACING, Direction.NORTH)
            .setValue(ACTIVE, false));
    }

    /** 方块属性基线。/ the baseline block properties.
     *  @return properties / the properties */
    public static Properties defaultProperties() {
        return Properties.of()
            .mapColor(MapColor.METAL)
            .strength(3.5f)
            .requiresCorrectToolForDrops()
            .sound(SoundType.METAL)
            .noOcclusion();
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ACTIVE);
        super.createBlockStateDefinition(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
            .setValue(FACING, context.getHorizontalDirection().getOpposite())
            .setValue(ACTIVE, false);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    // ── Create 动力接口：竖直轴，上下两面都是传动口（底入、顶出）/ Create kinetic
    //    interface: the vertical axis with both faces as ports (bottom in, top out) ──

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return Direction.Axis.Y;
    }

    @Override
    public boolean hasShaftTowards(net.minecraft.world.level.LevelReader world, BlockPos pos,
                                   BlockState state, Direction face) {
        return face.getAxis() == Direction.Axis.Y;
    }

    // ── 图宿主：右键打开自持图（客户端）/ graph host: right-click opens the self graph ──

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level.isClientSide) HostGraphs.openEditor(pos);
        return InteractionResult.SUCCESS;
    }

    /** 玩家破坏（生存）：默认战利品表为空，这里掉带完整结构 NBT 的物品。
     *  Player break (survival): the loot table is empty, so this drops the item carrying
     *  the full structure NBT.
     *  @param level 世界 / the level
     *  @param player 玩家 / the player
     *  @param pos 坐标 / the position
     *  @param state 状态 / the state
     *  @param blockEntity 方块实体 / the block entity
     *  @param tool 工具 / the tool */
    @Override
    public void playerDestroy(Level level, Player player, BlockPos pos, BlockState state,
                              BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        if (!level.isClientSide && !player.isCreative()
            && blockEntity instanceof CyclicRotorBlockEntity hub)
            Block.popResource(level, pos, hub.dropStack(level.registryAccess()));
    }

    /** 爆炸破坏：同样保结构（战利品表为空，避免叠一份）。/ Explosion destruction also
     *  keeps the structure (the loot table is empty, so nothing doubles).
     *  @param level 世界 / the level
     *  @param pos 坐标 / the position
     *  @param explosion 爆炸 / the explosion */
    @Override
    public void wasExploded(Level level, BlockPos pos, net.minecraft.world.level.Explosion explosion) {
        super.wasExploded(level, pos, explosion);
        if (level instanceof net.minecraft.server.level.ServerLevel server
            && server.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub)
            Block.popResource(server, pos, hub.dropStack(server.registryAccess()));
    }

    /** 扳手收起：默认逻辑只掉战利品表（空），这里补上带 NBT 的物品。搬运默认逻辑
     *  （BreakEvent 门 + 音效 + destroyBlock）。
     *  Wrench pickup: the default path drops the (empty) loot table only; this adds the
     *  NBT item, then delegates to the default logic (BreakEvent gate + sound + destroy).
     *  @param state 状态 / the state
     *  @param context 使用上下文 / the use context
     *  @return 交互结果 / the interaction result */
    @Override
    public InteractionResult onSneakWrenched(BlockState state,
                                             net.minecraft.world.item.context.UseOnContext context) {
        if (context.getLevel() instanceof net.minecraft.server.level.ServerLevel server
            && context.getPlayer() != null && !context.getPlayer().isCreative()
            && server.getBlockEntity(context.getClickedPos()) instanceof CyclicRotorBlockEntity hub)
            context.getPlayer().getInventory()
                .placeItemBackInInventory(hub.dropStack(server.registryAccess()));
        return super.onSneakWrenched(state, context);
    }

    // ── IBE ──

    @Override
    public Class<CyclicRotorBlockEntity> getBlockEntityClass() {
        return CyclicRotorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CyclicRotorBlockEntity> getBlockEntityType() {
        return io.github.y15173334444.csc_aviation.Aviation.CYCLIC_ROTOR_BE.get();
    }
}
