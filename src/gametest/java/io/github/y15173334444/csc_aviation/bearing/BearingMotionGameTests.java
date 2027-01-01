package io.github.y15173334444.csc_aviation.bearing;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.PlotChunks;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlock;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import io.github.y15173334444.csc_aviation.node.BearingNodes;
import io.github.y15173334444.create_schematic_compute.blocks.GraphBlockEntities;
import io.github.y15173334444.create_schematic_compute.graph.NodeType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

/** 从 Sable 两端刚体独立读数，检查轴承反馈和实际运动。 / Check feedback against both live Sable bodies. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BearingMotionGameTests {
    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void loadedServoTurnsClockwiseOnAllSixFaces(GameTestHelper test) {
        exercise(test, 6, false, 36, (rig, tick) -> {
            if (tick == 0) rig.addLoad();
            rig.servo(90);
            if (tick == 5) {
                rig.check(rig.rpm() > 1 && rig.angle() > 0 && rig.angle() < 55 && !rig.hub.arrived(),
                    "expected a clockwise approach");
            }
            rig.check(Math.abs(rig.rpm()) <= 32, "exceeded 30 RPM servo limit");
            if (tick == 36) rig.checkArrival(90);
        }, Direction.values());
    }

    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void unloadedPlateReversesAtFullSpeed(GameTestHelper test) {
        exercise(test, 7, false, 60, (rig, tick) -> {
            rig.speed(tick <= 24 ? 512 : -512);
            if (tick == 24 || tick == 60) {
                int target = tick == 24 ? 512 : -512;
                rig.check(Math.abs(rig.rpm() - target) < 25, "expected " + target + " RPM");
                rig.check(!rig.hub.arrived(), "speed mode cannot report servo arrival");
            }
        }, Direction.DOWN);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void switchingToServoTakesTheShortPathThroughHalfTurn(GameTestHelper test) {
        exercise(test, 8, false, 65, (rig, tick) -> {
            if (tick < 8) {
                rig.speed(30);
                return;
            }
            if (tick == 8) rig.check(rig.rpm() > 15, "start in speed mode");
            rig.servo(tick <= 43 ? 170 : -170);
            if (tick == 43) rig.checkArrival(170);
            if (tick > 43) rig.check(Math.abs(rig.angle()) > 155, "took the long way through zero");
            if (tick == 48) {
                double travel = Math.IEEEremainder(rig.angle() - 170, 360);
                rig.check(travel > 2 && travel < 30, "expected clockwise travel across the seam");
            }
            if (tick == 65) rig.checkArrival(-170);
        }, Direction.NORTH);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void lossOfPowerCoastsWhilePoweredZeroBrakes(GameTestHelper test) {
        // 两台都收到零速，唯一区别是第一台拆掉动力源。 / Both receive zero. Only the first loses its motor.
        exercise(test, 9, false, 28, (rig, tick) -> {
            if (tick == 0) rig.addLoad();
            if (tick == 18) {
                rig.check(rig.rpm() > 65, "spin up before braking");
                if (rig.index == 0) rig.level.removeBlock(rig.motor(), false);
            }
            if (tick == 28) {
                if (rig.index == 0)
                    rig.check(rig.hub.getSpeed() == 0 && rig.rpm() > 35, "unpowered load should coast");
                else
                    rig.check(rig.hub.getSpeed() != 0 && Math.abs(rig.rpm()) < 1, "powered zero should brake");
            }
            rig.speed(tick < 18 ? 90 : 0);
        }, Direction.UP, Direction.UP);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void movingCarrierReceivesOppositeTorque(GameTestHelper test) {
        exercise(test, 10, true, 14, (rig, tick) -> {
            if (tick == 0) rig.addLoad();
            if (tick == 14) {
                var carrier = RigidBodyHandle.of(rig.ship);
                rig.check(carrier.getLinearVelocity(new Vector3d()).y < -1, "carrier must fall freely");
                rig.check(rig.spin(rig.ship) > .1 && rig.spin(rig.child) < -.1, "missing reaction torque");
                rig.check(Math.abs(rig.rpm() - 60) < 5, "speed must be relative to the moving carrier");
            }
            rig.speed(60);
        }, Direction.UP);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void runningCscGraphDrivesAndReleasesBearing(GameTestHelper test) {
        exercise(test, 11, false, 32, (rig, tick) -> {
            // 通过 CSC 编辑器所用的适配器运行，重读整个方块会清除 Create 已连接的动力。
            // Use the editor adapter. Reloading the entire live BE clears the Create network.
            var editor = GraphBlockEntities.resolve(rig.hub);
            if (tick == 0) {
                var node = editor.getNodeGraph().addNode(NodeType.CUSTOM, BearingNodes.NODE_ID, 0, 0);
                node.params[0] = 1;
                node.params[2] = -63;
                editor.setRunning(true);
            }
            if (tick == 24) {
                rig.checkArrival(-63);
                editor.setRunning(false);
            }
            if (tick == 32)
                rig.check(rig.hub.poweredControl() == null && !rig.hub.arrived(), "stopped graph must release");
        }, Direction.EAST);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void torqueCapSlowsAHeavyCrossbar(GameTestHelper test) {
        exercise(test, 12, false, 9, (rig, tick) -> {
            if (tick == 3 && rig.index == 0) {
                var blocks = rig.child.getPlot().getEmbeddedLevelAccessor();
                for (int i = 0; i <= 7; ++i) {
                    blocks.setBlock(new BlockPos(i, 1, 0), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                    if (i > 0) blocks.setBlock(new BlockPos(-i, 1, 0), Blocks.IRON_BLOCK.defaultBlockState(), 3);
                }
            }
            rig.speed(tick < 3 ? 5 : 512);
            rig.check(Math.abs(rig.rpm()) < 520, "mass edit caused a speed spike");
            // 同一目标下比较轻重两个转子，避免把目标转速当作反馈。
            // The same command must produce different measured speeds with different inertias.
            if (tick == 7) {
                if (rig.index == 0) rig.check(rig.rpm() > 0 && rig.rpm() < 400, "heavy rotor ignored torque limit");
                else rig.check(rig.rpm() > 480, "light plate failed to spin up");
            }
        }, Direction.UP, Direction.UP);
    }

    @GameTest(template = "rotor_empty", batch = "bearing_motion", timeoutTicks = 150)
    public static void removingEitherEndReleasesSpinningCargoUnderGravity(GameTestHelper test) {
        // 两台均倒挂以免碰到动力源。分别拆本体和薄片，直接测量原载荷的下落与自转。
        // Hang both loads clear of the motors. Remove opposite ends and sample each original body.
        var player = test.makeMockPlayer(GameType.CREATIVE);
        exercise(test, 13, false, 24, (rig, tick) -> {
            if (tick == 0) rig.addLoad();
            if (tick < 18) rig.speed(90);
            var root = rig.child.getPlot().getCenterBlock();
            if (tick == 18) {
                rig.check(rig.rpm() > 70, "expected spinning load before release");
                var pos = rig.index == 0 ? rig.base : root;
                var state = rig.level.getBlockState(pos);
                test.assertTrue(state.onDestroyedByPlayer(rig.level, pos, player, false, rig.level.getFluidState(pos)),
                    "remove bearing or plate");
                rig.released = true;
            }
            if (tick == 24) {
                test.assertTrue(!rig.child.isRemoved() && !rig.hub.assembly().connected()
                    && rig.level.isEmptyBlock(root) && rig.level.isEmptyBlock(rig.base)
                    && rig.level.getBlockState(root.below()).is(Blocks.STONE), "only the load should remain");
                var velocity = RigidBodyHandle.of(rig.child).getLinearVelocity(new Vector3d());
                rig.check(velocity.y < -1 && rig.rpm() > 40, "cargo must fall freely and retain its spin");
            }
        }, Direction.DOWN, Direction.DOWN);
    }

    @FunctionalInterface
    private interface Step {
        void run(Rig rig, int tick);
    }

    // 每项测试独占一个近原点区块，避免远坐标的单精度误差。预留六刻给自动出片和动力网。
    // Isolate each test near the origin for float precision. Allow six ticks for plates and power networks.
    private static void exercise(GameTestHelper test, int chunkX, boolean moving, int duration, Step step,
                                 Direction... faces) {
        var level = test.getLevel();
        boolean forced = level.setChunkForced(chunkX, 6, true);
        // GameTest 可在邻块异步生成完毕前跑完。先备齐方块实体 tick 需要的邻域。
        // GameTest can outrun async world generation. Load the neighborhood required for BE ticking.
        for (int x = chunkX - 1; x <= chunkX + 1; x++)
            for (int z = 5; z <= 7; z++) level.getChunk(x, z);
        var rigs = new Rig[faces.length];
        long start = test.getTick();
        int[] wait = {0};
        test.onEachTick(() -> {
            int tick = (int) (test.getTick() - start) - 6 - wait[0];
            if (tick == 0 && wait[0] < 50) {
                for (var rig : rigs) {
                    if (rig.hub.assembly().connected() && rig.hub.getSpeed() != 0) continue;
                    wait[0]++;
                    return;
                }
            }
            boolean finished = false;
            try {
                for (int i = 0; i < rigs.length; i++) {
                    if (tick == -6) {
                        rigs[i] = new Rig(test, i, faces[i]);
                        rigs[i].place(new BlockPos(chunkX * 16 + 8, 100 + 6 * i, 104), moving);
                    }
                    if (tick < 0) continue;
                    if (!rigs[i].released) rigs[i].measure(tick);
                    step.run(rigs[i], tick);
                }
                finished = true;
            } finally {
                if (!finished || tick == duration) {
                    for (var rig : rigs) if (rig != null) rig.release();
                    if (forced) level.setChunkForced(chunkX, 6, false);
                }
            }
            if (tick == duration) test.succeed();
        });
    }

    private static final class Rig {
        final GameTestHelper test;
        final ServerLevel level;
        final int index;
        final Direction face;
        ServerSubLevel ship;
        ServerSubLevel child;
        PhysicsBearingBlockEntity hub;
        BlockPos base;
        boolean released;

        Rig(GameTestHelper test, int index, Direction face) {
            this.test = test;
            level = test.getLevel();
            this.index = index;
            this.face = face;
        }

        private BlockPos motor() { return base.relative(face.getOpposite()); }

        private void place(BlockPos position, boolean moving) {
            if (moving) {
                var pose = new Pose3d();
                pose.position().set(JOMLConversion.atCenterOf(position));
                pose.orientation().rotateZ(.4).rotateY(.7);
                ship = (ServerSubLevel) SubLevelContainer.getContainer(level).allocateNewSubLevel(pose);
                test.assertTrue(PlotChunks.prepare(level, ship.getPlot(), BlockPos.ZERO.below(), new Vec3i(1, 2, 1)),
                    "prepare carrier plot");
                position = ship.getPlot().getCenterBlock();
            }
            test.assertTrue(level.isEmptyBlock(position) && level.isEmptyBlock(position.relative(face.getOpposite())),
                "occupied test site");
            base = position;
            var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(BlockStateProperties.FACING, face);
            test.assertTrue(level.setBlock(motor(), motor, 3), "place motor");
            test.assertTrue(level.setBlock(base, Aviation.PHYSICS_BEARING.get().defaultBlockState()
                .setValue(PhysicsBearingBlock.FACING, face), 3), "place bearing");
            hub = (PhysicsBearingBlockEntity) level.getBlockEntity(base);
        }

        private void addLoad() {
            var blocks = child.getPlot().getEmbeddedLevelAccessor();
            test.assertTrue(blocks.setBlock(BlockPos.ZERO.relative(face), Blocks.STONE.defaultBlockState(), 3),
                "place a real load in front of the plate");
        }

        private void measure(int tick) {
            if (tick == 0) {
                child = hub.assembly().child();
                test.assertTrue(child != null && hub.getSpeed() != 0, "on " + face + " plate=" + (child != null) + " input=" + hub.getSpeed() + " removed=" + hub.isRemoved());
                var plate = level.getBlockState(child.getPlot().getCenterBlock());
                test.assertTrue(plate.is(Aviation.BEARING_PLATE.get())
                    && plate.getValue(BlockStateProperties.FACING) == face, "plate facing " + face);
            }
            test.assertTrue(hub.assembly().child() == child && hub.assembly().connected(), "lost joint on " + face);
            check(Math.abs(hub.actualRpm() - rpm()) < 1, "RPM feedback mismatch");
            check(Math.abs(Math.IEEEremainder(hub.actualAngle() - angle(), 360)) < 1, "angle feedback mismatch");
            var root = child.logicalPose().transformPosition(JOMLConversion.atCenterOf(child.getPlot().getCenterBlock()));
            var center = JOMLConversion.atCenterOf(base);
            if (ship != null) ship.logicalPose().transformPosition(center);
            check(root.distance(center) < .1, "plate slipped away from its mount");
        }

        // 停止的空图会在方块实体 tick 撤销本机指令。每刻先续写，再读取到位标志。
        // A stopped graph clears local control in its block tick. Renew it before checking arrival.
        private void speed(float rpm) {
            check(hub.applyControl(new BearingControl(false, rpm, 0, 30), base), "speed command rejected");
        }

        private void servo(float angle) {
            check(hub.applyControl(new BearingControl(true, 0, angle, 30), base), "servo command rejected");
        }

        private Vector3d world(Vector3d local) {
            return ship == null ? local : ship.logicalPose().orientation().transform(local);
        }

        private double spin(ServerSubLevel body) {
            var axis = world(JOMLConversion.atLowerCornerOf(face.getNormal()));
            return RigidBodyHandle.of(body).getAngularVelocity(new Vector3d()).dot(axis);
        }

        private double rpm() {
            return ((ship == null ? 0 : spin(ship)) - spin(child)) * 30 / Math.PI;
        }

        // 用薄片边缘的世界投影独立测角。 / Measure the rotated edge against the carrier's original edge.
        private double angle() {
            var edge = face.getAxis().isHorizontal() ? new Vector3d(0, 1, 0) : new Vector3d(1, 0, 0);
            var actual = child.logicalPose().orientation().transform(new Vector3d(edge));
            var clockwise = world(new Vector3d(edge).cross(JOMLConversion.atLowerCornerOf(face.getNormal())));
            return Math.toDegrees(Math.atan2(actual.dot(clockwise), actual.dot(world(edge))));
        }

        private void checkArrival(float target) {
            check(hub.arrived() && Math.abs(Math.IEEEremainder(target - angle(), 360)) <= 1
                && Math.abs(rpm()) <= 1, "expected arrival at " + target);
        }

        private void check(boolean condition, String message) {
            if (!condition) test.fail(message + " at tick " + test.getTick() + " facing " + face
                + ", measured " + angle() + " deg / " + rpm() + " RPM, reported "
                + hub.actualAngle() + " deg / " + hub.actualRpm() + " RPM");
        }

        private void release() {
            if (hub != null) {
                var live = hub.assembly().child();
                hub.assembly().detach();
                remove(live);
                if (child != live) remove(child);
            }
            if (ship != null) remove(ship);
            else if (base != null) {
                level.removeBlock(base, false);
                level.removeBlock(motor(), false);
            }
        }

        private void remove(ServerSubLevel body) {
            var container = SubLevelContainer.getContainer(level);
            if (body != null && !body.isRemoved() && container.getSubLevel(body.getUniqueId()) == body)
                container.removeSubLevel(body, SubLevelRemovalReason.REMOVED);
        }
    }
}
