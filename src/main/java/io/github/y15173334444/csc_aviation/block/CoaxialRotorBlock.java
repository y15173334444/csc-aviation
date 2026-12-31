package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import io.github.y15173334444.csc_aviation.Aviation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

import static io.github.y15173334444.csc_aviation.block.RotorMount.outward;

/** 两层共用输入端的动力接口、图和存档。 / Both rotors share the input hub, graph and saved data. */
public final class CoaxialRotorBlock extends CyclicRotorBlock {
    public CoaxialRotorBlock(Properties properties) {
        super(properties);
    }

    // 原版活塞不能单推外壳。Create 移动装置从任一端都要收集到另一端。
    // Pistons cannot push the casing alone. Create must collect both halves from either end.
    public static void registerMovementChecks() {
        BlockMovementChecks.registerAttachedCheck((state, level, pos, face) -> {
            if (state.is(Aviation.COAXIAL_ROTOR.get()) && face == outward(state)
                && hasPartner(state, level, pos, true)) return CheckResult.SUCCESS;
            if (state.is(Aviation.COAXIAL_ROTOR_TOP.get()) && face == outward(state).getOpposite()
                && hasPartner(state, level, pos, false)) return CheckResult.SUCCESS;
            return CheckResult.PASS;
        });
        BlockMovementChecks.registerMovementAllowedCheck((state, level, pos) -> {
            if (state.is(Aviation.COAXIAL_ROTOR_TOP.get())) return CheckResult.of(hasPartner(state, level, pos, false));
            if (state.is(Aviation.COAXIAL_ROTOR.get()) && !hasPartner(state, level, pos, true)) return CheckResult.FAIL;
            return CheckResult.PASS;
        });
    }

    private static boolean hasPartner(BlockState state, Level level, BlockPos pos, boolean hub) {
        BlockPos other = pos.relative(outward(state), hub ? 1 : -1);
        if (!level.hasChunkAt(other)) return false;
        BlockState partner = level.getBlockState(other);
        return hub ? matches(state, partner) : matches(partner, state);
    }

    // 竖装时允许先写入外壳、再同步箭头。横装必须互相指向，不能抢占旁边一组的外壳。
    // Vertical templates can write a stale arrow first. Sideways casings belong only to their own axis.
    static boolean paired(BlockState lower, BlockState upper) {
        return lower.is(Aviation.COAXIAL_ROTOR.get()) && upper.is(Aviation.COAXIAL_ROTOR_TOP.get())
            && outward(lower) == outward(upper);
    }

    /** 两端已配对且箭头一致。 / Both halves are paired with matching arrows. */
    public static boolean matches(BlockState lower, BlockState upper) {
        return paired(lower, upper) && lower.getValue(FACING) == upper.getValue(FACING);
    }

    private static BlockState top(BlockState lower) {
        return Aviation.COAXIAL_ROTOR_TOP.get().defaultBlockState()
            .setValue(HORIZONTAL, lower.getValue(HORIZONTAL)).setValue(FACING, lower.getValue(FACING));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockState lower = super.getStateForPlacement(context);
        if (lower == null) return null;
        var direction = outward(lower);
        BlockPos outer = context.getClickedPos().relative(direction);
        if (!level.isInWorldBounds(outer) || !level.hasChunkAt(outer)) return null;
        BlockState old = level.getBlockState(outer);
        if (old.hasBlockEntity() || !old.canBeReplaced()
            || !old.canBeReplaced(BlockPlaceContext.at(context, outer, direction))) return null;
        Player player = context.getPlayer();
        if (player != null && (!level.mayInteract(player, outer)
            || !player.mayUseItemAt(outer, direction, context.getItemInHand()))) return null;
        return level.isUnobstructed(top(lower), outer, player == null ? CollisionContext.empty() : CollisionContext.of(player))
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
        if (!old.is(this) || outward(old) != outward(state)) installTop(level, pos, state);
        else if (old.getValue(FACING) != state.getValue(FACING)) {
            BlockPos outer = pos.relative(outward(state));
            if (paired(state, level.getBlockState(outer))) level.setBlock(outer, top(state), UPDATE_CLIENTS);
        }
    }

    private void installTop(Level level, BlockPos pos, BlockState state) {
        BlockPos outer = pos.relative(outward(state));
        BlockState old = level.getBlockState(outer);
        BlockState next = top(state);
        if (old == next || level.getBlockState(pos) != state) return;
        // 命令或打印可能绕开放置预检，不能覆盖已有实体或方块。
        // Commands and prints can bypass item checks. Keep occupied space intact.
        if (!old.hasBlockEntity() && (old.canBeReplaced() || paired(state, old))
            && level.setBlock(outer, next, UPDATE_ALL)) return;
        if (level instanceof ServerLevel server) server.scheduleTick(pos, this, 1);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        BlockPos outer = pos.relative(outward(state));
        if (!level.hasChunkAt(outer)) {
            level.scheduleTick(pos, this, 20);
            return;
        }
        if (!paired(state, level.getBlockState(outer))
            && level.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub)
            removeLinked(level, hub, null, Removal.HARVEST, pos);
    }

    @Override
    boolean mayBreakCompanion(ServerLevel level, BlockPos pos, Player player, BlockPos clicked) {
        BlockState lower = level.getBlockState(pos);
        if (!lower.is(this)) return false;
        BlockPos outer = pos.relative(outward(lower));
        return outer.equals(clicked) || level.hasChunkAt(outer)
            && (!paired(lower, level.getBlockState(outer)) || !denied(level, outer, player));
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        super.onRemove(state, level, pos, next, moving);
        if (moving || !(level instanceof ServerLevel) || level.restoringBlockSnapshots
            || next.is(this) && outward(state) == outward(next)) return;
        BlockPos outer = pos.relative(outward(state));
        if (paired(state, level.getBlockState(outer))) level.removeBlock(outer, false);
    }
}
