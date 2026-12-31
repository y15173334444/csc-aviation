package io.github.y15173334444.csc_aviation.rotor;

import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.foundation.utility.BlockHelper;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.block.RotorMount;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.function.Consumer;

import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.FACING;
import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.HORIZONTAL;

/** 双格放置、成对移动和唯一掉落。 / Two-block placement, relocation and single payment. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CoaxialBlockGameTests {
    private static final BlockPos HUB = new BlockPos(7, 3, 7);
    private static final BlockPos CARGO = BlockPos.ZERO.east();

    private static BlockHitResult hit(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
    }

    private static boolean placeItem(Player player, BlockPos pos) {
        return placeItem(player, pos, Direction.UP);
    }

    private static boolean placeItem(Player player, BlockPos pos, Direction face) {
        var click = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, .5), face, pos, false);
        return Aviation.COAXIAL_ROTOR_ITEM.get().place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND,
            player.getMainHandItem(), click)).consumesAction();
    }

    private static CyclicRotorBlockEntity pair(GameTestHelper test, BlockPos pos) {
        return pair(test, pos, Direction.UP);
    }

    private static CyclicRotorBlockEntity pair(GameTestHelper test, BlockPos pos, Direction direction) {
        var level = test.getLevel();
        var lower = level.getBlockState(pos);
        var outer = pos.relative(direction);
        var top = level.getBlockState(outer);
        test.assertTrue(lower.is(Aviation.COAXIAL_ROTOR.get()) && top.is(Aviation.COAXIAL_ROTOR_TOP.get())
            && RotorMount.outward(lower) == direction && RotorMount.outward(top) == direction
            && lower.getValue(FACING) == top.getValue(FACING), "complete, aligned pair " + direction);
        test.assertTrue(!top.hasBlockEntity() && level.getBlockEntity(outer) == null, "no second host");
        var hub = (CyclicRotorBlockEntity) level.getBlockEntity(pos);
        test.assertTrue(hub != null && hub.isCoaxial() && hub.intact(), "coaxial host");
        return hub;
    }

    private static CyclicRotorBlockEntity place(GameTestHelper test, Direction direction) {
        var state = Aviation.COAXIAL_ROTOR.get().defaultBlockState();
        if (direction != Direction.UP) state = state.setValue(HORIZONTAL, true).setValue(FACING, direction);
        test.setBlock(HUB, state);
        return pair(test, test.absolutePos(HUB), direction);
    }

    private static List<ItemEntity> drops(GameTestHelper test) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(HUB)).inflate(3));
    }

    private static ItemStack takeDrop(GameTestHelper test) {
        var items = drops(test);
        test.assertTrue(items.size() == 1, "expected one payment, got " + items.size());
        ItemStack stack = items.getFirst().getItem().copy();
        items.getFirst().discard();
        test.assertTrue(stack.is(Aviation.COAXIAL_ROTOR_ITEM.get()) && stack.getCount() == 1, "one coaxial item");
        return stack;
    }

    private static void mine(GameTestHelper test, BlockPos at) {
        var level = test.getLevel();
        var pos = test.absolutePos(HUB);
        var outer = pos.relative(RotorMount.outward(level.getBlockState(pos)));
        var state = level.getBlockState(at);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        var be = level.getBlockEntity(at);
        test.assertTrue(state.canHarvestBlock(level, at, player)
            && state.onDestroyedByPlayer(level, at, player, true, level.getFluidState(at)), "harvest paired block");
        state.getBlock().playerDestroy(level, player, at, state, be, player.getMainHandItem());
        test.assertTrue(level.getBlockState(pos).isAir() && level.getBlockState(outer).isAir(), "both removed");
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialPlacementAndWrench(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        BlockPos pos = test.absolutePos(HUB);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Aviation.COAXIAL_ROTOR_ITEM.get()));
        test.setBlock(HUB.above(), Blocks.STONE);
        test.assertTrue(!placeItem(player, pos) && level.getBlockState(pos).isAir()
            && level.getBlockState(pos.above()).is(Blocks.STONE), "blocked placement is atomic");
        test.assertTrue(!placeItem(player, pos.atY(level.getMaxBuildHeight() - 1))
            && player.getMainHandItem().getCount() == 1, "no placement through build ceiling");
        test.setBlock(HUB.above(), Blocks.AIR);
        test.assertTrue(placeItem(player, pos) && player.getMainHandItem().isEmpty(), "one item places both halves");
        var hub = pair(test, pos);
        var lower = hub.getBlockState();
        var top = level.getBlockState(pos.above());
        test.assertTrue(hub.baseCount() == 4 && hub.bases().bases().size() == 8, "two disks with four mounts each");
        test.assertTrue(BlockMovementChecks.isBlockAttachedTowards(lower, level, pos, Direction.UP)
            && BlockMovementChecks.isBlockAttachedTowards(top, level, pos.above(), Direction.DOWN)
            && BlockMovementChecks.isMovementAllowed(top, level, pos.above()), "Create attaches both halves");
        var use = new UseOnContext(player, InteractionHand.MAIN_HAND, hit(pos.above()));
        Aviation.COAXIAL_ROTOR_TOP.get().onWrenched(top, use);
        test.assertTrue(pair(test, pos) == hub && level.getBlockState(pos).getValue(FACING) != lower.getValue(FACING),
            "top wrench turns the whole pair");
        player.setShiftKeyDown(true);
        Aviation.COAXIAL_ROTOR_TOP.get().onSneakWrenched(level.getBlockState(pos.above()), use);
        test.assertTrue(level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
            && player.getInventory().countItem(Aviation.COAXIAL_ROTOR_ITEM.get()) == 1
            && player.getInventory().getItem(0).has(DataComponents.BLOCK_ENTITY_DATA)
            && drops(test).isEmpty(), "one packed hub in inventory");
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialHorizontalPlacement(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var pos = test.absolutePos(HUB);
        test.setBlock(HUB.above(), Blocks.STONE);
        for (var face : Direction.Plane.HORIZONTAL) {
            BlockPos support = pos.relative(face, -1);
            BlockPos outer = pos.relative(face);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Aviation.COAXIAL_ROTOR_ITEM.get()));
            test.setBlock(HUB.relative(face, -1), Blocks.STONE);
            test.setBlock(HUB.relative(face), Blocks.STONE);
            test.assertTrue(!placeItem(player, support, face) && level.getBlockState(pos).isAir()
                && level.getBlockState(outer).is(Blocks.STONE) && player.getMainHandItem().getCount() == 1,
                "blocked casing leaves both cells and item intact " + face);
            test.setBlock(HUB.relative(face), Blocks.AIR);
            test.assertTrue(placeItem(player, support, face) && player.getMainHandItem().isEmpty(),
                "side click places pair " + face);
            var hub = pair(test, pos, face);
            var lower = hub.getBlockState();
            var casing = level.getBlockState(outer);
            test.assertTrue(RotorMount.arrow(lower) == Direction.UP && RotorMount.arrow(casing) == Direction.UP,
                "arrows point up " + face);
            test.assertTrue(BlockMovementChecks.isBlockAttachedTowards(lower, level, pos, face)
                && BlockMovementChecks.isBlockAttachedTowards(casing, level, outer, face.getOpposite())
                && BlockMovementChecks.isMovementAllowed(casing, level, outer), "paired movement " + face);
            var click = hit(outer).withDirection(face);
            test.assertTrue(casing.useWithoutItem(level, player, click).consumesAction(), "open from casing " + face);
            Aviation.COAXIAL_ROTOR_TOP.get().onWrenched(casing,
                new UseOnContext(player, InteractionHand.MAIN_HAND, click));
            test.assertTrue(pair(test, pos, face) == hub, "wrench keeps the same horizontal axis " + face);
            mine(test, face.getAxis() == Direction.Axis.X ? pos : outer);
            takeDrop(test);
            test.assertTrue(level.getBlockState(pos.above()).is(Blocks.STONE), "ceiling untouched");
            test.setBlock(HUB.relative(face, -1), Blocks.AIR);
        }
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialSharedCellRejected(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test, Direction.EAST);
        var pos = hub.getBlockPos();
        var competing = HUB.east().south();
        test.setBlock(competing, hub.getBlockState().setValue(FACING, Direction.NORTH));
        var other = test.absolutePos(competing);
        test.assertTrue(pair(test, pos, Direction.EAST) == hub
            && level.getBlockEntity(other) instanceof CyclicRotorBlockEntity neighbor && !neighbor.intact()
            && !BlockMovementChecks.isMovementAllowed(level.getBlockState(other), level, other),
            "a casing serves only its own hub");
        test.runAfterDelay(3, () -> {
            test.assertTrue(level.getBlockState(other).isAir()
                && pair(test, pos, Direction.EAST) == hub, "competing placement leaves original pair alone");
            takeDrop(test);
            test.succeed();
        });
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialPrintAndMineBothHalves(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(HUB);
        var lower = Aviation.COAXIAL_ROTOR.get().defaultBlockState().setValue(FACING, Direction.WEST);
        var cost = ItemRequirement.of(lower, null);
        test.assertTrue(cost.getRequiredItems().size() == 1
            && cost.getRequiredItems().getFirst() instanceof ItemRequirement.StrictNbtStackRequirement
            && cost.getRequiredItems().getFirst().stack.is(Aviation.COAXIAL_ROTOR_ITEM.get()), "one blank hub");
        test.assertTrue(ItemRequirement.of(Aviation.COAXIAL_ROTOR_TOP.get().defaultBlockState(), null).isInvalid(),
            "no loose top in printer");
        for (var at : List.of(pos.above(), pos)) {
            BlockHelper.placeSchematicBlock(level, lower, pos, new ItemStack(Aviation.COAXIAL_ROTOR_ITEM.get()), null);
            pair(test, pos);
            mine(test, at);
            test.assertTrue(!takeDrop(test).has(DataComponents.BLOCK_ENTITY_DATA), "empty hub drops blank");
        }
        test.succeed();
    }

    private static ServerSubLevel blade(GameTestHelper test, CyclicRotorBlockEntity hub, int layer) {
        var sub = RotorBaseManager.resolve(test.getLevel(), hub.bases().layer(layer).getFirst());
        test.assertTrue(sub != null, "missing layer " + layer);
        return sub;
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialPlatePacksBothDisks(GameTestHelper test) {
        platePacksBothDisks(test, Direction.UP);
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialHorizontalPlatePacksBothDisks(GameTestHelper test) {
        platePacksBothDisks(test, Direction.WEST);
    }

    private static void platePacksBothDisks(GameTestHelper test, Direction direction) {
        var level = test.getLevel();
        var hub = place(test, direction);
        test.assertTrue(hub.bases().ensureCount(1) && hub.bases().assembleAll(level), "one pair of blades");
        var low = blade(test, hub, 0);
        var high = blade(test, hub, 1);
        low.getPlot().getEmbeddedLevelAccessor().setBlock(CARGO, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
        var upper = high.getPlot().getEmbeddedLevelAccessor();
        upper.setBlock(CARGO, Blocks.BARREL.defaultBlockState(), 2);
        ((BarrelBlockEntity) upper.getBlockEntity(CARGO)).setItem(1, new ItemStack(Items.EMERALD, 9));
        var root = high.getPlot().getCenterBlock();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        Consumer<BlockEvent.BreakEvent> protectTop = event -> {
            if (event.getLevel() == level && event.getPos().equals(hub.getBlockPos().relative(direction)))
                event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, protectTop);
        try {
            for (var target : List.of(root, hub.getBlockPos()))
                test.assertTrue(!level.getBlockState(target).onDestroyedByPlayer(level, target, player, true,
                    level.getFluidState(target)), "protected casing vetoes teardown");
            test.assertTrue(pair(test, hub.getBlockPos(), direction) == hub && !low.isRemoved() && !high.isRemoved()
                && drops(test).isEmpty(), "denial leaves both plots intact");
        } finally {
            NeoForge.EVENT_BUS.unregister(protectTop);
        }
        mine(test, root);
        var stack = takeDrop(test);
        test.assertTrue(low.isRemoved() && high.isRemoved() && stack.has(DataComponents.BLOCK_ENTITY_DATA),
            "upper plate packs both disks into a single item");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        test.assertTrue(placeItem(player, hub.getBlockPos(), direction), "place packed hub");
        var restored = pair(test, hub.getBlockPos(), direction);
        test.assertTrue(restored.baseCount() == 1 && restored.bases().assembleAll(level), "restore two plots");
        test.assertTrue(blade(test, restored, 0).getPlot().getEmbeddedLevelAccessor().getBlockState(CARGO)
            .is(Blocks.GOLD_BLOCK), "lower cargo");
        test.assertTrue(blade(test, restored, 1).getPlot().getEmbeddedLevelAccessor().getBlockEntity(CARGO)
            instanceof BarrelBlockEntity barrel && barrel.getItem(1).is(Items.EMERALD)
            && barrel.getItem(1).getCount() == 9, "upper inventory");
        test.assertTrue(restored.bases().retractAll(level), "cleanup");
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialForcedReplacement(GameTestHelper test) {
        forcedReplacement(test, Direction.UP);
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialHorizontalForcedReplacement(GameTestHelper test) {
        forcedReplacement(test, Direction.SOUTH);
    }

    private static void forcedReplacement(GameTestHelper test, Direction direction) {
        var level = test.getLevel();
        var hub = place(test, direction);
        var pos = hub.getBlockPos();
        test.assertTrue(hub.bases().assemble(0, level), "assemble lower blade");
        var low = blade(test, hub, 0);
        low.getPlot().getEmbeddedLevelAccessor().setBlock(CARGO, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
        test.setBlock(HUB.relative(direction), Blocks.STONE);
        test.runAfterDelay(3, () -> {
            test.assertTrue(level.getBlockState(pos).isAir() && level.getBlockState(pos.relative(direction)).is(Blocks.STONE)
                && low.isRemoved() && takeDrop(test).has(DataComponents.BLOCK_ENTITY_DATA),
                "forced replacement keeps the new block and recovers cargo exactly once");
            test.succeed();
        });
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialSableMove(GameTestHelper test) {
        sableMove(test, Direction.UP);
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialHorizontalSableMove(GameTestHelper test) {
        sableMove(test, Direction.EAST);
    }

    private static void sableMove(GameTestHelper test, Direction direction) {
        var level = test.getLevel();
        var hub = place(test, direction);
        var from = hub.getBlockPos();
        var outer = from.relative(direction);
        var to = from.east(2);
        test.assertTrue(hub.bases().ensureCount(1) && hub.bases().assembleAll(level), "assemble before move");
        var low = blade(test, hub, 0);
        var high = blade(test, hub, 1);
        high.getPlot().getEmbeddedLevelAccessor().setBlock(CARGO, Blocks.IRON_BLOCK.defaultBlockState(), 2);
        var transform = new SubLevelAssemblyHelper.AssemblyTransform(from, to, 1, Rotation.COUNTERCLOCKWISE_90, level);
        SubLevelAssemblyHelper.moveBlocks(level, transform, List.of(outer, from));
        test.runAfterDelay(3, () -> {
            var moved = pair(test, to, Rotation.COUNTERCLOCKWISE_90.rotate(direction));
            test.assertTrue(level.getBlockState(from).isAir() && level.getBlockState(outer).isAir()
                && drops(test).isEmpty(), "Sable moves both blocks without any drops");
            test.assertTrue(blade(test, moved, 0) == low && blade(test, moved, 1) == high
                && high.getPlot().getEmbeddedLevelAccessor().getBlockState(CARGO).is(Blocks.IRON_BLOCK),
                "binding and cargo survive movement");
            test.assertTrue(moved.bases().retractAll(level), "cleanup moved rotor");
            test.succeed();
        });
    }
}
