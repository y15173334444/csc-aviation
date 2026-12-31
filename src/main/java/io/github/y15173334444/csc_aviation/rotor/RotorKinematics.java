package io.github.y15173334444.csc_aviation.rotor;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * 转子局部坐标中 +X 径向，+Z 切向，+Y 轴向。角度从 +X 向 +Z 增大。
 * Rotor coordinates use radial +X, tangent +Z and axial +Y, advancing from +X to +Z.
 */
public final class RotorKinematics {
    private RotorKinematics() {}

    public static Vector3d radial(double azimuth, double radius) {
        return new Vector3d(radius * Math.cos(azimuth), 0, radius * Math.sin(azimuth));
    }

    /**
     * 正桨距抬高正转时的前缘（叶片局部 +Z），反转保持同一几何桨距。
     * Positive pitch raises the forward edge (blade-local +Z) for positive RPM.
     * Reversing the rotor preserves the geometric pitch.
     * @param frame 核心的世界朝向（含母体姿态与安装朝向） / world orientation of the mounted hub
     * @param azimuth 旋翼局部方位角（弧度） / rotor-local azimuth in radians
     * @param pitchDegrees 有符号桨距（度） / signed pitch in degrees
     * @return 叶片在世界中的朝向 / blade orientation in world space
     */
    public static Quaterniond orientation(Quaterniondc frame, double azimuth, double pitchDegrees) {
        return new Quaterniond(frame).rotateY(-azimuth).rotateX(-Math.toRadians(pitchDegrees)).normalize();
    }

    /**
     * 与 {@link #orientation} 的两个旋转同号，结果不含母体自转。
     * Match the two signed rotations in {@link #orientation}, excluding parent angular velocity.
     * @param worldAxis 旋翼轴朝外的世界单位向量 / outward rotor axis in world space
     * @param signedRpm 带符号的旋翼实际转速 / signed actual rotor RPM
     * @param worldRadial 叶片局部 +X 的世界单位向量 / blade +X unit vector in world space
     * @param pitchRateRadPerSec 有符号桨距变化率（弧度每秒） / signed pitch rate in rad/s
     * @return 世界坐标系中叶片相对母体的角速度（弧度每秒） / relative angular velocity in world axes (rad/s)
     */
    public static Vector3d relativeAngularVelocity(Vector3dc worldAxis, double signedRpm,
                                                   Vector3dc worldRadial, double pitchRateRadPerSec) {
        return new Vector3d(worldAxis).mul(-signedRpm * Math.PI / 30.0)
            .fma(-pitchRateRadPerSec, worldRadial);
    }

    /** 用根方块中心定位质心，加减偏心载荷时根不漂移。 / Anchor the root even when mass changes. */
    public static Vector3d centerOfMass(Vector3dc rootWorld, Vector3dc rootPlot, Vector3dc comPlot,
                                        Vector3dc scale, Quaterniondc rotation) {
        return new Vector3d(comPlot).sub(rootPlot).mul(scale).rotate(rotation).add(rootWorld);
    }
}
