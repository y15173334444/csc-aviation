package io.github.y15173334444.csc_aviation.rotor;

/**
 * 周期变距的纯数学：输入钳制、逐叶片攻角、油门→转速、方位角推进。全部是可单测的
 * 静态纯函数，不触任何 Minecraft / Sable / Create 类型。
 *
 * <p>攻角公式为 {@code pitch = base + maxTilt · (x·sin ψ + y·cos ψ)}。
 * x 向机身右侧，y 沿机头箭头向前。ψ 从右侧向后增加（安装角 + 旋翼累计转角）。x/y 超出单位圆时先等比缩放。
 * x/y ∈ [-1,1] 是周期变距的
 * 两个分量，maxTilt ∈ [0,90] 是周期变距部分的最大倾角，base ∈ [-90,90] 是基础攻角；
 * 结果钳制到 [-90,90]。{@code x=0, y=0} 时所有底座取同一基础攻角。</p>
 *
 * <p>Pure cyclic-pitch math: input clamping, per-blade pitch, throttle→RPM, azimuth
 * advance. All static pure functions — no Minecraft / Sable / Create types, so they are
 * unit-testable headless. The pitch law is
 * {@code pitch = base + maxTilt · (x·sin ψ + y·cos ψ)}, after limiting the XY vector to unit length.
 * Positive x points right and positive y follows the hub arrow. Azimuth ψ advances from right to aft
 * (mount angle + accumulated rotor angle). The two cyclic components are in
 * [-1,1], maxTilt the cyclic part's maximum tilt in degrees, base the collective pitch in
 * [-90,90]; the result clamps to [-90,90]. {@code x=0, y=0} gives every base the same
 * base pitch.</p>
 */
public final class CyclicPitchMath {

    /** RPM 输入上限（±）。/ the RPM input ceiling (±). */
    public static final float MAX_RPM = 512f;

    /** 攻角上下限（度）。/ the pitch clamp (degrees). */
    public static final float PITCH_LIMIT_DEG = 90f;

    /** 周期变距最大倾角上限（度）。/ the cyclic max-tilt ceiling (degrees). */
    public static final float MAX_TILT_DEG = 90f;

    private CyclicPitchMath() {}

