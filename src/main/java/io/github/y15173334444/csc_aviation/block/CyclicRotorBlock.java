package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.api.schematic.requirement.SpecialBlockItemRequirement;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.block.IBE;
import io.github.y15173334444.create_schematic_compute.api.HostGraphs;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.rotor.BladeBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * 旋翼核心方块（⑦）。背面接 Create 动力，端盖标出变距方向。
 * 本体是图宿主（右键打开周期变距图）与内置变速的载体（逻辑在
 * {@link CyclicRotorBlockEntity}）。
 *
 * <p>The rotor hub block (⑦) takes Create power at the rear and indicates cyclic direction
 * on its cap. The block hosts the cyclic-pitch graph (right-click opens it) and the built-in
 * variable gearbox (logic in {@link CyclicRotorBlockEntity}).</p>
 */
@EventBusSubscriber(modid = Aviation.MOD_ID)
public class CyclicRotorBlock extends KineticBlock implements IBE<CyclicRotorBlockEntity>, SpecialBlockItemRequirement {

    // 服务端移除操作同步触发 onRemove，按 BE 身份防重复结算，允许嵌套拆除其他核心。
    // Server removals call onRemove synchronously. Guard by BE identity so other hubs can break too.
    private final Set<CyclicRotorBlockEntity> settling = Collections.newSetFromMap(new IdentityHashMap<>());

    /** 竖装时为箭头，横装时为轴向。 / Arrow for upright hubs, outward axis for horizontal hubs. */
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    /** 未写入该属性的旧存档仍竖装。 / Saves without this property retain upright placement. */
    public static final BooleanProperty HORIZONTAL = BooleanProperty.create("horizontal");

    /** 输入轴供能且实际转动时点亮。 / Lit while the powered rotor is turning. */
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    /**
     * 构造。/ Constructor.
     * @param properties 方块属性 / the block properties
     */
    public CyclicRotorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
            .setValue(FACING, Direction.NORTH)
            .setValue(HORIZONTAL, false)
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
        builder.add(FACING, HORIZONTAL, ACTIVE);
        super.createBlockStateDefinition(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        boolean horizontal = face.getAxis().isHorizontal();
        return defaultBlockState()
            .setValue(HORIZONTAL, horizontal)
            .setValue(FACING, horizontal ? face : context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rot) {
        return RotorMount.rotate(state, rot);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return RotorMount.mirror(state, mirror);
    }

    @Override
    public BlockState getRotatedBlockState(BlockState state, Direction targetedFace) {
        // 横装后固定朝上，扳手不能将共轴第二格转入相邻方块。
        // Keep the wall arrow upright. Wrenching must never swing the casing into a neighbor.
        return state.getValue(HORIZONTAL) ? state : super.getRotatedBlockState(state, targetedFace);
    }

    // ── Create 动力接口：仅背面接轴 / Create kinetic input on the rear face only ──

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return RotorMount.outward(state).getAxis();
    }

    @Override
    protected boolean areStatesKineticallyEquivalent(BlockState first, BlockState second) {
        return first.is(second.getBlock()) && RotorMount.outward(first) == RotorMount.outward(second);
    }

    @Override
    public boolean hasShaftTowards(net.minecraft.world.level.LevelReader world, BlockPos pos,
                                   BlockState state, Direction face) {
        return face == RotorMount.outward(state).getOpposite();
    }

