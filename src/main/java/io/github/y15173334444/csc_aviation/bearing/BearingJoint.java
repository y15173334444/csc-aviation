package io.github.y15173334444.csc_aviation.bearing;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.rotary.RotaryConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.rotary.RotaryConstraintHandle;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlock;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import net.minecraft.core.Direction;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

/** 关节句柄只在两端同时加载时有效。 / A live hinge exists only while both endpoints are loaded. */
final class BearingJoint {
    private static final Quaterniondc IDENTITY = new Quaterniond();
    // Rapier 默认按加速度调节。绝对力矩上限让重载可堵转，反扭由约束求解器承担。
    // Acceleration-based gains with a finite torque cap. The solver reacts on the parent.
    private static final double STIFFNESS = 12000;
    private static final double DAMPING = 210;
    private static final double MAX_TORQUE = 16384;
    private final BearingMotor motor = new BearingMotor();
    private RotaryConstraintHandle handle;
    private ServerSubLevel parent;
    private ServerSubLevel child;
    private Direction facing;
    private Vector3d axis;
    private boolean holding;
    private double lastInertia;
    private float angle;
    private float rpm;

    boolean connected() { return handle != null && handle.isValid(); }
    float angle() { return angle; }
    float rpm() { return rpm; }
    boolean touches(ServerSubLevel body) { return parent == body || child == body; }

    void close() {
        if (connected()) handle.remove();
        forget();
    }

    void forget() {
        handle = null;
        parent = child = null;
        holding = false;
        lastInertia = 0;
        angle = rpm = 0;
        motor.release();
    }

    void drive(PhysicsPipeline pipeline, PhysicsBearingBlockEntity hub, ServerSubLevel carrier,
               ServerSubLevel plate, double dt) {
        Direction direction = hub.getBlockState().getValue(PhysicsBearingBlock.FACING);
        if (!connected() || parent != carrier || child != plate || facing != direction) {
            close();
            // 两地块在初装时坐标轴平行。局部法线相同使六个朝向共享零位。
            // Aligned local normals give all six mount directions the same mechanical zero.
            axis = JOMLConversion.atLowerCornerOf(direction.getNormal());
            var config = new RotaryConstraintConfiguration(JOMLConversion.atCenterOf(hub.getBlockPos()),
                JOMLConversion.atCenterOf(plate.getPlot().getCenterBlock()), axis, axis);
            try {
                handle = pipeline.addConstraint(carrier, plate, config);
            } catch (UnsupportedOperationException staticBackend) {
                return;
            }
            if (!connected()) return;
            parent = carrier;
            child = plate;
            facing = direction;
            sample(pipeline);
        }
        BearingControl control = hub.poweredControl();
        if (control == null || !control.servo() && control.rpm() != 0) {
            // 释放定位马达，保留铰链。必须显式重设力矩上限。
            // Keep the hinge. Sable retains a motor limit until explicitly overwritten.
            if (holding) handle.setMotor(RotaryConstraintHandle.DEFAULT_AXIS, 0, 0, 0, true, 0);
            holding = false;
            motor.release();
            if (control != null) driveSpeed(pipeline, control.rpm(), dt);
            else lastInertia = 0;
            return;
        }
        lastInertia = 0;
        double reference = motor.advance(control, angle, dt);
        handle.setMotor(RotaryConstraintHandle.DEFAULT_AXIS, -Math.toRadians(reference),
            STIFFNESS, DAMPING, true, MAX_TORQUE);
        if (!holding || Math.abs(BearingMotor.wrap(reference - angle)) > 0.001) {
            pipeline.wakeUp(child);
            if (parent != null) pipeline.wakeUp(parent);
        }
        holding = true;
    }

    // Sable 1.2.2 只提供定位马达。连续转动按实测相对转速施加成对的局部角冲量。
    // The 1.2.2 motor only targets positions. Drive speed with opposite local angular impulses.
    private void driveSpeed(PhysicsPipeline pipeline, double target, double dt) {
        var mass = child.getMassTracker();
        double inertia;
        if (parent == null) {
            // 固定轴用平行轴定理。 / Shift inertia from the load's center to its fixed pivot.
            var offset = JOMLConversion.atCenterOf(child.getPlot().getCenterBlock()).sub(mass.getCenterOfMass());
            inertia = axis.dot(mass.getInertiaTensor().transform(axis, new Vector3d()))
                + mass.getMass() * offset.cross(axis).lengthSquared();
        } else {
            // 自由母体按两端角速度响应之和计算，偏心时保守地逐步追速。
            // Both bodies can spin. Use their combined compliance for a conservative velocity correction.
            var sum = mass.getInverseInertiaTensor().transform(axis, new Vector3d())
                .add(parent.getMassTracker().getInverseInertiaTensor().transform(axis, new Vector3d()));
            inertia = 1 / axis.dot(sum);
        }
        // Sable 先更新惯量，Rapier 到积分时才提交。起动及大幅增加载荷时等一个子步，
        // 避免旧的轻转子在新载荷生效前被加速到目标转速。小幅变动取较小值。
        // Rapier commits mass edits after impulses. Wait one step on startup or a large increase
        // so the old light rotor cannot accelerate on behalf of the new load.
        double previous = lastInertia;
        lastInertia = Double.isFinite(inertia) && inertia > 0 ? inertia : 0;
        if (lastInertia == 0 || lastInertia > previous * 1.05) return;
        inertia = Math.min(previous, lastInertia);
        double impulse = Math.clamp((rpm - target) * Math.PI / 30 * inertia, -MAX_TORQUE * dt, MAX_TORQUE * dt);
        if (Math.abs(impulse) < 1e-9) return;
        var torque = new Vector3d(axis).mul(impulse);
        pipeline.applyLinearAndAngularImpulse(child, JOMLConversion.ZERO, torque, true);
        if (parent != null) pipeline.applyLinearAndAngularImpulse(parent, JOMLConversion.ZERO, torque.negate(), true);
    }

    void sample(PhysicsPipeline pipeline) {
        if (!connected() || child.isRemoved() || parent != null && parent.isRemoved()) return;
        Quaterniondc orientation = parent == null ? IDENTITY : parent.logicalPose().orientation();
        double twist = BearingMotor.angle(orientation, child.logicalPose().orientation(), axis);
        Vector3d spin = pipeline.getAngularVelocity(child, new Vector3d());
        if (parent != null) spin.sub(pipeline.getAngularVelocity(parent, new Vector3d()));
        double speed = -spin.dot(orientation.transform(axis, new Vector3d())) * 30 / Math.PI;
        if (Double.isFinite(twist) && Double.isFinite(speed)) {
            angle = (float) twist;
            rpm = (float) speed;
        }
    }
}
