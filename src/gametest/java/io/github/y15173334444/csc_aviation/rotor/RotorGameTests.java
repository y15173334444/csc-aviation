package io.github.y15173334444.csc_aviation.rotor;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeContext;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import io.github.y15173334444.csc_aviation.node.CyclicPitchNodes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.block.RotorMount;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 真实服务端上的物理与传动回归。 / Exercise actual server plots and kinetic networks. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RotorGameTests {
    private static final BlockPos HUB = new BlockPos(7, 3, 7);

    private static CyclicRotorBlockEntity place(GameTestHelper test) {
        test.setBlock(HUB, Aviation.CYCLIC_ROTOR.get());
        return (CyclicRotorBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(HUB));
    }

    @GameTest(template = "rotor_empty")
    public static void bladeRoundTrip(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        var manager = hub.bases();
        test.assertTrue(manager.ensureCount(8), "configure eight mounts");
        test.assertTrue(manager.assemble(0, level), "assemble new blade");
        var base = manager.bases().getFirst();
        var child = RotorBaseManager.resolve(level, base);
        test.assertTrue(child != null, "resolve live blade");
        assertRootRadius(test, hub, child, CyclicPitchMath.mountRadius(8));
        test.assertTrue(hub.getRequiredItems(hub.getBlockState()).isInvalid(), "no live plot in schematics");
        var embedded = child.getPlot().getEmbeddedLevelAccessor();
        test.assertTrue(embedded.getBlockState(BlockPos.ZERO).is(Aviation.BLADE_BASE.get()), "root");
        var cargo = new BlockPos(-1, 0, 0);
        test.assertTrue(embedded.setBlock(cargo, Blocks.GOLD_BLOCK.defaultBlockState(), 2), "place cargo");
        test.runAfterDelay(3, () -> {
            test.assertTrue(base.assembled, "base remains assembled");
            test.assertTrue(embedded.getBlockState(cargo).is(Blocks.GOLD_BLOCK), "cargo still attached");
            test.assertTrue(manager.retract(0, level), "retract with cargo");
            test.assertTrue(base.hasStructure(), "stored template missing");
            var saved = new CompoundTag();
            manager.save(saved);
            test.assertTrue(!saved.getList("Bases", 10).getCompound(0).contains("Radius"), "no stored radius");
            test.assertTrue(!manager.deleteBase(0), "protect stored template");
            var cost = hub.getRequiredItems(hub.getBlockState());
            test.assertTrue(!cost.isInvalid() && cost.getRequiredItems().stream()
                .anyMatch(row -> row.stack.is(Blocks.GOLD_BLOCK.asItem()) && row.stack.getCount() == 1),
                "price safe cargo");
            test.assertTrue(manager.assemble(0, level), "restore blade");
            var live = RotorBaseManager.resolve(level, base);
            assertRootRadius(test, hub, live, CyclicPitchMath.mountRadius(8));
            var restored = live.getPlot().getEmbeddedLevelAccessor();
            test.assertTrue(restored.getBlockState(cargo).is(Blocks.GOLD_BLOCK), "negative offset");
            test.assertTrue(restored.getBlockState(BlockPos.ZERO).is(Aviation.BLADE_BASE.get()), "root drift");
            restored.setBlock(cargo, Blocks.AIR.defaultBlockState(), 2);
            test.assertTrue(manager.retract(0, level), "retract empty blade");
            test.assertTrue(!base.hasStructure() && manager.deleteBase(0), "empty blade should delete");
            test.succeed();
        });
    }

    private static void assertRootRadius(GameTestHelper test, CyclicRotorBlockEntity hub,
                                         ServerSubLevel child, double expected) {
        var root = RotorPhysics.plateCenter(child.getPlot().getCenterBlock());
        var world = child.logicalPose().transformPosition(root, new Vector3d());
        test.assertTrue(Math.abs(world.y - (hub.getBlockPos().getY() + .5)) < 1e-4, "plate at hub mid-height");
        double radius = world.distance(RotorPhysics.center(hub));
        test.assertTrue(Math.abs(radius - expected) < 1e-4, "configured radius " + expected + ", got " + radius);
    }

    @GameTest(template = "rotor_empty")
    public static void singleInputPlacement(GameTestHelper test) {
        checkInputPlacement(test, place(test));
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialInputPlacement(GameTestHelper test) {
        test.setBlock(HUB, Aviation.COAXIAL_ROTOR.get());
        checkInputPlacement(test, (CyclicRotorBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(HUB)));
    }

    // 水平视角且不潜行时，只有核心能为新轴提供竖直方向。放好后再接马达。
    // Click while looking horizontally without sneaking. Only the hub can supply a preferred axis.
    private static void checkInputPlacement(GameTestHelper test, CyclicRotorBlockEntity hub) {
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setXRot(0);
        var pos = hub.getBlockPos();
        var bottom = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.DOWN, pos, false);
        var level = test.getLevel();
        var state = hub.getBlockState();
        var hand = InteractionHand.MAIN_HAND;
        test.assertTrue(state.useItemOn(ItemStack.EMPTY, level, player, hand, bottom)
            == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
            && state.useWithoutItem(level, player, bottom).consumesAction(), "empty hand still opens the graph");
        var shaftItem = new ItemStack(BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:shaft")));
        player.setItemInHand(InteractionHand.OFF_HAND, shaftItem);
        test.assertTrue(state.useItemOn(ItemStack.EMPTY, level, player, hand, bottom)
            == ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION, "empty main hand must allow offhand placement");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.setItemInHand(hand, shaftItem);
        test.useBlock(HUB, player, bottom.withDirection(Direction.EAST));
        test.assertTrue(level.getBlockState(pos.east()).isAir() && !player.getMainHandItem().isEmpty(),
            "side clicks must not place a shaft");
        for (String id : new String[]{"cogwheel", "large_cogwheel", "shaft"}) {
            var part = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:" + id));
            player.setItemInHand(hand, new ItemStack(part));
            test.useBlock(HUB, player, bottom);
            var placed = level.getBlockState(pos.below());
            test.assertTrue(placed.is(part) && placed.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y,
                id + " should snap to the bottom input");
            test.assertTrue(player.getMainHandItem().isEmpty(), "consume exactly one " + id);
            if (!id.equals("shaft")) test.setBlock(HUB.below(), Blocks.AIR);
        }
        test.setBlock(HUB.below(2), BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"))
            .defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        test.runAfterDelay(12, () -> {
            var shaft = (KineticBlockEntity) level.getBlockEntity(pos.below());
            test.assertTrue(hub.getSpeed() != 0 && hub.getSpeed() == shaft.getSpeed() && hub.actualRpm() == 0,
                "input follows the shaft even with the rotor stopped");
            test.setBlock(HUB.below(2), Blocks.AIR);
            test.runAfterDelay(4, () -> {
                test.assertTrue(hub.getSpeed() == 0 && shaft.getSpeed() == 0, "disconnected input stops");
                test.succeed();
            });
        });
    }

    @GameTest(template = "rotor_empty")
    public static void savedRotorOrientation(GameTestHelper test) {
        for (var block : new Block[] { Aviation.CYCLIC_ROTOR.get(),
            Aviation.COAXIAL_ROTOR.get(), Aviation.COAXIAL_ROTOR_TOP.get() }) {
            for (var facing : Direction.Plane.HORIZONTAL) {
                var upright = block.defaultBlockState().setValue(CyclicRotorBlock.FACING, facing);
                var legacy = NbtUtils.writeBlockState(upright);
                legacy.getCompound("Properties").remove("horizontal");
                var restored = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), legacy);
                test.assertTrue(RotorMount.outward(restored) == Direction.UP && RotorMount.arrow(restored) == facing,
                    "legacy upright state must keep its arrow");
                var wall = upright.setValue(CyclicRotorBlock.HORIZONTAL, true);
                var saved = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(wall));
                for (var rotation : Rotation.values()) {
                    var turned = saved.rotate(rotation);
                    test.assertTrue(RotorMount.outward(turned) == rotation.rotate(facing)
                        && RotorMount.arrow(turned) == Direction.UP, "rotate the axis, keep the arrow up");
                }
                for (var mirror : Mirror.values()) {
                    var mirrored = saved.mirror(mirror);
                    test.assertTrue(RotorMount.outward(mirrored) == mirror.mirror(facing)
                        && RotorMount.arrow(mirrored) == Direction.UP, "mirror the axis, keep the arrow up");
                }
            }
        }
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void horizontalSingleDrive(GameTestHelper test) {
        checkWallDrives(test, false);
    }

    @GameTest(template = "rotor_empty")
    public static void horizontalCoaxialDrive(GameTestHelper test) {
        checkWallDrives(test, true);
    }

    // 四条独立动力链同时放置。玩家视线垂直，确保由轴面决定方向。
    // Build four independent drive trains while looking down to rule out view-based alignment.
    private static void checkWallDrives(GameTestHelper test, boolean coaxial) {
        var level = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setXRot(90);
        var hand = InteractionHand.MAIN_HAND;
        var item = coaxial ? Aviation.COAXIAL_ROTOR_ITEM.get() : Aviation.CYCLIC_ROTOR_ITEM.get();
        var shaft = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:shaft"));
        var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"));
        for (var outward : Direction.Plane.HORIZONTAL) {
            var location = HUB.relative(outward, 4);
            var pos = test.absolutePos(location);
            var rear = outward.getOpposite();
            var input = pos.relative(rear);
            level.setBlock(input, shaft.defaultBlockState().setValue(BlockStateProperties.AXIS, outward.getAxis()), 3);
            var contact = Vec3.atCenterOf(pos).relative(rear, .5);
            var hit = new BlockHitResult(contact, outward, input, false);
            player.setItemInHand(hand, new ItemStack(item));
            test.assertTrue(item.place(new BlockPlaceContext(player, hand, player.getMainHandItem(), hit)).consumesAction(),
                "place on the " + outward + " shaft end");
            var hub = (CyclicRotorBlockEntity) level.getBlockEntity(pos);
            var state = level.getBlockState(pos);
            var block = (CyclicRotorBlock) state.getBlock();
            test.assertTrue(hub != null && hub.intact() && hub.isCoaxial() == coaxial
                && RotorMount.outward(state) == outward && RotorMount.arrow(state) == Direction.UP
                && block.getRotationAxis(state) == outward.getAxis(), "aligned hub " + outward);
            for (var face : Direction.values()) {
                test.assertTrue(block.hasShaftTowards(level, pos, state, face) == (face == rear),
                    "power only on the rear " + rear);
                test.assertTrue(block.getRotatedBlockState(state, face) == state, "wall arrow is fixed");
            }
            var rearHit = new BlockHitResult(contact, rear, pos, false);
            for (var id : new String[]{"cogwheel", "large_cogwheel", "shaft"}) {
                level.removeBlock(input, false);
                var part = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:" + id));
                player.setItemInHand(hand, new ItemStack(part));
                test.useBlock(location, player, rearHit);
                var placed = level.getBlockState(input);
                test.assertTrue(placed.is(part) && placed.getValue(BlockStateProperties.AXIS) == outward.getAxis()
                    && player.getMainHandItem().isEmpty(), id + " snaps to " + rear);
            }
            level.setBlock(pos.relative(rear, 2), motor.defaultBlockState().setValue(BlockStateProperties.FACING, outward), 3);
        }
        test.runAfterDelay(12, () -> {
            for (var outward : Direction.Plane.HORIZONTAL) {
                var pos = test.absolutePos(HUB.relative(outward, 4));
                var hub = (CyclicRotorBlockEntity) level.getBlockEntity(pos);
                var source = pos.relative(outward, -2);
                var command = new YawCommand(level, pos);
                var output = CyclicPitchNodes.behavior().evaluate(command).outputs();
                test.assertTrue(hub.getSpeed() != 0 && output[0] == (coaxial ? 90 : 100)
                    && (!coaxial || hub.actualRpm(1) == -110), "rear power and local control " + outward);
                level.removeBlock(source, false);
            }
            test.runAfterDelay(4, () -> {
                for (var outward : Direction.Plane.HORIZONTAL) {
                    var hub = (CyclicRotorBlockEntity) level.getBlockEntity(test.absolutePos(HUB.relative(outward, 4)));
                    test.assertTrue(hub.getSpeed() == 0 && hub.actualRpm() == 0, "disconnect " + outward);
                }
                test.succeed();
            });
        });
    }

    @GameTest(template = "rotor_empty")
    public static void bottomDrive(GameTestHelper test) {
        var hub = place(test);
        for (Direction side : Direction.values()) {
            test.assertTrue(Aviation.CYCLIC_ROTOR.get().hasShaftTowards(test.getLevel(), hub.getBlockPos(),
                hub.getBlockState(), side) == (side == Direction.DOWN), "only bottom accepts a shaft");
        }
        var command = new RotorControl(0, 0, 0, 10, 512, 0, RotorControl.Mode.RPM, false);
        hub.applyControl(command);
        test.assertTrue(hub.actualRpm() == 0, "unpowered hub");
        test.setBlock(HUB.below(), BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor")).defaultBlockState()
            .setValue(BlockStateProperties.FACING, Direction.UP));
        test.runAfterDelay(12, () -> {
            hub.applyControl(command);
            test.assertTrue(hub.actualRpm() == 512, "bottom input must power 512 RPM");
            test.setBlock(HUB.below(), Blocks.AIR);
            test.runAfterDelay(4, () -> {
                hub.applyControl(command);
                test.assertTrue(hub.actualRpm() == 0, "disconnected shaft");
                test.succeed();
            });
        });
    }

    @GameTest(template = "rotor_empty")
    public static void independentPitchAndLoading(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        var manager = hub.bases();
        test.assertTrue(manager.ensureCount(2) && manager.assembleAll(level), "assemble both blades");
        var command = new RotorControl(0, 1, 20, 5, 0, 0, RotorControl.Mode.RPM, false);
        hub.applyControl(command);
        var first = RotorBaseManager.resolve(level, manager.bases().getFirst());
        var last = RotorBaseManager.resolve(level, manager.bases().getLast());
        test.assertTrue(first != null && last != null && first != last, "independent bodies");
        for (var base : manager.bases()) {
            var blade = RotorBaseManager.resolve(level, base);
            test.assertTrue(RotorPhysics.place(hub, base, blade), "position blade");
            var normal = blade.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
            var pitch = base == manager.bases().getFirst() ? 25 : -15;
            test.assertTrue(Math.abs(normal.y - Math.cos(Math.toRadians(pitch))) < 1e-5, "per-blade pitch");
        }
        var firstId = first.getUniqueId();
        var saved = new CompoundTag();
        manager.save(saved);
        manager.load(saved);
        test.assertTrue(RotorBaseManager.resolveLoaded(level, manager.bases().getFirst()) == first, "restore owner");
        test.assertTrue(manager.retract(1, level), "retract only second");
        test.assertTrue(firstId.equals(manager.bases().getFirst().subLevelId) && !first.isRemoved(), "keep first");
        test.assertTrue(manager.retractAll(level), "retract all");
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void wrenchWithContainer(GameTestHelper test) {
        var level = test.getLevel();
        var hub = place(test);
        var manager = hub.bases();
        test.assertTrue(manager.assemble(0, level), "assemble");
        var plot = RotorBaseManager.resolve(level, manager.bases().getFirst()).getPlot();
        var embedded = plot.getEmbeddedLevelAccessor();
        // +8 位于下一个区块。 / +8 crosses the plot's center chunk boundary.
        for (int x = 1; x < 8; ++x)
            test.assertTrue(embedded.setBlock(new BlockPos(x, 0, 0), Blocks.STONE.defaultBlockState(), 2), "extend");
        var barrel = new BlockPos(8, 0, 0);
        test.assertTrue(embedded.setBlock(barrel, Blocks.BARREL.defaultBlockState(), 2), "add barrel");
        ((BarrelBlockEntity) embedded.getBlockEntity(barrel)).setItem(2, new ItemStack(Items.DIAMOND, 7));
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var pos = hub.getBlockPos();
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var use = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        test.assertTrue(Aviation.CYCLIC_ROTOR.get().onSneakWrenched(hub.getBlockState(), use).consumesAction(),
            "wrench");
        test.assertTrue(level.getBlockState(pos).isAir(), "wrench must remove hub");
        var stack = player.getInventory().getItem(0);
        test.assertTrue(stack.is(Aviation.CYCLIC_ROTOR_ITEM.get()) && stack.getCount() == 1
            && stack.has(DataComponents.BLOCK_ENTITY_DATA), "receive one packed hub");
        var restored = place(test);
        restored.loadWithComponents(stack.get(DataComponents.BLOCK_ENTITY_DATA).copyTag(), level.registryAccess());
        test.assertTrue(restored.getRequiredItems(restored.getBlockState()).isInvalid(), "reject inventory printing");
        test.assertTrue(restored.bases().assemble(0, level), "restore cargo");
        var newPlot = RotorBaseManager.resolve(level, restored.bases().bases().getFirst()).getPlot();
        var inventory = (BarrelBlockEntity) newPlot.getEmbeddedLevelAccessor().getBlockEntity(barrel);
        test.assertTrue(inventory != null && inventory.getItem(2).is(Items.DIAMOND)
            && inventory.getItem(2).getCount() == 7, "barrel contents must survive wrench");
        test.assertTrue(restored.bases().retractAll(level), "cleanup");
        test.succeed();
    }

    private record Command(ServerLevel level, BlockPos hostPos, boolean wireZero)
        implements CustomNodeContext {
        @Override public boolean inputConnected(int pin) {
            return pin == CyclicPitchNodes.PIN_DRIVE || (wireZero && pin == CyclicPitchNodes.PIN_S);
        }
        @Override public float[] inputs() { return new float[] {0, 0, 0, 0, 0.25f}; }
        @Override public String textParam(String key) { throw new AssertionError("unexpected text input " + key); }
        @Override public boolean boolParam(String key) { return "reverse".equals(key); }
        @Override public float numberParam(String key) {
            return switch (key) {
                case "y" -> 1;
                case "s" -> 15;
                case "a" -> 5;
                case "throttle" -> -1;
                default -> 0;
            };
        }
        @Override public ItemStack itemParam(String key) { return ItemStack.EMPTY; }
        @Override public CompoundTag state() { return new CompoundTag(); }
        @Override public boolean sliceExpired() { return false; }
        @Override public long tick() { return level.getGameTime(); }
    }

    private record YawCommand(ServerLevel level, BlockPos hostPos) implements CustomNodeContext {
        @Override public boolean inputConnected(int pin) { return pin == CyclicPitchNodes.PIN_YAW_RPM; }
        @Override public float[] inputs() { return new float[] {0, 0, 0, 0, 0, .5f, 0}; }
        @Override public String textParam(String key) { throw new AssertionError("unexpected text input " + key); }
        @Override public boolean boolParam(String key) { return "rpmMode".equals(key); }
        @Override public float numberParam(String key) {
            return switch (key) {
                case "a" -> 35;
                case "rpm" -> 100;
                case "yawPitch" -> 1;
                case "yawRpm" -> -1;
                default -> 0;
            };
        }
        @Override public ItemStack itemParam(String key) { return ItemStack.EMPTY; }
        @Override public CompoundTag state() { return new CompoundTag(); }
        @Override public boolean sliceExpired() { return false; }
        @Override public long tick() { return level.getGameTime(); }
    }

    @GameTest(template = "rotor_empty")
    public static void coaxialControlAndLayerStorage(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(HUB);
        var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"))
            .defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
        level.setBlock(pos.below(), motor, 3);
        test.setBlock(HUB, Aviation.COAXIAL_ROTOR.get());
        var hub = (CyclicRotorBlockEntity) level.getBlockEntity(pos);
        var bases = hub.bases();
        test.assertTrue(bases.ensureCount(8) && bases.assembleLayer(1, level), "mount only the upper disk");
        test.assertTrue(bases.layer(0).stream().noneMatch(b -> b.assembled)
            && bases.layer(1).stream().allMatch(b -> b.assembled), "upper disk isolation");
        test.assertTrue(bases.assembleLayer(0, level) && !bases.ensureCount(4), "sixteen mounted blades");
        var first = bases.layer(0).getFirst().subLevelId;
        test.assertTrue(bases.retractLayer(1, level) && first.equals(bases.layer(0).getFirst().subLevelId),
            "stowing the upper disk must keep the lower one");
        test.assertTrue(bases.retractAll(level), "stow both");
        test.runAfterDelay(6, () -> {
            var node = CyclicPitchNodes.behavior();
            test.assertTrue(node.evaluate(new YawCommand(level, pos.above())).outputs()[0] == 0,
                "the upper casing alone is not a graph host");
            var out = node.evaluate(new YawCommand(level, pos)).outputs();
            test.assertTrue(out[0] == 90 && out[1] == 25 && hub.actualRpm(1) == -110
                && hub.control(1).basePitchDeg() == -45, "wired speed trim and manual pitch trim");
            test.runAfterDelay(1, () -> {
                var low = hub.rotorAngleRadians(0);
                var high = hub.rotorAngleRadians(1);
                test.assertTrue(Math.abs(Math.IEEEremainder(low + high, 2 * Math.PI)) > .01, "differential phase");
                var stack = hub.dropStack(level.registryAccess());
                var saved = new CyclicRotorBlockEntity(pos, hub.getBlockState());
                saved.loadWithComponents(stack.get(DataComponents.BLOCK_ENTITY_DATA).copyTag(), level.registryAccess());
                test.assertTrue(saved.rotorAngleRadians(0) == low && saved.rotorAngleRadians(1) == high
                    && saved.bases().bases().size() == 16, "both phase angles and all slots survive packing");
                test.assertTrue(hub.applyControl(new RotorControl(0, 0, 0, 35, 100, 0,
                    RotorControl.Mode.RPM, false)), "center yaw");
                hub.advanceRotor(.02);
                test.assertTrue(Math.abs(Math.IEEEremainder(hub.rotorAngleRadians(0) + hub.rotorAngleRadians(1)
                    - low - high, 2 * Math.PI)) < 1e-6, "no phase jump at neutral");
                test.succeed();
            });
        });
    }

    @GameTest(template = "rotor_empty")
    public static void onMovingParent(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var container = SubLevelContainer.getContainer(level);
        var pose = new Pose3d();
        pose.position().set(JOMLConversion.atCenterOf(test.absolutePos(HUB))).add(0, 15, 0);
        pose.orientation().rotateZ(0.25).rotateY(0.5);
        var parent = (ServerSubLevel) container.allocateNewSubLevel(pose);
        var plot = parent.getPlot();
        var embedded = plot.getEmbeddedLevelAccessor();
        test.assertTrue(BladeSnapshot.prepareChunks(level, plot, BlockPos.ZERO.below(),
            new net.minecraft.core.Vec3i(1, 2, 1)), "fresh parent plot");
        var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor")).defaultBlockState()
            .setValue(BlockStateProperties.FACING, Direction.UP);
        test.assertTrue(embedded.setBlock(BlockPos.ZERO.below(), motor, 3), "place motor in parent");
        test.assertTrue(embedded.setBlock(BlockPos.ZERO, Aviation.CYCLIC_ROTOR.get().defaultBlockState(), 3), "place hub");
        var hub = (CyclicRotorBlockEntity) embedded.getBlockEntity(BlockPos.ZERO);
        var pos = hub.getBlockPos();
        test.assertTrue(hub.bases().assemble(0, level), "mount blade on moving parent");
        var base = hub.bases().bases().getFirst();
        var blade = RotorBaseManager.resolve(level, base);
        var node = CyclicPitchNodes.behavior();
        var command = new Command(level, pos, false);
        test.runAfterDelay(6, () -> {
            test.assertTrue(node.evaluate(new Command(level, pos.below(), false)).outputs()[0] == 0,
                "the neighboring motor must not control the rotor");
            var disabled = node.evaluate(new Command(level, pos, true)).outputs();
            test.assertTrue(disabled[1] == 5 && hub.control().maxTiltDeg() == 0,
                "wired zero disables cyclic pitch even with a nonzero slider");
            var out = node.evaluate(command).outputs();
            test.assertTrue(out[0] == -128 && out[1] == 20, "shared drive, reverse and cyclic pitch on parent, got "
                + out[0] + " / " + out[1] + ", supplied " + hub.getSpeed() + ", removed " + hub.isRemoved()
                + ", parent present " + (container.getSubLevel(parent.getUniqueId()) == parent));
            // 在移动母体的地块坐标上真正运行本机图。 / Run the local graph on the moving parent's plot.
            var editor = GraphBlockEntities.resolve(hub);
            var program = editor.getNodeGraph().addNode(NodeType.CUSTOM, CyclicPitchNodes.NODE_ID, 0, 0);
            program.params[5] = .25f;
            program.params[7] = 1;
            editor.setRunning(true);
            test.runAfterDelay(4, () -> {
                test.assertTrue(hub.actualRpm() == -128 && hub.rotorAngleRadians() > 0,
                    "the local CSC graph must drive the rotor on a Sable plot");
                var root = RotorPhysics.plateCenter(blade.getPlot().getCenterBlock());
                var world = blade.logicalPose().transformPosition(root, new Vector3d());
                var center = JOMLConversion.atCenterOf(pos);
                var local = parent.logicalPose().transformPositionInverse(world, new Vector3d()).sub(center);
                var radial = RotorKinematics.radial(hub.rotorAngleRadians(), CyclicPitchMath.mountRadius(hub.baseCount()));
                test.assertTrue(local.distance(radial) < 1e-4, "parent transform and root drift " + local);
                editor.setRunning(false);
                test.runAfterDelay(4, () -> {
                    test.assertTrue(hub.actualRpm() == 0, "stopping the graph releases the rotor");
                    test.assertTrue(hub.bases().retractAll(level), "clean up child");
                    container.removeSubLevel(parent, SubLevelRemovalReason.REMOVED);
                    test.succeed();
                });
            });
        });
    }

    @GameTest(template = "rotor_empty")
    public static void syncAndPrint(GameTestHelper test) {
        var hub = place(test);
        var level = test.getLevel();
        var registries = level.registryAccess();
        var manager = hub.bases();
        test.assertTrue(manager.assemble(0, level), "assemble");
        var child = RotorBaseManager.resolve(level, manager.bases().getFirst());
        child.getPlot().getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO.above(), Blocks.IRON_BLOCK.defaultBlockState(), 2);
        // 新玩家取得区块数据时不能抢先消耗待广播的延迟定位。
        // A chunk join must not consume a pending anchor update for existing viewers.
        manager.bases().getFirst().renderRoot = null;
        var busy = hub.getUpdateTag(registries);
        test.assertTrue(manager.bases().getFirst().renderRoot() == null, "read-only anchor sync");
        test.assertTrue(busy.getCompound("RotorPrint").getBoolean("RotorPrintRejected"), "no live template");
        test.assertTrue(!busy.getList("Bases", 10).getCompound(0).hasUUID("Uuid"), "never expose live UUID");
        var root = child.getPlot().getCenterBlock();
        var rendered = new RotorBaseManager(null, 1);
        rendered.loadClient(busy);
        test.assertTrue(root.equals(rendered.bases().getFirst().renderRoot()), "client must track the blade root");
        var disk = new CompoundTag();
        manager.save(disk);
        test.assertTrue(!disk.getList("Bases", 10).getCompound(0).contains("RenderRoot"), "transient root");
        test.assertTrue(manager.retractAll(level), "store blade");
        hub.layoutChanged();
        var full = hub.getUpdateTag(registries);
        rendered.loadClient(full);
        test.assertTrue(rendered.bases().getFirst().renderRoot() == null, "retract removes the visual link");
        var preview = new CyclicRotorBlockEntity(hub.getBlockPos(), hub.getBlockState());
        preview.handleUpdateTag(full, registries);
        hub.getUpdatePacket();
        test.assertTrue(!hub.getUpdatePacket().getTag().contains("Bases"), "skip unchanged layout");
        test.assertTrue(manager.setMountAngle(0, Math.PI), "change mount angle");
        hub.settingsChanged();
        var change = hub.getUpdatePacket().getTag();
        test.assertTrue(change.contains("Bases") && !change.contains("RotorPrint"), "send only changed settings");
        test.assertTrue(!change.getList("Bases", 10).getCompound(0).contains("Radius"), "no synced radius");
        preview.handleUpdateTag(change, registries);
        var quill = new CompoundTag();
        preview.writeSafe(quill, registries);
        var blade = quill.getList("Bases", 10).getCompound(0);
        test.assertTrue(blade.contains("Structure") && blade.getDouble("Mount") == Math.PI && !blade.contains("Radius"),
            "copy updated angle and template without a stored radius");
        test.assertTrue(hub.getUpdateTag(registries).getCompound("RotorPrint").contains("Bases"),
            "late joiners still receive full payload");
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void atomicAssemblyFailure(GameTestHelper test) {
        var hub = place(test);
        var level = test.getLevel();
        var manager = hub.bases();
        var container = SubLevelContainer.getContainer(level);
        test.assertTrue(manager.assemble(0, level), "existing blade");
        int count = container.getLoadedCount();
        var broken = manager.bases().get(2);
        broken.structure = new CompoundTag();
        broken.structure.putString("Invalid", "missing palette");
        test.assertTrue(!manager.assembleAll(level), "reject invalid template");
        test.assertTrue(manager.bases().getFirst().assembled && !manager.bases().get(1).assembled
            && broken.hasStructure() && container.getLoadedCount() == count, "revert only new plots");
        broken.structure = null;
        test.assertTrue(manager.retractAll(level), "clean up");
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void mineWithCargo(GameTestHelper test) {
        var hub = place(test);
        var pos = hub.getBlockPos();
        var level = test.getLevel();
        test.assertTrue(hub.bases().assemble(0, level), "assemble");
        var blade = RotorBaseManager.resolve(level, hub.bases().bases().getFirst());
        blade.getPlot().getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO.above(), Blocks.COPPER_BLOCK.defaultBlockState(), 2);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var block = Aviation.CYCLIC_ROTOR.get();
        var state = hub.getBlockState();
        test.assertTrue(block.onDestroyedByPlayer(state, level, pos, player, true, level.getFluidState(pos)),
            "mine with cargo");
        block.playerDestroy(level, player, pos, state, hub, new ItemStack(Items.IRON_PICKAXE));
        var drops = test.getEntities(net.minecraft.world.entity.EntityType.ITEM, HUB, 3);
        test.assertTrue(drops.size() == 1, "exactly one drop expected");
        var stack = drops.getFirst().getItem();
        test.assertTrue(stack.is(Aviation.CYCLIC_ROTOR_ITEM.get()) && stack.getCount() == 1
            && stack.has(DataComponents.BLOCK_ENTITY_DATA), "packed hub");
        var data = stack.get(DataComponents.BLOCK_ENTITY_DATA).copyTag().getList("Bases", 10).getCompound(0);
        test.assertTrue(data.contains("Structure") && !data.hasUUID("Uuid"), "must pack before destruction");
        test.succeed();
    }
}
