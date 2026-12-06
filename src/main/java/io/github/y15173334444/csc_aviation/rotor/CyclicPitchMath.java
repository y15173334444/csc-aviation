package io.github.y15173334444.csc_aviation.rotor;

/**
 * 周期变距的纯数学：输入钳制、逐叶片攻角、油门→转速、方位角推进。全部是可单测的
 * 静态纯函数，不触任何 Minecraft / Sable / Create 类型。
 *
 * <p>攻角公式（经典周期变距）：{@code pitch = base + maxTilt · (x·cos ψ + y·sin ψ)}，
 * 其中 ψ 为该底座当前的方位角（安装角 + 旋翼累计转角）。x/y ∈ [-1,1] 是周期变距的
 * 两个分量，maxTilt ∈ [0,90] 是周期变距部分的最大倾角，base ∈ [-90,90] 是基础攻角；
 * 结果钳制到 [-90,90]。{@code x=0, y=0} 时所有底座取同一基础攻角。</p>
 *
 * <p>Pure cyclic-pitch math: input clamping, per-blade pitch, throttle→RPM, azimuth
 * advance. All static pure functions — no Minecraft / Sable / Create types, so they are
 * unit-testable headless. The pitch law is the classic cyclic form
 * {@code pitch = base + maxTilt · (x·cos ψ + y·sin ψ)}, where ψ is the base's current
 * azimuth (mount angle + accumulated rotor angle); x/y are the two cyclic components in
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
        if (!Float.isFinite(v)) return lo;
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
     * 单底座攻角（度）：{@code base + maxTilt·(x·cos ψ + y·sin ψ)}，钳制到 [-90,90]。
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
        float cx = clamp(x, -1f, 1f);
        float cy = clamp(y, -1f, 1f);
        double cyclic = tilt * (cx * Math.cos(azimuthRad) + cy * Math.sin(azimuthRad));
        return clamp((float) (base + cyclic), -PITCH_LIMIT_DEG, PITCH_LIMIT_DEG);
    }

    /** 推进方位角：每物理子步 {@code ψ += 2π · rpm/60 · dt}。正 RPM = 方位角增大。
     *  Advances the azimuth: {@code ψ += 2π · rpm/60 · dt} per physics substep.
     *  @param azimuthRad 当前方位角（弧度）/ the current azimuth (radians)
     *  @param rpm 带符号转速 / the signed RPM
     *  @param dtSeconds 子步时长（秒）/ the substep duration (seconds)
     *  @return 新方位角（弧度，未归一化）/ the new azimuth (radians, unnormalized) */
    public static double advanceAzimuth(double azimuthRad, float rpm, double dtSeconds) {
        if (!Double.isFinite(azimuthRad)) azimuthRad = 0.0;
        if (!Double.isFinite(dtSeconds) || dtSeconds <= 0.0) return azimuthRad;
        return azimuthRad + (Math.PI * 2.0) * (rpm / 60.0) * dtSeconds;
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
