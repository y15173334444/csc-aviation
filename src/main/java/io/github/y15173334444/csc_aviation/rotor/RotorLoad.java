package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.util.SableMathUtils;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * 同一机身所有旋翼的一次子步。以机身质心为原点，所有量在机身局部坐标系内。
 * One substep for all hubs on a carrier. Work in carrier axes about its original center of mass.
 */
final class RotorLoad {
    private final double bodyMass;
    private final Matrix3dc bodyInertia;
    private final Matrix3d inertia;
    private final Vector3d firstMoment = new Vector3d();
    private final Vector3d impulse = new Vector3d();
    private final Vector3d torque = new Vector3d();
    private double mass;

    RotorLoad(double bodyMass, Matrix3dc bodyInertia) {
        this.mass = this.bodyMass = bodyMass;
        this.bodyInertia = bodyInertia;
        this.inertia = new Matrix3d(bodyInertia);
    }

    // 变换叶片自身惯量，再按平行轴定理平移。无帆的叶片及载荷也计入。
    // Rotate each inertia tensor and use the parallel-axis theorem, including unsailed blades and cargo.
    void addMass(double bladeMass, Matrix3dc bladeInertia, Quaterniondc rotation, Vector3dc offset) {
        mass += bladeMass;
        firstMoment.fma(bladeMass, offset);
        var r = new Matrix3d().rotation(rotation);
        inertia.add(new Matrix3d(r).mul(bladeInertia).mul(r.transpose()));
        SableMathUtils.fmaInertiaTensor(offset, bladeMass, inertia);
    }

    // Sable 已算出绕叶片质心的角冲量，只补一次质心之间的力臂。
    // Sable includes the moment about the blade COM. Add the lever between the two centers once.
    void addImpulse(Vector3dc linear, Vector3dc angular, Quaterniondc rotation, Vector3dc offset) {
        var force = rotation.transform(linear, new Vector3d());
        impulse.add(force);
        torque.add(rotation.transform(angular, new Vector3d())).add(offset.cross(force, new Vector3d()));
    }

    record Response(Vector3d linear, Vector3d angular) {}

    // 先解合质心的速度变化，再换算成 Rapier 机身刚体的等效冲量。不要改写 Sable 质量或重复加重力。
    // Solve at the combined COM, then express the response as impulses on the original Rapier body.
    Response response() {
        if (!(mass > 0) || !Double.isFinite(mass) || !impulse.isFinite() || !torque.isFinite()
            || impulse.lengthSquared() + torque.lengthSquared() < 1e-24) return null;
        var center = firstMoment.div(mass, new Vector3d());
        var combined = SableMathUtils.fmaInertiaTensor(center, -mass, new Matrix3d(inertia));
        if (!(combined.determinant() > 0) || !combined.isFinite()) return null;
        var aboutCenter = torque.sub(center.cross(impulse, new Vector3d()), new Vector3d());
        var deltaSpin = combined.invert().transform(aboutCenter);
        var linear = impulse.div(mass, new Vector3d()).add(center.cross(deltaSpin, new Vector3d())).mul(bodyMass);
        var angular = bodyInertia.transform(deltaSpin);
        return linear.isFinite() && angular.isFinite() ? new Response(linear, angular) : null;
    }
}
