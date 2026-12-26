package io.github.y15173334444.csc_aviation.rotor;

/**
 * 周期变距节点一次求值写进旋翼核心的控制量（纯值对象）。四部分对应节点 A–D：
 * 周期变距俯仰（x/y/s）、基础攻角（a）、RPM/油门双输入（rpm/throttle/mode）、
 * 旋转方向（reverse）。构造期全部钳制到合法域；{@link #targetRpm()} 把双输入模式
 * 与方向合成带符号目标转速。
 *
 * <p>Pure control value written into the rotor hub by one cyclic-pitch node evaluation.
 * The four parts mirror the node's A–D: cyclic pitch (x/y/s), collective (a), the dual
 * RPM/throttle input (rpm/throttle/mode) and the rotation direction (reverse). The
 * constructor clamps everything into range; {@link #targetRpm()} folds the dual-input
 * mode and the direction into a signed target RPM.</p>
 *
 * @param x 机身向右为正，范围 [-1,1] / rightward cyclic input in [-1,1]
 * @param y 机头箭头向前为正，范围 [-1,1] / forward cyclic input in [-1,1]
 * @param maxTiltDeg 周期变距最大倾角 s ∈ [0,90] / the cyclic max tilt s
 * @param basePitchDeg 基础攻角 a ∈ [-90,90] / the collective base pitch a
 * @param rpm RPM 输入 ∈ [-512,512] / the RPM input
 * @param throttle 油门输入 ∈ [-1,1] / the throttle input
 * @param mode 双输入模式 / the dual-input mode
 * @param reverse 反向（true = 目标转速取反）/ reverse (true = negate the target RPM)
 * @param yawRpm 共轴转速差动，正向右偏航 / speed differential, positive turns right
 * @param yawPitch 共轴总距差动，正向右偏航 / collective differential, positive turns right
 */
public record RotorControl(float x, float y, float maxTiltDeg, float basePitchDeg,
                           float rpm, float throttle, Mode mode, boolean reverse, float yawRpm, float yawPitch) {

    public RotorControl(float x, float y, float maxTiltDeg, float basePitchDeg,
                        float rpm, float throttle, Mode mode, boolean reverse) {
        this(x, y, maxTiltDeg, basePitchDeg, rpm, throttle, mode, reverse, 0, 0);
    }

    /** 双输入模式。/ the dual-input mode. */
    public enum Mode {
        /** 油门模式：目标转速 = 油门 × 512。/ throttle mode: target = throttle × 512. */
        THROTTLE,
        /** RPM 模式：目标转速 = RPM 输入。/ RPM mode: target = the RPM input. */
        RPM
    }

    /** 全零控制（静止、零攻角）。/ an all-zero control (stopped, zero pitch). */
    public static final RotorControl IDLE =
        new RotorControl(0f, 0f, 0f, 0f, 0f, 0f, Mode.THROTTLE, false);

    /** 规则化：x/y 钳 [-1,1]、s 钳 [0,90]、a 钳 [-90,90]、rpm 钳 [-512,512]、
     *  油门钳 [-1,1]；mode 缺省 = 油门档。/ Normalizes: x/y clamp to [-1,1], s to
     *  [0,90], a to [-90,90], rpm to [-512,512], throttle to [-1,1]; a null mode reads
     *  as throttle. */
    public RotorControl {
        x = CyclicPitchMath.clamp(x, -1f, 1f);
        y = CyclicPitchMath.clamp(y, -1f, 1f);
        maxTiltDeg = CyclicPitchMath.clamp(maxTiltDeg, 0f, CyclicPitchMath.MAX_TILT_DEG);
        basePitchDeg = CyclicPitchMath.clamp(basePitchDeg, -CyclicPitchMath.PITCH_LIMIT_DEG,
            CyclicPitchMath.PITCH_LIMIT_DEG);
        rpm = CyclicPitchMath.clamp(rpm, -CyclicPitchMath.MAX_RPM, CyclicPitchMath.MAX_RPM);
        throttle = CyclicPitchMath.clamp(throttle, -1f, 1f);
        yawRpm = CyclicPitchMath.clamp(yawRpm, -1f, 1f);
        yawPitch = CyclicPitchMath.clamp(yawPitch, -1f, 1f);
        mode = mode == null ? Mode.THROTTLE : mode;
    }

    /**
     * 两层反转，镜像总距，保留随各自方位求值的同向周期项。正偏航增加朝右转动机身的反扭矩。
     * Mirror collective and RPM, keep cyclic in the body frame. Positive yaw favors rightward reaction torque.
     */
    RotorControl forDisk(boolean upper) {
        float sign = upper ? -1f : 1f;
        float speed = targetRpm();
        float mixedRpm = sign * speed - Math.abs(speed) * .20f * yawRpm;
        float collective = sign * basePitchDeg - 10f * yawPitch;
        return new RotorControl(x, y, maxTiltDeg, collective, mixedRpm, 0, Mode.RPM, false);
    }

    /** 双输入模式合成后的目标转速（未含方向）。/ the target RPM after folding the
     *  dual-input mode (direction not applied).
     *  @return 目标转速 / the target RPM */
    public float magnitudeRpm() {
        return mode == Mode.RPM ? rpm : CyclicPitchMath.rpmFromThrottle(throttle);
    }

    /** 带符号目标转速（方向已应用）。/ the signed target RPM (direction applied).
     *  @return 目标转速 / the target RPM */
    public float targetRpm() {
        float magnitude = magnitudeRpm();
        return reverse ? -magnitude : magnitude;
    }

    /** 用旋翼本地相位求攻角。 / Sample pitch at a rotor-local phase. */
    public float pitchAt(double phase) {
        return CyclicPitchMath.pitchDegrees(basePitchDeg, maxTiltDeg, x, y, phase);
    }

    // 周期项对方位角求导。饱和时停止变距，指令突变不产生虚假的速度尖峰。
    // Differentiate only the cyclic law. Suppress clipped motion and command discontinuities.
    double pitchRate(double phase, float actualRpm) {
        if (actualRpm == 0 || maxTiltDeg == 0 || Math.abs(pitchAt(phase)) >= CyclicPitchMath.PITCH_LIMIT_DEG)
            return 0;
        // 对相位求导等价于把杆量 (x, y) 变成 (-y, x)。 / Phase derivative uses the same law at (-y, x).
        double slope = maxTiltDeg * CyclicPitchMath.cyclicFactor(-y, x, phase);
        return Math.toRadians(slope) * actualRpm * Math.PI / 30.0;
    }
}
