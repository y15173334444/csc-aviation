package io.github.y15173334444.csc_aviation.bearing;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;

/** 每物理子步更新的单圈指令，单位为度。 / Single-turn position reference in degrees, advanced per substep. */
final class BearingMotor {
    // 堵转时限制目标超前量，避免解卡后追赶数圈。 / Bound lag so a stalled drive cannot bank turns.
    private static final double MAX_LEAD = 75;
    private boolean driving;
    private boolean braking;
    private double reference;

    void release() {
        driving = false;
    }

    double advance(BearingControl input, double angle, double dt) {
        boolean brake = input.demandRpm() == 0;
        if (!driving || brake != braking) reference = angle;
        driving = true;
        braking = brake;
        // 只在舵机或主动制动时调用。1 RPM 等于每秒 6 度。
        // Only servo positioning and active braking use this reference. One RPM is 6 degrees/s.
        if (!brake) {
            double remaining = input.error((float) reference);
            double limit = 6 * dt * input.limit();
            reference += Math.clamp(remaining, -limit, limit);
        }
        double lead = wrap(reference - angle);
        reference = wrap(angle + Math.clamp(lead, -MAX_LEAD, MAX_LEAD));
        return reference;
    }

    static double wrap(double angle) {
        angle %= 360;
        return angle > 180 ? angle - 360 : angle < -180 ? angle + 360 : angle;
    }

    // 仅取相对姿态沿安装轴的扭转量。正面看顺时针为正，与右手角相反。
    // Project relative rotation onto the shaft. Clockwise viewed from the plate is positive.
    static double angle(Quaterniondc parent, Quaterniondc plate, Vector3dc localAxis) {
        Quaterniond relative = parent.difference(plate, new Quaterniond());
        double projection = relative.x * localAxis.x() + relative.y * localAxis.y() + relative.z * localAxis.z();
        return wrap(-2 * Math.toDegrees(Math.atan2(projection, relative.w)));
    }
}
