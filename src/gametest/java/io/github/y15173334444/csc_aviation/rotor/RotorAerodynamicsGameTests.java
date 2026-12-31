package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 每层四桨、十六格白帆，背轴驱动。 / Free carrier with a rear drive and sixteen sails per disk. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RotorAerodynamicsGameTests {
    private static final Logger LOGGER = LoggerFactory.getLogger("csc_aviation");
    private record Rig(ServerSubLevel ship, CyclicRotorBlockEntity hub, Direction outward) {
        Vector3d axis() {
            return JOMLConversion.atLowerCornerOf(outward.getNormal());
        }

        Vector3d arrow() {
            return outward == Direction.UP ? new Vector3d(-1, 0, 0) : new Vector3d(0, 1, 0);
        }
    }

    private static Rig assemble(GameTestHelper test, boolean sails) {
        return assemble(test, sails, false);
    }

    private static Rig assemble(GameTestHelper test, boolean sails, boolean coaxial) {
        return assemble(test, sails, coaxial, Direction.UP);
    }

    private static Rig assemble(GameTestHelper test, boolean sails, boolean coaxial, Direction outward) {
        var pose = new Pose3d();
        pose.position().set(JOMLConversion.atCenterOf(test.absolutePos(new BlockPos(7, 3, 7)))).add(0, 45, 0);
        pose.orientation().rotateY(1.2);
        // 共轴横放时将机身绕轴侧翻，让箭头方向的速度投影避开重力。
        // Roll the horizontal coaxial rig so gravity has no component along its local arrow.
        if (outward.getAxis().isHorizontal() && coaxial) pose.orientation().rotateAxis(Math.PI / 2,
            outward.getStepX(), 0, outward.getStepZ());
        return assemble(test, sails, coaxial, outward, pose);
    }

    private static Rig assemble(GameTestHelper test, boolean sails, boolean coaxial, Direction outward, Pose3d pose) {
        var level = test.getLevel();
        boolean horizontal = outward.getAxis().isHorizontal();
        Direction facing = horizontal ? outward : Direction.WEST;
        var ship = (ServerSubLevel) SubLevelContainer.getContainer(level).allocateNewSubLevel(pose);
        var plot = ship.getPlot();
        var blocks = plot.getEmbeddedLevelAccessor();
        test.assertTrue(BladeSnapshot.prepareChunks(level, plot, new BlockPos(-1, -1, -1),
            new Vec3i(3, 3, 3)), "plot");
        var motor = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"))
            .defaultBlockState().setValue(BlockStateProperties.FACING, outward);
        blocks.setBlock(BlockPos.ZERO.relative(outward.getOpposite()), motor, 3);
        var lower = coaxial ? Aviation.COAXIAL_ROTOR.get() : Aviation.CYCLIC_ROTOR.get();
        blocks.setBlock(BlockPos.ZERO, lower.defaultBlockState().setValue(CyclicRotorBlock.FACING, facing)
            .setValue(CyclicRotorBlock.HORIZONTAL, horizontal), 3);
        if (coaxial) blocks.setBlock(BlockPos.ZERO.relative(outward), Aviation.COAXIAL_ROTOR_TOP.get().defaultBlockState()
            .setValue(CyclicRotorBlock.FACING, facing).setValue(CyclicRotorBlock.HORIZONTAL, horizontal), 3);
        var hub = (CyclicRotorBlockEntity) blocks.getBlockEntity(BlockPos.ZERO);
        test.assertTrue(hub.isCoaxial() == coaxial && hub.baseCount() == 4
            && hub.bases().bases().size() == (coaxial ? 8 : 4), "four mounts per disk");
        test.assertTrue(hub.bases().assembleAll(level), "assemble all blades");
        if (sails) {
            var sail = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:white_sail"))
                .defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
            for (var base : hub.bases().bases()) {
                var blade = RotorBaseManager.resolve(level, base).getPlot();
                for (int i = 1; i <= 4; i++)
                    blade.getEmbeddedLevelAccessor().setBlock(new BlockPos(i, 0, 0), sail, 2);
                test.assertTrue(blade.getLiftProviders().size() == 4, "register four sail providers");
            }
        }
        return new Rig(ship, hub, outward);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_lift")
    public static void positivePitchLiftsAndReacts(GameTestHelper test) {
        exercise(test, true, 153.6f, 35);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_axis_free")
    public static void bareCarrierGyroFollowsItsInertiaAxes(GameTestHelper test) {
        compareHorizontalAxes(test, false);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_axis_powered")
    public static void poweredRotorKeepsTheSameTiltAcrossAxes(GameTestHelper test) {
        compareHorizontalAxes(test, true);
    }

    // 默认测试位置可距原点上千万格。两条航线靠近原点，避免单精度积分丢掉水平位移。
    // Keep both paths near the origin. Far-away random test coordinates can quantize away horizontal travel.
    private static void compareHorizontalAxes(GameTestHelper test, boolean powered) {
        var level = test.getLevel();
        for (int x = -1; x <= 2; x++)
            for (int z = -3; z <= 0; z++) level.setChunkForced(x, z, true);
        var pair = new Rig[2];
        var start = new Vector3d[2];
        for (int i = 0; i < 2; i++) {
            var direction = i == 0 ? Direction.EAST : Direction.NORTH;
            start[i] = new Vector3d(.5, -9.5, .5).fma(12, JOMLConversion.atLowerCornerOf(direction.getNormal()));
            var pose = new Pose3d();
            pose.position().set(start[i]);
            pair[i] = assemble(test, powered, false, direction, pose);
        }
        if (!powered) scheduleComparison(test, pair, 4, false, () -> {
            for (var rig : pair) test.assertTrue(rig.hub().bases().retractAll(level), "remove all blades");
        });
        var command = new RotorControl(0, 0, 10, 35, 153.6f, 0, RotorControl.Mode.RPM, false);
        for (int i = 0; i <= 20; i++) {
            int tick = i;
            scheduleComparison(test, pair, 6 + tick, tick == 20, () -> {
                var axes = new Vector3d[2];
                for (int k = 0; k < 2; k++) {
                    var rig = pair[k];
                    var hub = rig.hub();
                    var body = RigidBodyHandle.of(rig.ship());
                    if (powered) test.assertTrue(hub.applyControl(command, hub.getBlockPos())
                        && hub.actualRpm() == command.targetRpm(), "powered flight");
                    if (tick == 0) {
                        // 动力网稳定后只复位一次。空机身给少量横向角速度以激发陀螺效应。
                        // Reset once after the motor connects. Seed transverse spin on the bare body to excite precession.
                        var spin = powered ? new Vector3d() : rig.axis().mul(9).add(0, .4, 0);
                        body.addLinearAndAngularVelocity(body.getLinearVelocity(new Vector3d()).negate(),
                            spin.sub(body.getAngularVelocity(new Vector3d())));
                        body.teleport(start[k], new org.joml.Quaterniond());
                        if (powered) for (var base : hub.bases().bases())
                            test.assertTrue(RotorPhysics.place(hub, base, RotorBaseManager.resolve(level, base)),
                                "align blades before launch");
                    }
                    var pose = rig.ship().logicalPose();
                    var axis = rig.axis();
                    var current = pose.orientation().transform(new Vector3d(axis));
                    var right = rig.arrow().cross(axis);
                    axes[k] = new Vector3d(current.dot(axis), current.dot(right), current.y);
                    // 关闭陀螺效应也会让两轴相等，需单独验证进动。
                    // Equal paths alone would also pass with gyroscopic forces disabled.
                    if (!powered && tick == 1)
                        test.assertTrue(body.getAngularVelocity(new Vector3d()).dot(right) > .01,
                            "expected gyroscopic precession on " + rig.outward());
                    if (tick == 20) {
                        test.assertTrue(body.getAngularVelocity(new Vector3d()).dot(current) > 1, "retain spin");
                        if (powered) test.assertTrue(new Vector3d(pose.position()).sub(start[k]).dot(axis) > 5,
                            "carrier must move through the world");
                    }
                }
                test.assertTrue(axes[0].distance(axes[1]) < .004, "axis mismatch at " + tick
                    + " ticks: east " + axes[0] + ", north " + axes[1]);
            });
        }
    }

    // 两批共用航线，断言失败也要移除刚体。 / Clear the shared flight paths even on assertion failure.
    private static void scheduleComparison(GameTestHelper test, Rig[] pair, int delay, boolean last, Runnable step) {
        test.runAfterDelay(delay, () -> {
            try {
                step.run();
            } catch (RuntimeException failure) {
                for (var rig : pair) {
                    try {
                        release(test, rig);
                    } catch (RuntimeException cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                }
                throw failure;
            }
            if (last) {
                for (var rig : pair) release(test, rig);
                test.succeed();
            }
        });
    }

    @GameTest(template = "rotor_empty", batch = "rotor_reverse")
    public static void mirroredDriveReversesTorque(GameTestHelper test) {
        exercise(test, true, -153.6f, -35);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_bare")
    public static void bareBladesCannotLift(GameTestHelper test) {
        exercise(test, false, 153.6f, 35);
    }

    /** 收放后重新建对，空桨不能给机身注入碰撞冲量。
     *  Reassemble at the compact pitch radius without kicking the carrier. */
    @GameTest(template = "rotor_empty", batch = "rotor_remount")
    public static void reassembledBladesDoNotPushHull(GameTestHelper test) {
        var rig = assemble(test, false);
        var bases = rig.hub().bases();
        var body = RigidBodyHandle.of(rig.ship());
        test.runAfterDelay(5, () -> {
            test.assertTrue(bases.retractAll(test.getLevel()), "retract compact mounts");
            test.assertTrue(bases.assembleAll(test.getLevel()), "remount compact blades");
        });
        test.runAfterDelay(10, () -> {
            var v = body.getLinearVelocity(new Vector3d());
            var w = body.getAngularVelocity(new Vector3d());
            test.assertTrue(v.y < 0 && Math.hypot(v.x, v.z) < .001 && w.length() < .001,
                "unpowered blade contact " + v + " / " + w);
            cleanUp(test, rig);
        });
    }

    @GameTest(template = "rotor_empty", batch = "rotor_cyclic")
    public static void cyclicPitchTiltsCarrier(GameTestHelper test) {
        exercise(test, true, new RotorControl(1, 0, 10, 10, 153.6f, 0, RotorControl.Mode.RPM, false));
    }

    @GameTest(template = "rotor_empty", batch = "rotor_forward")
    public static void stickUpFollowsHubArrow(GameTestHelper test) {
        checkStick(test, Direction.UP, 0, 1, false, false);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_right_reverse")
    public static void reversePairStillMovesRight(GameTestHelper test) {
        checkStick(test, Direction.UP, 1, 0, true, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_forward")
    public static void coaxialStickUpFollowsHubArrow(GameTestHelper test) {
        checkStick(test, Direction.UP, 0, 1, false, true);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_reverse_right")
    public static void coaxialReverseStillMovesRight(GameTestHelper test) {
        checkStick(test, Direction.UP, 1, 0, true, true);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_east")
    public static void eastRotorThrust(GameTestHelper test) {
        checkStick(test, Direction.EAST, 1, 0, false, false);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_south")
    public static void southRotorThrust(GameTestHelper test) {
        checkStick(test, Direction.SOUTH, 1, 0, false, false);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_west")
    public static void westRotorThrust(GameTestHelper test) {
        checkStick(test, Direction.WEST, 1, 0, false, false);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_north")
    public static void northRotorThrust(GameTestHelper test) {
        checkStick(test, Direction.NORTH, 1, 0, false, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_east")
    public static void eastCoaxialThrust(GameTestHelper test) {
        checkStick(test, Direction.EAST, 0, 1, false, true);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_south")
    public static void southCoaxialThrust(GameTestHelper test) {
        checkStick(test, Direction.SOUTH, 0, 1, false, true);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_west")
    public static void westCoaxialThrust(GameTestHelper test) {
        checkStick(test, Direction.WEST, 0, 1, false, true);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_north")
    public static void northCoaxialThrust(GameTestHelper test) {
        checkStick(test, Direction.NORTH, 0, 1, false, true);
    }

    private static void checkStick(GameTestHelper test, Direction outward, int x, int y, boolean reverse,
                                   boolean coaxial) {
        var rig = assemble(test, true, coaxial, outward);
        var hub = rig.hub();
        var body = RigidBodyHandle.of(rig.ship());
        int pitch = reverse ? -35 : 35;
        var command = new RotorControl(x, y, 10, pitch, 51.2f, 0, RotorControl.Mode.RPM, reverse);
        test.runAfterDelay(6, () -> {
            // 先按端盖箭头取世界基向量。只测起步，避免把真实偏航算作杆向误差。
            // Project the first response onto the initial hub axes, before reaction torque turns the hull.
            var hull = rig.ship().logicalPose().orientation();
            var forward = hull.transform(rig.arrow());
            var axis = hull.transform(rig.axis());
            var right = forward.cross(axis, new Vector3d());
            var initial = body.getLinearVelocity(new Vector3d());
            hub.applyControl(command, hub.getBlockPos());
            test.assertTrue(hub.actualRpm(0) == command.targetRpm(), "powered rotor");
            test.runAfterDelay(1, () -> {
                hub.applyControl(command, hub.getBlockPos());
                checkBladePose(test, rig, command);
            });
            test.runAfterDelay(2, () -> {
                var dv = body.getLinearVelocity(new Vector3d()).sub(initial);
                double along = x * dv.dot(right) + y * dv.dot(forward);
                double across = y * dv.dot(right) - x * dv.dot(forward);
                if (coaxial) LOGGER.info("Coaxial stick=[{},{}] reverse={} along={} across={}",
                    x, y, reverse, along, across);
                test.assertTrue(along > .01, "stick response along=" + along);
                // 横装的另一杆向与重力平行。独立验证垂直于桨盘的推力。
                // Gravity acts along the unused stick direction on side mounts. Check thrust separately.
                if (outward == Direction.UP) test.assertTrue(Math.abs(across) < along * .2,
                    "stick response across=" + across);
                else test.assertTrue(dv.dot(axis) > .1, "outward thrust " + dv.dot(axis));
                double spin = body.getAngularVelocity(new Vector3d()).dot(axis);
                if (!coaxial) test.assertTrue(spin * command.targetRpm() > 0, "retain single-rotor yaw");
                else test.assertTrue(Math.abs(spin) < .05, "balanced coaxial reaction " + spin);
                var neutral = new RotorControl(0, 0, 10, pitch, 51.2f, 0, RotorControl.Mode.RPM, reverse);
                hub.applyControl(neutral, hub.getBlockPos());
                for (var base : hub.bases().bases())
                    test.assertTrue(hub.control(base.layer).pitchAt(hub.rotorAngleRadians(base.layer) + base.mountAngle)
                        == (base.layer == 0 ? pitch : -pitch), "equal pitch within each centered disk");
                cleanUp(test, rig);
            });
        });
    }

    // 第一拍直接测量 Sable 薄片的中面和 +Z 前缘，区分机头朝向、各层相位和几何桨距。
    // After one tick, measure each live plate's midplane and +Z edge independently of its pose builder.
    private static void checkBladePose(GameTestHelper test, Rig rig, RotorControl command) {
        var hub = rig.hub();
        var hull = rig.ship().logicalPose();
        var axis = rig.axis();
        var forward = rig.arrow();
        var right = forward.cross(axis, new Vector3d());
        var worldAxis = hull.orientation().transform(axis, new Vector3d());
        var center = JOMLConversion.atCenterOf(hub.getBlockPos());
        for (int layer = 0; layer < (hub.isCoaxial() ? 2 : 1); layer++) {
            int sign = layer == 0 ? 1 : -1;
            double rpm = sign * command.targetRpm() - .2 * Math.abs(command.targetRpm()) * command.yawRpm();
            double turn = rpm * 2 * Math.PI / 60 / 20;
            test.assertTrue(Math.abs(hub.actualRpm(layer) - rpm) < 1e-4
                && Math.abs(Math.IEEEremainder(hub.rotorAngleRadians(layer) - turn, 2 * Math.PI)) < 1e-5,
                "disk " + layer + " expected rpm=" + rpm + " turn=" + turn + " got "
                    + hub.actualRpm(layer) + " / " + hub.rotorAngleRadians(layer));
            for (int i = 0; i < 4; i++) {
                var base = hub.bases().layer(layer).get(i);
                if (!base.assembled) continue;
                var blade = RotorBaseManager.resolve(test.getLevel(), base);
                var world = blade.logicalPose().transformPosition(
                    RotorPhysics.plateCenter(blade.getPlot().getCenterBlock()), new Vector3d());
                var local = hull.transformPositionInverse(world, new Vector3d()).sub(center);
                double phase = turn + i * Math.PI / 2 + layer * Math.PI / 4;
                double offset = hub.isCoaxial() ? -.25 + 1.5 * layer : 0;
                var expected = new Vector3d(axis).mul(offset)
                    .fma(.9375 * Math.cos(phase), right).fma(-.9375 * Math.sin(phase), forward);
                test.assertTrue(local.distance(expected) < 1e-4,
                    "plate " + layer + "/" + i + " expected " + expected + " got " + local);
                double pitch = sign * command.basePitchDeg() - 10 * command.yawPitch()
                    + command.maxTiltDeg() * (command.x() * Math.sin(phase) + command.y() * Math.cos(phase));
                var edge = blade.logicalPose().orientation().transform(new Vector3d(0, 0, 1));
                test.assertTrue(Math.abs(worldAxis.dot(edge) - Math.sin(Math.toRadians(pitch))) < 1e-5,
                    "plate " + layer + "/" + i + " expected pitch " + pitch + " got axial edge " + worldAxis.dot(edge));
            }
        }
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_trim")
    public static void coaxialLiftCancelsYaw(GameTestHelper test) {
        checkYaw(test, false, 0, 0, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_reverse_trim")
    public static void reversedCoaxialLiftCancelsYaw(GameTestHelper test) {
        checkYaw(test, true, 0, 0, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_missing")
    public static void missingUpperBladeRestoresLowerReaction(GameTestHelper test) {
        checkYaw(test, false, 0, 0, true);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_rpm_right")
    public static void differentialRpmTurnsRight(GameTestHelper test) {
        checkYaw(test, false, 1, 0, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_rpm_left")
    public static void differentialRpmTurnsLeft(GameTestHelper test) {
        checkYaw(test, false, -1, 0, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_pitch_right")
    public static void differentialPitchTurnsRight(GameTestHelper test) {
        checkYaw(test, false, 0, 1, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_pitch_left")
    public static void differentialPitchTurnsLeft(GameTestHelper test) {
        checkYaw(test, false, 0, -1, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_mixed_yaw")
    public static void differentialSpeedAndPitchCombine(GameTestHelper test) {
        checkYaw(test, false, 1, 1, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_reverse_rpm")
    public static void reverseDrivePreservesRpmSteering(GameTestHelper test) {
        checkYaw(test, true, 1, 0, false);
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_reverse_pitch")
    public static void reverseDrivePreservesPitchSteering(GameTestHelper test) {
        checkYaw(test, true, 0, -1, false);
    }

    private static void checkYaw(GameTestHelper test, boolean reverse, int yawRpm, int yawPitch,
                                 boolean missingUpper) {
        var rig = assemble(test, true, true);
        var hub = rig.hub();
        var body = RigidBodyHandle.of(rig.ship());
        var command = new RotorControl(0, 0, 10, reverse ? -35 : 35, 153.6f, 0, RotorControl.Mode.RPM,
            reverse, yawRpm, yawPitch);
        if (missingUpper) test.runAfterDelay(4, () -> {
            test.assertTrue(hub.bases().retract(hub.baseCount(), test.getLevel()), "stow upper blade 1");
            test.assertTrue(hub.bases().bases().stream().filter(base -> base.assembled).count() == 7,
                "leave seven live blades");
        });
        for (int i = 6; i <= 12; i++) {
            int tick = i;
            test.runAfterDelay(tick, () -> {
                test.assertTrue(hub.applyControl(command, hub.getBlockPos()), "keep drive active");
                if (tick == 7) checkBladePose(test, rig, command);
                if (tick != 12) return;
                var v = body.getLinearVelocity(new Vector3d());
                var w = body.getAngularVelocity(new Vector3d());
                LOGGER.info("Coaxial after 6 ticks rpm=[{},{}] yawRpm={} yawPitch={} missingUpper={} vy={} wy={}",
                    hub.actualRpm(0), hub.actualRpm(1), yawRpm, yawPitch, missingUpper, v.y, w.y);
                test.assertTrue(v.isFinite() && w.isFinite() && v.y > 0, "coaxial climb " + v + " / " + w);
                if (!missingUpper) test.assertTrue(Math.hypot(w.x, w.z) < .01, "no unwanted tilt " + w);
                // Sable 按高度采样气压，净反扭矩可以略大于零。机头右转对应负 Y 角速度。
                // Height-dependent pressure allows a small residual. Right turns have negative Y angular velocity.
                int direction = missingUpper ? 1 : -(yawRpm + yawPitch);
                if (direction == 0) test.assertTrue(Math.abs(w.y) < .05, "trimmed yaw " + w.y);
                else test.assertTrue(direction * w.y > .05, "expected yaw sign " + direction + " got " + w.y);
                cleanUp(test, rig);
            });
        }
    }

    @GameTest(template = "rotor_empty", batch = "coaxial_yaw_release")
    public static void coaxialNeutralKeepsAccumulatedPhase(GameTestHelper test) {
        var rig = assemble(test, true, true);
        var hub = rig.hub();
        var body = RigidBodyHandle.of(rig.ship());
        var neutral = new RotorControl(0, 0, 10, 35, 90, 0, RotorControl.Mode.RPM, false);
        var right = new RotorControl(0, 0, 10, 35, 90, 0, RotorControl.Mode.RPM, false, .5f, .25f);
        // 先稳定反转两秒，向右偏航半秒，再回中两秒。每刻检查上一刻的实际相位增量。
        // Two seconds at neutral, half a second of right yaw, then two seconds back at neutral.
        double[] previous = new double[2];
        for (int i = 0; i <= 90; i++) {
            int tick = i;
            test.runAfterDelay(6 + tick, () -> {
                var w = body.getAngularVelocity(new Vector3d());
                var v = body.getLinearVelocity(new Vector3d());
                test.assertTrue(w.isFinite() && v.isFinite() && Math.hypot(w.x, w.z) < .01, "stable hull " + w);
                if (tick == 40 || tick == 50 || tick == 90)
                    LOGGER.info("Coaxial yaw release tick={} vy={} wy={}", tick, v.y, w.y);
                if (tick == 40) test.assertTrue(Math.abs(w.y) < .05, "balanced yaw " + w.y);
                if (tick == 50) test.assertTrue(w.y < -.1, "active yaw " + w.y);
                for (int layer = 0; layer < 2; layer++) {
                    double now = hub.rotorAngleRadians(layer);
                    if (tick > 0) {
                        boolean turning = tick > 40 && tick <= 50;
                        double rpm = (layer == 0 ? 90 : -90) - (turning ? 9 : 0);
                        double delta = now - previous[layer] - rpm * Math.PI / 600;
                        test.assertTrue(Math.abs(Math.IEEEremainder(delta, Math.PI * 2)) < 1e-5,
                            "phase discontinuity at tick " + tick + " disk " + layer);
                    }
                    previous[layer] = now;
                }
                if (tick == 90) {
                    test.assertTrue(Math.abs(w.y) < .05, "passive yaw decay " + w.y);
                    cleanUp(test, rig);
                } else hub.applyControl(tick >= 40 && tick < 50 ? right : neutral, hub.getBlockPos());
            });
        }
    }

    @GameTest(template = "rotor_empty", batch = "rotor_fast")
    public static void maxSpeedRemainsFinite(GameTestHelper test) {
        exercise(test, true, 512, 35);
    }

    @GameTest(template = "rotor_empty", batch = "rotor_drag")
    public static void stoppedRotorStillFeelsCrosswind(GameTestHelper test) {
        var rig = assemble(test, true);
        var body = RigidBodyHandle.of(rig.ship());
        test.runAfterDelay(5, () -> {
            body.addLinearAndAngularVelocity(new Vector3d(6, 0, 0), new Vector3d());
            test.runAfterDelay(8, () -> {
                // 只有普通阻尼时仍超过 5.7 格/秒。 / Global damping alone leaves over 5.7 blocks/s.
                double speed = body.getLinearVelocity(new Vector3d()).x;
                test.assertTrue(rig.hub().actualRpm() == 0 && speed > 0 && speed < 5.7, "passive drag " + speed);
                cleanUp(test, rig);
            });
        });
    }

    private static void cleanUp(GameTestHelper test, Rig rig) {
        release(test, rig);
        test.succeed();
    }

    private static void release(GameTestHelper test, Rig rig) {
        test.assertTrue(rig.hub().bases().retractAll(test.getLevel()), "stow after flight");
        SubLevelContainer.getContainer(test.getLevel()).removeSubLevel(rig.ship(), SubLevelRemovalReason.REMOVED);
    }

    private static void exercise(GameTestHelper test, boolean sails, float rpm, float pitch) {
        exercise(test, sails, new RotorControl(0, 0, 0, pitch, rpm, 0, RotorControl.Mode.RPM, false));
    }

    private static void exercise(GameTestHelper test, boolean sails, RotorControl command) {
        var rig = assemble(test, sails);
        var hub = rig.hub();
        var body = RigidBodyHandle.of(rig.ship());
        float rpm = command.targetRpm();
        for (int i = 6; i <= 26; i++) {
            int tick = i;
            test.runAfterDelay(tick, () -> {
                hub.applyControl(command, hub.getBlockPos());
                var v = body.getLinearVelocity(new Vector3d());
                var w = body.getAngularVelocity(new Vector3d());
                test.assertTrue(v.isFinite() && w.isFinite(), "finite carrier motion");
                test.assertTrue(v.length() < 200 && w.length() < 60, "unstable carrier " + v + " / " + w);
                if (tick == 12) {
                    test.assertTrue(hub.actualRpm() == rpm, "powered rotor");
                    if (sails) {
                        if (command.maxTiltDeg() == 0)
                            LOGGER.info("Single after 6 ticks rpm={} vy={} wy={}", rpm, v.y, w.y);
                        test.assertTrue(v.y > 0, "carrier must gain altitude " + v);
                        test.assertTrue(w.y * rpm > 0, "carrier must turn opposite the rotor " + w);
                        double tilt = Math.hypot(w.x, w.z);
                        if (command.maxTiltDeg() > 0) test.assertTrue(tilt > .01, "cyclic moment " + w);
                        else test.assertTrue(tilt < .01, "balanced rotor " + w);
                    } else test.assertTrue(v.y < 0 && Math.abs(w.y) < .001, "unloaded blades");
                }
                if (tick == 26) cleanUp(test, rig);
            });
        }
    }
}