    // ── 图宿主：右键打开自持图（客户端）/ graph host: right-click opens the self graph ──

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        // 输入面放置先交给物品，Create 会按轴面自动对齐。默认交互会先开图并吃掉点击。
        // Let Create align placements against the shaft. The default interaction would open the graph first.
        ItemStack placement = hand == InteractionHand.MAIN_HAND && stack.isEmpty() ? player.getOffhandItem() : stack;
        if (placement.getItem() instanceof BlockItem && hasShaftTowards(level, pos, state, hit.getDirection()))
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level.isClientSide) HostGraphs.openEditor(pos);
        return InteractionResult.SUCCESS;
    }

    // 大炮只能消耗空白核心，避免把另一个带图或带结构的核心当作材料。
    // The cannon may only consume blank hubs. Configured hubs can contain complete structures.
    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity be) {
        return new ItemRequirement(new ItemRequirement.StrictNbtStackRequirement(
            new ItemStack(this), ItemRequirement.ItemUseType.CONSUME));
    }

    // playerDestroy 只在可采集且已移除时调用，收回失败必须更早拦截。
    // playerDestroy runs only after a harvestable block is gone. Veto failed retraction here.
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        if (!(level instanceof ServerLevel server)
            || !(server.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub))
            return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
        Removal path = willHarvest && !player.isCreative() ? Removal.HARVEST : Removal.DISCARD;
        return settle(server, hub, player, path, pos,
            () -> super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid));
    }

    // NeoForge 调用 wasExploded 时 BE 已删除。/ NeoForge removes the BE before wasExploded.
    @Override
    public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
        if (!(level instanceof ServerLevel server)
            || !(server.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub)) {
            super.onBlockExploded(state, level, pos, explosion);
            return;
        }
        settle(server, hub, null, Removal.HARVEST, pos, () -> {
            super.onBlockExploded(state, level, pos, explosion);
            return !server.getBlockState(pos).is(this);
        });
    }

    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null || !(server.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub))
            return InteractionResult.FAIL;
        // Create 的取消分支同样返回 SUCCESS，不能据此决定是否给物。
        // Create returns SUCCESS even on cancellation. Check its break event before any side effects.
        if (denied(server, pos, player)) return InteractionResult.SUCCESS;
        if (!settle(server, hub, player, Removal.WRENCH, pos,
            () -> server.destroyBlock(pos, false))) return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }

    // 错工具和创造模式跳过普通掉落，但仍要保护搭载结构。
    // Preserve payloads even when the tool or creative mode suppresses normal drops.
    enum Removal {
        HARVEST, WRENCH, DISCARD, REPLACED;

        boolean pack(boolean carries) {
            return carries || this == WRENCH;
        }
    }

    static boolean denied(ServerLevel level, BlockPos pos, Player player) {
        return NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player))
            .isCanceled();
    }

    // 薄片和共轴上层共用这一入口。按真实方块选择结算逻辑和物品。
    // Plates and upper casings always delegate to the live lower block and its item.
    static boolean removeLinked(ServerLevel level, CyclicRotorBlockEntity hub, Player player,
                                Removal path, BlockPos clicked) {
        BlockPos pos = hub.getBlockPos();
        if (hub.isRemoved() || level.getBlockEntity(pos) != hub
            || !(level.getBlockState(pos).getBlock() instanceof CyclicRotorBlock block)) return false;
        return block.settle(level, hub, player, path, clicked, () -> level.destroyBlock(pos, false));
    }

    boolean mayBreakCompanion(ServerLevel level, BlockPos pos, Player player, BlockPos clicked) {
        return true;
    }

    // 战利品表为空。移除前保存，成功后只交付一次。
    // The loot table is empty. Snapshot before removal and deliver once after it succeeds.
    private boolean settle(ServerLevel server, CyclicRotorBlockEntity hub, Player player,
                           Removal path, BlockPos clicked, BooleanSupplier remove) {
        BlockPos pos = hub.getBlockPos();
        if (server.getBlockEntity(pos) != hub || !settling.add(hub)) return false;
        try {
            if (player != null && (!mayBreakCompanion(server, pos, player, clicked)
                || server.getBlockEntity(pos) != hub)) return false;
            if (!hub.bases().retractAll(server))
                return abort(hub, player, path, "message.csc_aviation.rotor_retract_failed");

            boolean carries = hub.bases().bases().stream().anyMatch(BladeBase::hasStructure);
            ItemStack drop = ItemStack.EMPTY;
            if (path.pack(carries)) {
                if (path != Removal.WRENCH && !server.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS))
                    return abort(hub, player, path, "message.csc_aviation.rotor_drops_disabled");
                drop = hub.dropStack(server.registryAccess());
                var data = drop.get(DataComponents.BLOCK_ENTITY_DATA);
                if (data == null || !RotorPrinting.fitsPayload(data.copyTag()))
                    return abort(hub, player, path, "message.csc_aviation.rotor_too_large");
            } else if (path == Removal.HARVEST) {
                drop = new ItemStack(this);
            }

            BlockState removed = hub.getBlockState();
            if (!remove.getAsBoolean()) {
                hub.layoutChanged();
                return false;
            }
            if (!drop.isEmpty()) deliver(server, pos, removed, player, path, drop);
            return true;
        } finally {
            settling.remove(hub);
        }
    }

    // 按快照身份关联回滚事件，同一位置一 tick 内可连续操作多次。
    // Match the exact snapshot. Multiple attempts at one position can share a tick.
    private static final Map<BlockSnapshot, BlockEvent.EntityPlaceEvent> PLACEMENTS = new IdentityHashMap<>();

    @SubscribeEvent(receiveCanceled = true)
    public static void trackRemoval(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel) || PLACEMENTS.isEmpty()) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (BlockSnapshot snapshot : multi.getReplacedBlockSnapshots()) PLACEMENTS.replace(snapshot, event);
        } else {
            PLACEMENTS.replace(event.getBlockSnapshot(), event);
        }
    }

    static void deliver(ServerLevel level, BlockPos pos, BlockState removed, Player player,
                         Removal path, ItemStack drop) {
        Runnable reward = () -> {
            if (path == Removal.WRENCH) {
                removed.spawnAfterBreak(level, pos, ItemStack.EMPTY, true);
                IWrenchable.playRemoveSound(level, pos);
                if (!player.isRemoved()) {
                    player.getInventory().placeItemBackInInventory(drop);
                    return;
                }
            }
            Block.popResource(level, pos, drop);
        };
        afterConfirmed(level, pos, removed, reward);
    }

    static void afterConfirmed(ServerLevel level, BlockPos pos, BlockState removed, Runnable reward) {
        if (!level.captureBlockSnapshots) {
            reward.run();
            return;
        }
        // NeoForge 在扳手返回后还可取消放置事件并回滚整个 BE。tell 入队，execute 在主线程会立即运行。
        // NeoForge may still restore the BE after wrench use. Queue with tell, since execute runs inline.
        BlockSnapshot change = level.capturedBlockSnapshots.reversed().stream()
            .filter(snapshot -> snapshot.getPos().equals(pos) && snapshot.getState().is(removed.getBlock()))
            .findFirst().orElse(null);
        if (change != null) PLACEMENTS.put(change, null);
        var server = level.getServer();
        server.tell(new TickTask(server.getTickCount(), () -> {
            var event = PLACEMENTS.remove(change);
            if (event != null ? !event.isCanceled() : !level.getBlockState(pos).is(removed.getBlock())) reward.run();
        }));
    }

    private static boolean abort(CyclicRotorBlockEntity hub, Player player, Removal path, String key) {
        if (path != Removal.REPLACED) hub.layoutChanged();
        if (player != null) player.displayClientMessage(Component.translatable(key), true);
        return false;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        // 强制替换已写入新状态，无法再否决。Sable 搬运、同块更新、卸载不结算。
        // Forced replacements have committed by now. Ignore moves, state updates and chunk unloads.
        if (!moving && !state.is(replacement.getBlock()) && level instanceof ServerLevel server
            && !server.restoringBlockSnapshots
            && server.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub && !settling.contains(hub)
            && !settle(server, hub, null, Removal.REPLACED, pos, () -> true)) {
            LoggerFactory.getLogger("csc_aviation").warn(
                "Forced replacement at {} prevented recovery of the complete rotor payload.", pos);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }

    // ── IBE ──

    @Override
    public Class<CyclicRotorBlockEntity> getBlockEntityClass() {
        return CyclicRotorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends CyclicRotorBlockEntity> getBlockEntityType() {
        return Aviation.CYCLIC_ROTOR_BE.get();
    }
}
