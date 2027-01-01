package io.github.y15173334444.csc_aviation.bearing;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import io.github.y15173334444.csc_aviation.node.BearingNodes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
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

/** 检查本体、薄片与载荷的所有权。 / Check ownership of the bearing, plate and live cargo. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BearingAssemblyGameTests {
    private static final BlockPos HUB = new BlockPos(7, 3, 7);
    private static final BlockPos CARGO = BlockPos.ZERO.above();

    @GameTest(template = "rotor_empty", batch = "bearing_assembly")
    public static void unloadAndReloadKeepsTheOriginalPlate(GameTestHelper test) {
        exercise(test, true, rig -> {
            var hub = rig.hub;
            var saved = hub.saveWithoutMetadata(rig.level.registryAccess());
            test.assertTrue(saved.hasUUID("BearingBody") && saved.getUUID("BearingBody").equals(rig.body.getUniqueId())
                && saved.hasUUID("csc_aviation:bearing_binding"), "world save carries the live pair");
            hub.onChunkUnloaded();
            test.assertTrue(!hub.assembly().connected() && BearingAssembly.owner(rig.level, rig.root) == null
                && BearingAssembly.bound(rig.level, rig.root), "unload releases the joint, not the plate");
            var player = test.makeMockPlayer(GameType.SURVIVAL);
            test.assertTrue(!rig.level.getBlockState(rig.root).onDestroyedByPlayer(rig.level, rig.root, player, true,
                rig.level.getFluidState(rig.root)), "a temporarily unloaded owner still protects the plate");
            hub.loadWithComponents(saved, rig.level.registryAccess());
            hub.onLoad();
        }, rig -> {
            rig.checkAttached();
            rig.checkCargo();
            test.assertTrue(rig.drops().isEmpty(), "nothing drops on reload");
        });
    }

    @GameTest(template = "rotor_empty", batch = "bearing_assembly")
    public static void forcedOwnerRemovalWaitsForOriginalPair(GameTestHelper test) {
        exercise(test, true, rig -> {
            // 模拟强制替换恰逢配对信息不可用。只有原来的配对恢复后才允许拆片。
            // Force replacement while the binding is unavailable. Restore the exact pair before retry.
            var saved = rig.body.getUserDataTag();
            rig.body.setUserDataTag(new CompoundTag());
            test.assertTrue(rig.level.removeBlock(rig.hub.getBlockPos(), false), "replace bearing");
            test.assertTrue(rig.level.getBlockState(rig.root).is(Aviation.BEARING_PLATE.get()),
                "do not act on an unverified plot");
            rig.body.setUserDataTag(saved);
        }, Rig::checkReleased);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_assembly")
    public static void miningPlateLeavesTheLoadedBarrelInPlace(GameTestHelper test) {
        exercise(test, true, rig -> rig.mine(rig.root), Rig::checkHarvest);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_assembly")
    public static void miningBearingReleasesItsLoadedPlate(GameTestHelper test) {
        exercise(test, true, rig -> rig.mine(rig.hub.getBlockPos()), Rig::checkHarvest);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_assembly")
    public static void destroyingAnEmptyPlateRemovesItsBearingOnce(GameTestHelper test) {
        exercise(test, false, rig -> test.assertTrue(rig.level.destroyBlock(rig.root, true),
            "remove the last block without a player"), rig -> {
            test.assertTrue(rig.body.isRemoved() && rig.level.isEmptyBlock(rig.hub.getBlockPos()),
                "removing an empty plate must not regenerate it");
            rig.checkSingleDrop();
        });
    }

    @GameTest(template = "rotor_empty", batch = "bearing_assembly")
    public static void canceledWrenchRestoresTheLiveBinding(GameTestHelper test) {
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND,
            new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("create:wrench"))));
        exercise(test, true, rig -> {
            var pos = rig.hub.getBlockPos();
            var binding = rig.hub.assembly().bindingId();
            int[] events = {0};
            Consumer<BlockEvent.EntityPlaceEvent> cancel = event -> {
                if (event.getLevel() == rig.level && event.getEntity() == player && event.getPos().equals(pos)) {
                    events[0]++;
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, cancel);
            try {
                // ItemStack 入口触发 NeoForge 的快照、放置事件及撤销。恢复后可能是新方块实体。
                // Go through NeoForge snapshots and rollback. Restoration may create a new block entity.
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.WEST, pos, false);
                var result = player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                test.assertTrue(events[0] == 1 && result == InteractionResult.FAIL, "cancel a real wrench use");
            } finally {
                NeoForge.EVENT_BUS.unregister(cancel);
            }
            test.assertTrue(rig.level.getBlockEntity(pos) instanceof PhysicsBearingBlockEntity, "restore the bearing");
            rig.hub = (PhysicsBearingBlockEntity) rig.level.getBlockEntity(pos);
            test.assertTrue(binding.equals(rig.hub.assembly().bindingId()),
                "the restored owner must retain its original binding");
        }, rig -> {
            rig.checkAttached();
            rig.checkCargo();
            test.assertTrue(!rig.hub.saveWithoutMetadata(rig.level.registryAccess()).contains("RemoteControl")
                && rig.drops().isEmpty()
                && player.getInventory().countItem(Aviation.PHYSICS_BEARING_ITEM.get()) == 0,
                "rollback must discard obsolete settings and suppress deferred rewards");
        });
    }

    @GameTest(template = "rotor_empty", batch = "bearing_assembly")
    public static void wrenchMovesTheProgramButLeavesTheLoad(GameTestHelper test) {
        exercise(test, true, rig -> {
            var player = test.makeMockPlayer(GameType.SURVIVAL);
            player.setShiftKeyDown(true);
            var hit = new BlockHitResult(Vec3.atCenterOf(rig.root).add(0, .5, 0), Direction.UP, rig.root, false);
            var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(Aviation.BEARING_PLATE.get().onSneakWrenched(rig.level.getBlockState(rig.root), context)
                .consumesAction(), "wrench the plate");
            var item = player.getInventory().getItem(0);
            test.assertTrue(player.getInventory().countItem(Aviation.PHYSICS_BEARING_ITEM.get()) == 1
                && item.has(DataComponents.BLOCK_ENTITY_DATA), "one packed bearing");
            var tag = item.get(DataComponents.BLOCK_ENTITY_DATA).copyTag();
            test.assertTrue(!tag.contains("BearingBody") && !tag.contains("csc_aviation:bearing_binding") && !tag.contains("RemoteControl"),
                "the item cannot claim a live sub-level");
            rig.moved = rig.place(HUB.east(4));
            rig.moved.loadWithComponents(tag, rig.level.registryAccess());
            test.assertTrue(rig.moved.assembly().child() == null, "placement starts without a binding");
        }, rig -> {
            rig.checkReleased();
            test.assertTrue(rig.drops().isEmpty(), "restore the bearing without extra drops");
            var graph = rig.moved.saveWithoutMetadata(rig.level.registryAccess()).getCompound("graph");
            var nodes = graph.getList("nodes", Tag.TAG_COMPOUND);
            test.assertTrue(nodes.size() == 1 && BearingNodes.NODE_ID.equals(nodes.getCompound(0).getString("cid"))
                && nodes.getCompound(0).getFloat("p2") == -63 && nodes.getCompound(0).getInt("pcount") == 4
                && !nodes.getCompound(0).contains("ctp"), "restore the programmed angle without a target field");
            var replacement = rig.moved.assembly().child();
            test.assertTrue(replacement != null && replacement != rig.body && rig.moved.assembly().connected()
                && replacement.getPlot().getEmbeddedLevelAccessor().getBlockState(CARGO).isAir(),
                "a new plate must not duplicate the barrel");
        });
    }

    // 由真实方块 tick 创建薄片。拆除后再等三刻，捕获延迟回调的重复掉落或误重建。
    // Let the block tick create its plate. Wait three more ticks for deferred drops or an unintended rebuild.
    private static void exercise(GameTestHelper test, boolean loaded, Consumer<Rig> act, Consumer<Rig> verify) {
        var rig = new Rig(test);
        test.runAfterDelay(4, () -> {
            try {
                rig.inspectPlate();
                if (loaded) rig.loadBarrel();
                act.accept(rig);
            } catch (RuntimeException failure) {
                rig.cleanup();
                throw failure;
            }
        });
        test.runAfterDelay(7, () -> {
            try {
                verify.accept(rig);
            } finally {
                rig.cleanup();
            }
            test.succeed();
        });
    }

    private static final class Rig {
        final GameTestHelper test;
        final ServerLevel level;
        PhysicsBearingBlockEntity hub;
        PhysicsBearingBlockEntity moved;
        ServerSubLevel body;
        BlockPos root;
        BarrelBlockEntity barrel;

        Rig(GameTestHelper test) {
            this.test = test;
            level = test.getLevel();
            hub = place(HUB);
            // 预置非空图和非默认设置，区分镐挖与扳手的掉落内容。
            // Use a nonempty graph and a nondefault setting to distinguish mining from relocation.
            var data = hub.saveWithoutMetadata(level.registryAccess());
            var node = new CompoundTag();
            node.putInt("id", 1);
            node.putString("type", "custom");
            node.putString("cid", BearingNodes.NODE_ID);
            // 用旧存档验证迁移时只保留本机程序。 / Exercise a legacy save with obsolete control data.
            data.putBoolean("RemoteControl", true);
            var text = new CompoundTag();
            text.putString("pos", "22000000 54 58");
            node.put("ctp", text);
            node.putInt("pcount", 5);
            node.putFloat("p0", 1);
            node.putFloat("p2", -63);
            node.putFloat("p3", 30);
            var nodes = new ListTag();
            nodes.add(node);
            var graph = data.getCompound("graph");
            graph.put("nodes", nodes);
            graph.putInt("nextId", 2);
            data.remove("hostGraphGen");
            hub.loadWithComponents(data, level.registryAccess());
        }

        private PhysicsBearingBlockEntity place(BlockPos relative) {
            test.setBlock(relative, Aviation.PHYSICS_BEARING.get());
            return (PhysicsBearingBlockEntity) level.getBlockEntity(test.absolutePos(relative));
        }

        private void inspectPlate() {
            body = hub.assembly().child();
            test.assertTrue(body != null, "spawn a plate automatically without a motor");
            root = body.getPlot().getCenterBlock();
            checkAttached();
            var bounds = body.getPlot().getBoundingBox();
            test.assertTrue(bounds.volume() == 1 && level.isEmptyBlock(root.above()),
                "one plate with its outer face free");
        }

        private void checkAttached() {
            test.assertTrue(hub.assembly().connected() && hub.assembly().child() == body
                && level.getBlockState(root).is(Aviation.BEARING_PLATE.get())
                && BearingAssembly.owner(level, root) == hub, "one live joint to the original plate");
            // 仅统计场地内的薄片，同批其他测试也会创建地块。
            // Count only nearby plates because the other tests create plots concurrently.
            var center = JOMLConversion.atCenterOf(hub.getBlockPos());
            long count = SubLevelContainer.getContainer(level).getAllSubLevels().stream()
                .filter(sub -> !sub.isRemoved() && sub.logicalPose().position().distance(center) < 2)
                .filter(sub -> level.getBlockState(sub.getPlot().getCenterBlock()).is(Aviation.BEARING_PLATE.get()))
                .count();
            test.assertTrue(count == 1, "expected exactly one nearby plate, found " + count);
        }

        private void loadBarrel() {
            var blocks = body.getPlot().getEmbeddedLevelAccessor();
            test.assertTrue(blocks.setBlock(CARGO, Blocks.BARREL.defaultBlockState(), 3), "place barrel on plate");
            barrel = (BarrelBlockEntity) blocks.getBlockEntity(CARGO);
            barrel.setItem(4, new ItemStack(Items.EMERALD, 13));
        }

        private void mine(BlockPos pos) {
            var player = test.makeMockPlayer(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            var state = level.getBlockState(pos);
            var be = level.getBlockEntity(pos);
            test.assertTrue(state.canHarvestBlock(level, pos, player)
                && state.onDestroyedByPlayer(level, pos, player, true, level.getFluidState(pos)), "mine " + pos);
            state.getBlock().playerDestroy(level, player, pos, state, be, player.getMainHandItem());
            test.assertTrue(player.getInventory().countItem(Aviation.PHYSICS_BEARING_ITEM.get()) == 0,
                "no second reward in inventory");
        }

        private void checkCargo() {
            test.assertTrue(!body.isRemoved() && SubLevelContainer.getContainer(level).getSubLevel(body.getUniqueId()) == body
                && level.getBlockEntity(root.above()) == barrel && !barrel.isRemoved()
                && barrel.getItem(4).is(Items.EMERALD) && barrel.getItem(4).getCount() == 13,
                "preserve the same physical body, barrel and inventory");
        }

        private void checkReleased() {
            checkCargo();
            test.assertTrue(level.isEmptyBlock(hub.getBlockPos()) && level.isEmptyBlock(root)
                && !BearingAssembly.bound(level, root) && !hub.assembly().connected(), "remove only the linked halves");
        }

        private void checkHarvest() {
            checkReleased();
            checkSingleDrop();
        }

        private List<ItemEntity> drops() {
            return level.getEntitiesOfClass(ItemEntity.class, new AABB(hub.getBlockPos()).inflate(3));
        }

        private void checkSingleDrop() {
            var items = drops();
            test.assertTrue(items.size() == 1, "expected one drop, found " + items.size());
            var item = items.getFirst().getItem();
            test.assertTrue(item.is(Aviation.PHYSICS_BEARING_ITEM.get()) && item.getCount() == 1
                && !item.has(DataComponents.BLOCK_ENTITY_DATA), "drop only one blank bearing");
        }

        private void cleanup() {
            drops().forEach(ItemEntity::discard);
            if (moved != null) level.removeBlock(moved.getBlockPos(), false);
            if (level.getBlockEntity(hub.getBlockPos()) == hub) level.removeBlock(hub.getBlockPos(), false);
            var container = SubLevelContainer.getContainer(level);
            if (body != null && !body.isRemoved() && container.getSubLevel(body.getUniqueId()) == body)
                container.removeSubLevel(body, SubLevelRemovalReason.REMOVED);
        }
    }
}
