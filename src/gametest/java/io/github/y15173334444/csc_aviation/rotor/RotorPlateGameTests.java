package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** 从子级薄片拆除整机。 / Dismantle the complete rotor through a plate in a blade plot. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RotorPlateGameTests {
    private static final BlockPos HUB = new BlockPos(7, 3, 7);
    private static final BlockPos CARGO = new BlockPos(1, 0, 0);

    private static CyclicRotorBlockEntity place(GameTestHelper test) {
        test.setBlock(HUB, Aviation.CYCLIC_ROTOR.get());
        return (CyclicRotorBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(HUB));
    }

    private static ServerSubLevel blade(GameTestHelper test, CyclicRotorBlockEntity hub, int index) {
        var sub = RotorBaseManager.resolve(test.getLevel(), hub.bases().bases().get(index));
        test.assertTrue(sub != null, "live blade " + index);
        return sub;
    }

    private static boolean near(double coordinate, int pixels) {
        return Math.abs(coordinate * 16 - pixels) <= .1 + 1e-6;
    }

    private static BlockState sail() {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:white_sail"))
            .defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
    }

    @GameTest(template = "rotor_empty")
    public static void singleOutwardPlate(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        test.assertTrue(hub.bases().assemble(0, level), "mount");
        var plot = blade(test, hub, 0).getPlot();
        var root = plot.getCenterBlock();
        var bounds = plot.getBoundingBox();
        test.assertTrue(root.equals(new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ()))
            && root.equals(new BlockPos(bounds.maxX(), bounds.maxY(), bounds.maxZ())), "only the plot origin");
        var state = level.getBlockState(root);
        test.assertTrue(state.is(Aviation.BLADE_BASE.get()) && !state.hasBlockEntity(), "plain plate at origin");
        var outline = state.getShape(level, root).bounds();
        test.assertTrue(near(outline.minX, 12) && near(outline.maxX, 16), "outward outline " + outline);
        var box = state.getCollisionShape(level, root).bounds();
        test.assertTrue(near(box.minX, 12) && near(box.maxX, 16) && near(box.minY, 3) && near(box.maxY, 13)
            && near(box.minZ, 3) && near(box.maxZ, 13), "thin centered collision box " + box);
        var blocks = plot.getEmbeddedLevelAccessor();
        test.assertTrue(blocks.getBlockState(CARGO).isAir() && blocks.setBlock(CARGO, sail(), 2), "free +X face");
        test.assertTrue(plot.getLiftProviders().size() == 1, "first sail registered");
        test.assertTrue(hub.bases().retractAll(level), "normal retraction");
        test.runAfterDelay(2, () -> {
            test.assertTrue(level.getBlockEntity(hub.getBlockPos()) == hub && hub.bases().bases().getFirst().hasStructure()
                && drops(test).isEmpty(), "retraction must keep the loaded hub");
            test.succeed();
        });
    }

    private record Rig(CyclicRotorBlockEntity hub, ServerSubLevel first, ServerSubLevel second) {}

    private static Rig loadedPair(GameTestHelper test) {
        var hub = place(test);
        test.assertTrue(hub.bases().ensureCount(2) && hub.bases().assembleAll(test.getLevel()), "two mounts");
        var first = blade(test, hub, 0);
        var second = blade(test, hub, 1);
        test.assertTrue(first.getPlot().getEmbeddedLevelAccessor().setBlock(CARGO, sail(), 2), "first sail");
        var blocks = second.getPlot().getEmbeddedLevelAccessor();
        test.assertTrue(blocks.setBlock(CARGO, Blocks.BARREL.defaultBlockState(), 2), "second barrel");
        ((BarrelBlockEntity) blocks.getBlockEntity(CARGO)).setItem(4, new ItemStack(Items.EMERALD, 13));
        return new Rig(hub, first, second);
    }

    private static InteractionResult wrench(Player player, BlockPos root) {
        player.setShiftKeyDown(true);
        var state = player.level().getBlockState(root);
        var face = state.getShape(player.level(), root).bounds().minX;
        var hit = new BlockHitResult(Vec3.atCenterOf(root).add(face - .5, 0, 0), Direction.WEST, root, false);
        return Aviation.BLADE_BASE.get().onSneakWrenched(state, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    // 限定当前场地，避免批次内其他用例的掉落影响计数。
    // Restrict counting to this hub, even when other tests drop items in the same batch.
    private static List<ItemEntity> drops(GameTestHelper test) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(HUB)).inflate(3));
    }

    private static void verifyPackedPair(GameTestHelper test, Rig rig, ItemStack stack) {
        var level = test.getLevel();
        test.assertTrue(level.getBlockState(rig.hub().getBlockPos()).isAir() && rig.first().isRemoved()
            && rig.second().isRemoved(), "hub and both original plots removed");
        test.assertTrue(stack.is(Aviation.CYCLIC_ROTOR_ITEM.get()) && stack.getCount() == 1
            && stack.has(DataComponents.BLOCK_ENTITY_DATA), "one packed hub");
        var restored = place(test);
        restored.loadWithComponents(stack.get(DataComponents.BLOCK_ENTITY_DATA).copyTag(), level.registryAccess());
        var manager = restored.bases();
        test.assertTrue(manager.count() == 2 && manager.bases().stream().allMatch(base ->
            !base.assembled && base.subLevelId == null && base.hasStructure()), "two stowed payloads");
        test.assertTrue(manager.assembleAll(level), "remount both");
        var first = blade(test, restored, 0).getPlot().getEmbeddedLevelAccessor();
        var second = blade(test, restored, 1).getPlot().getEmbeddedLevelAccessor();
        test.assertTrue(first.getBlockState(BlockPos.ZERO).is(Aviation.BLADE_BASE.get())
            && second.getBlockState(BlockPos.ZERO).is(Aviation.BLADE_BASE.get()), "both plates restored");
        test.assertTrue(first.getBlockState(CARGO) == sail(), "first sail and orientation");
        test.assertTrue(second.getBlockEntity(CARGO) instanceof BarrelBlockEntity barrel
            && barrel.getItem(4).is(Items.EMERALD) && barrel.getItem(4).getCount() == 13, "second inventory");
        test.assertTrue(manager.retractAll(level), "cleanup");
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void wrenchSecondPlate(GameTestHelper test) {
        var rig = loadedPair(test);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        test.assertTrue(wrench(player, rig.second().getPlot().getCenterBlock()).consumesAction(), "plate wrench");
        test.assertTrue(player.getInventory().countItem(Aviation.CYCLIC_ROTOR_ITEM.get()) == 1
            && drops(test).isEmpty(), "deliver once to inventory");
        verifyPackedPair(test, rig, player.getInventory().getItem(0));
    }

    private static ItemStack takeSingleDrop(GameTestHelper test) {
        var items = drops(test);
        test.assertTrue(items.size() == 1, "one drop near the hub, got " + items.size());
        var drop = items.getFirst();
        var stack = drop.getItem().copy();
        drop.discard();
        return stack;
    }

    @GameTest(template = "rotor_empty")
    public static void harvestFirstPlate(GameTestHelper test) {
        var rig = loadedPair(test);
        var level = test.getLevel();
        var pos = rig.first().getPlot().getCenterBlock();
        var state = level.getBlockState(pos);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        test.assertTrue(state.getDestroySpeed(level, pos) >= 0 && state.canHarvestBlock(level, pos, player),
            "iron pickaxe must harvest the plate");
        test.assertTrue(state.onDestroyedByPlayer(level, pos, player, true, level.getFluidState(pos)), "mine plate");
        state.getBlock().playerDestroy(level, player, pos, state, null, player.getMainHandItem());
        test.assertTrue(player.getInventory().countItem(Aviation.CYCLIC_ROTOR_ITEM.get()) == 0, "no extra reward");
        verifyPackedPair(test, rig, takeSingleDrop(test));
    }

    @GameTest(template = "rotor_empty")
    public static void explodePlate(GameTestHelper test) {
        var rig = loadedPair(test);
        var level = test.getLevel();
        var pos = rig.second().getPlot().getCenterBlock();
        var blast = new Explosion(level, null, pos.getX(), pos.getY(), pos.getZ(), 2, false,
            Explosion.BlockInteraction.DESTROY);
        level.getBlockState(pos).onBlockExploded(level, pos, blast);
        verifyPackedPair(test, rig, takeSingleDrop(test));
    }

    @GameTest(template = "rotor_empty")
    public static void destroyPlateWithoutPlayer(GameTestHelper test) {
        var rig = loadedPair(test);
        test.assertTrue(test.getLevel().destroyBlock(rig.second().getPlot().getCenterBlock(), true), "remove plate");
        test.runAfterDelay(2, () -> verifyPackedPair(test, rig, takeSingleDrop(test)));
    }

    @GameTest(template = "rotor_empty")
    public static void destroyBarePlateWithoutPlayer(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        test.assertTrue(hub.bases().assemble(0, level), "mount a bare plate");
        var sub = blade(test, hub, 0);
        test.assertTrue(level.destroyBlock(sub.getPlot().getCenterBlock(), true), "remove the last block");
        test.runAfterDelay(2, () -> {
            test.assertTrue(level.getBlockState(hub.getBlockPos()).isAir() && sub.isRemoved(),
                "empty plot and hub removed");
            var stack = takeSingleDrop(test);
            test.assertTrue(stack.is(Aviation.CYCLIC_ROTOR_ITEM.get()) && stack.getCount() == 1
                && !stack.has(DataComponents.BLOCK_ENTITY_DATA), "one blank hub for an unloaded plate");
            test.succeed();
        });
    }

    @GameTest(template = "rotor_empty")
    public static void migrateLiveSparAroundSail(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        var manager = hub.bases();
        test.assertTrue(manager.assemble(0, level), "mount");
        var sub = blade(test, hub, 0);
        var blocks = sub.getPlot().getEmbeddedLevelAccessor();
        var plate = Aviation.BLADE_BASE.get();
        test.assertTrue(blocks.setBlock(CARGO, sail(), 2), "non-prefab sail at +1");
        for (int x = 2; x <= 4; ++x)
            test.assertTrue(blocks.setBlock(new BlockPos(x, 0, 0), plate.defaultBlockState(), 2), "old spar +" + x);

        // 重载后由核心真实 tick 迁移，再留一刻捕获潜在的延迟拆除。
        // Let the hub tick migrate the saved blade and allow time for any unintended deferred removal.
        var saved = new CompoundTag();
        manager.save(saved);
        manager.load(saved);
        test.runAfterDelay(3, () -> {
            test.assertTrue(level.getBlockEntity(hub.getBlockPos()) == hub && blade(test, hub, 0) == sub
                && drops(test).isEmpty(), "migration must keep the same hub and plot");
            test.assertTrue(blocks.getBlockState(BlockPos.ZERO).is(plate) && blocks.getBlockState(CARGO) == sail()
                && sub.getPlot().getLiftProviders().size() == 1, "preserve the root and working sail");
            for (int x = 2; x <= 4; ++x)
                test.assertTrue(blocks.getBlockState(new BlockPos(x, 0, 0)).isAir(), "remove old spar +" + x);
            test.assertTrue(manager.retractAll(level) && manager.bases().getFirst().hasStructure(), "store sail");
            test.succeed();
        });
    }

    @GameTest(template = "rotor_empty")
    public static void migrateLoadedSparTip(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        var manager = hub.bases();
        test.assertTrue(manager.assemble(0, level), "mount");
        var old = blade(test, hub, 0).getPlot().getEmbeddedLevelAccessor();
        for (int x = 1; x <= 4; ++x)
            test.assertTrue(old.setBlock(BlockPos.ZERO.east(x), Aviation.BLADE_BASE.get().defaultBlockState(), 2),
                "old spar +" + x);
        var tip = BlockPos.ZERO.east(5);
        test.assertTrue(old.setBlock(tip, Blocks.BARREL.defaultBlockState(), 2), "barrel at former spar tip");
        ((BarrelBlockEntity) old.getBlockEntity(tip)).setItem(2, new ItemStack(Items.DIAMOND, 7));
        var saved = new CompoundTag();
        manager.save(saved);
        manager.load(saved);
        test.runAfterDelay(10, () -> {
            var blocks = blade(test, hub, 0).getPlot().getEmbeddedLevelAccessor();
            test.assertTrue(blocks.getBlockState(BlockPos.ZERO).is(Aviation.BLADE_BASE.get())
                && blocks.getBlockState(tip).isAir() && drops(test).isEmpty(), "only the new plate remains");
            test.assertTrue(blocks.getBlockEntity(CARGO) instanceof BarrelBlockEntity barrel
                && barrel.getItem(2).is(Items.DIAMOND) && barrel.getItem(2).getCount() == 7,
                "the loaded barrel must attach to the new plate without splitting");
            test.assertTrue(manager.retractAll(level) && manager.bases().getFirst().hasStructure(),
                "the migrated payload retracts with the hub");
            test.succeed();
        });
    }

    @GameTest(template = "rotor_empty")
    public static void onlyPairedRootOwnsHub(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        test.assertTrue(hub.bases().assemble(0, level), "mount");
        var sub = blade(test, hub, 0);
        var base = hub.bases().bases().getFirst();
        var root = sub.getPlot().getCenterBlock();
        var owner = RotorPhysics.plateOwner(level, root);
        test.assertTrue(owner != null && owner.hub() == hub && owner.base() == base && owner.blade() == sub,
            "root resolves its live owner");
        var binding = base.binding;
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        try {
            base.binding = UUID.randomUUID();
            test.assertTrue(RotorPhysics.plateOwner(level, root) == null, "stale binding cannot claim the plot");
            test.assertTrue(!level.getBlockState(root).onDestroyedByPlayer(level, root, player, true,
                level.getFluidState(root)), "a temporarily unresolved paired root is protected");
        } finally {
            base.binding = binding;
        }
        // 模拟命令放出的同名方块，不能用非根位置拆除整机。
        // A second plate placed by a command is not a second dismantling handle.
        var copy = root.east();
        test.assertTrue(level.setBlock(copy, Aviation.BLADE_BASE.get().defaultBlockState(), 2), "extra plate");
        test.assertTrue(RotorPhysics.plateOwner(level, copy) == null, "reject non-root in a valid plot");
        test.assertTrue(level.getBlockState(copy).onDestroyedByPlayer(level, copy, player, true,
            level.getFluidState(copy)), "clean up an orphaned spar fragment");
        test.runAfterDelay(2, () -> {
            test.assertTrue(level.getBlockEntity(hub.getBlockPos()) == hub && blade(test, hub, 0) == sub
                && level.getBlockState(root).is(Aviation.BLADE_BASE.get()) && drops(test).isEmpty(),
                "non-root removal leaves rotor intact");
            test.assertTrue(hub.bases().retractAll(level) && !base.hasStructure(), "empty retraction");
            test.succeed();
        });
    }

    @GameTest(template = "rotor_empty")
    public static void protectedHubVetoesPlateBreak(GameTestHelper test) {
        var rig = loadedPair(test);
        var level = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var hubPos = rig.hub().getBlockPos();
        var root = rig.second().getPlot().getCenterBlock();
        int[] denied = {0};
        Consumer<BlockEvent.BreakEvent> protect = event -> {
            if (event.getLevel() == level && event.getPlayer() == player
                && event.getPos().equals(denied[0] == 0 ? root : hubPos)) {
                ++denied[0];
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, protect);
        try {
            wrench(player, root);
            test.assertTrue(denied[0] == 1 && player.getInventory().isEmpty(), "wrench checks the plate first");
            wrench(player, root);
            test.assertTrue(denied[0] == 2 && player.getInventory().isEmpty(), "wrench must honor hub protection");
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            test.assertTrue(!level.getBlockState(root).onDestroyedByPlayer(level, root, player, true,
                level.getFluidState(root)) && denied[0] == 3, "mining must honor the protected hub");
        } finally {
            NeoForge.EVENT_BUS.unregister(protect);
        }
        test.assertTrue(level.getBlockEntity(hubPos) == rig.hub() && blade(test, rig.hub(), 0) == rig.first()
            && blade(test, rig.hub(), 1) == rig.second() && level.getBlockState(root).is(Aviation.BLADE_BASE.get()),
            "cancellation must leave both plots live");
        test.assertTrue(drops(test).isEmpty() && player.getInventory().countItem(Aviation.CYCLIC_ROTOR_ITEM.get()) == 0,
            "no payment for a canceled break");
        test.assertTrue(rig.hub().bases().retractAll(level), "cleanup");
        test.succeed();
    }
}