    /** 钳制到 [lo, hi]（lo &gt; hi 时按 lo 收口）。/ Clamps to [lo, hi] (collapses to lo
     *  when lo &gt; hi).
     *  @param v 值 / the value
     *  @param lo 下限 / the lower bound
     *  @param hi 上限 / the upper bound
     *  @return 钳制后的值 / the clamped value */
    public static float clamp(float v, float lo, float hi) {
        // 非有限输入回中，绝不当成反向满油门。 / Invalid signals must never select full reverse.
        if (!Float.isFinite(v)) v = 0f;
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** 油门 [-1,1] → RPM [-512,512]（线性）。/ Throttle [-1,1] → RPM [-512,512] (linear).
     *  @param throttle 油门 / the throttle
     *  @return 转速 / the RPM */
    public static float rpmFromThrottle(float throttle) {
        return clamp(throttle, -1f, 1f) * MAX_RPM;
    }

    /** 把任意 RPM 与旋转方向收成带符号转速：{@code |rpm| ≤ 512}，方向 −1/0/+1 乘号。
     *  Normalizes an RPM and a direction into a signed speed: {@code |rpm| ≤ 512}, the
     *  −1/0/+1 direction applied as a sign.
     *  @param rpm 输入转速 / the input RPM
     *  @param direction −1 / 0 / +1 / the direction
     *  @return 带符号转速 / the signed speed */
    public static float signedRpm(float rpm, int direction) {
        float magnitude = Math.abs(clamp(rpm, -MAX_RPM, MAX_RPM));
        int sign = Integer.signum(direction);
        return sign == 0 ? 0f : magnitude * sign;
    }

    /**
     * 单底座攻角（度）按机头坐标计算，钳制到 [-90,90]。
     * <p>One base's pitch in degrees; clamped to [-90,90].</p>
     *
     * @param baseDeg 基础攻角 a（度）/ the collective base pitch a (degrees)
     * @param maxTiltDeg 周期变距最大倾角 s（度）/ the cyclic max tilt s (degrees)
     * @param x 周期变距分量 x ∈ [-1,1] / the cyclic component x
     * @param y 周期变距分量 y ∈ [-1,1] / the cyclic component y
     * @param azimuthRad 底座当前方位角 ψ（弧度）/ the base's current azimuth ψ (radians)
     * @return 攻角（度）/ the pitch (degrees)
     */
    public static float pitchDegrees(float baseDeg, float maxTiltDeg, float x, float y,
                                     double azimuthRad) {
        float base = clamp(baseDeg, -PITCH_LIMIT_DEG, PITCH_LIMIT_DEG);
        float tilt = clamp(maxTiltDeg, 0f, MAX_TILT_DEG);
        double cyclic = tilt * cyclicFactor(x, y, azimuthRad);
        return clamp((float) (base + cyclic), -PITCH_LIMIT_DEG, PITCH_LIMIT_DEG);
    }

    // 右侧帆增距产生向前的切向分力，后侧帆增距产生向右的分力。相位跟随机头。
    // For upright sails, more pitch on the right pushes forward, and more aft pushes right.
    static double cyclicFactor(float x, float y, double phase) {
        if (!Double.isFinite(phase)) return 0;
        float right = clamp(x, -1f, 1f);
        float forward = clamp(y, -1f, 1f);
        return (right * Math.sin(phase) + forward * Math.cos(phase))
            / Math.max(1, Math.hypot(right, forward));
    }

    /** 推进方位角：每物理子步 {@code ψ += 2π · rpm/60 · dt}。正 RPM = 方位角增大。
     *  Advances the azimuth: {@code ψ += 2π · rpm/60 · dt} per physics substep.
     *  @param azimuthRad 当前方位角（弧度）/ the current azimuth (radians)
     *  @param rpm 带符号转速 / the signed RPM
     *  @param dtSeconds 子步时长（秒）/ the substep duration (seconds)
     *  @return 新方位角（弧度，未归一化）/ the new azimuth (radians, unnormalized) */
    public static double advanceAzimuth(double azimuthRad, float rpm, double dtSeconds) {
        if (!Double.isFinite(azimuthRad)) azimuthRad = 0.0;
        if (!Float.isFinite(rpm) || !Double.isFinite(dtSeconds) || dtSeconds <= 0.0) return azimuthRad;
        return azimuthRad + (Math.PI * 2.0) * (rpm / 60.0) * dtSeconds;
    }

    /**
     * 包内角度用 float 表示，最近的 float π 略大于 π。向内取一格，避免回包后正负端点互换。
     * The nearest float to π exceeds π. Keep both slider ends inside the signed half turn
     * so normalization and server echo preserve the chosen end.
     */
    public static float mountAngleForPacket(double degrees) {
        float limit = Math.nextDown((float) Math.PI);
        return Math.clamp((float) Math.toRadians(degrees), -limit, limit);
    }

    /** 安装角显示为有符号角度，忽略整数刻度的传输舍入误差。 / Remove wire rounding at integer degrees. */
    public static float mountAngleForSlider(double radians) {
        double degrees = Math.IEEEremainder(Math.toDegrees(radians), 360);
        double nearest = Math.rint(degrees);
        return (float) (Math.abs(degrees - nearest) < 1e-5 ? nearest : degrees);
    }

    /** 方位角归一化到 [0, 2π)。/ Normalizes an azimuth into [0, 2π).
     *  @param radians 角度（弧度）/ the angle (radians)
     *  @return 归一化角 / the normalized angle */
    public static double normalizeRadians(double radians) {
        if (!Double.isFinite(radians)) return 0.0;
        double twoPi = Math.PI * 2.0;
        double r = radians % twoPi;
        return r < 0 ? r + twoPi : r;
    }

    /** 薄片位于局部 +X 面，外表面与第一格桨叶相接。 / Flush against the first blade block on local +X. */
    public static final double PLATE_THICKNESS = 4.0 / 16;
    public static final double PLATE_OFFSET = (1 - PLATE_THICKNESS) / 2;

    /**
     * 均布薄片在全变距范围内与核心、相邻底座各留至少 1/16 格。手调安装角后可能重叠。
     * Evenly spaced plates clear the hub and neighbors by at least 1/16 block at any pitch.
     * Custom azimuths can overlap.
     * @param count 核心配置的底座总数，含收起的底座 / configured mounts, including retracted ones
     * @return 旋转轴到薄片中心的距离，单位为格 / distance from the axis to the plate center in blocks
     */
    public static double mountRadius(int count) {
        double gap = 1.0 / 16;
        // 核心的扫角半径与方形薄片在 45° 变距时的半宽相同。
        // The hub corner radius equals the half-width of a square plate pitched at 45°.
        double halfDiagonal = Math.sqrt(0.5);
        double innerEdge = halfDiagonal + gap;
        if (count > 1) {
            // 内侧角与两底座角平分线之间各留半个间隙。
            // Each inner corner clears the bisector between neighboring mounts by half the gap.
            double halfAngle = Math.PI / count;
            double neighborLimit = (halfDiagonal * Math.cos(halfAngle) + gap / 2) / Math.sin(halfAngle);
            innerEdge = Math.max(innerEdge, neighborLimit);
        }
        return Math.ceil(innerEdge * 16) / 16 + PLATE_THICKNESS / 2;
    }

    /** 第 {@code index} 个底座的安装方位角（等分圆周）。/ The mount azimuth of base
     *  {@code index} (evenly spaced).
     *  @param index 底座序号（0 起）/ the base index (0-based)
     *  @param count 底座总数（&gt; 0）/ the base count (&gt; 0)
     *  @return 安装方位角（弧度）/ the mount azimuth (radians) */
    public static double mountAzimuth(int index, int count) {
        if (count <= 0) return 0.0;
        int wrapped = Math.floorMod(index, count);
        return (Math.PI * 2.0) * wrapped / count;
    }
}
