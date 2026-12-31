package io.github.y15173334444.csc_aviation.rotor;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RotorKinematicsTest {
    @Test void positivePitchRaisesThePositiveRpmLeadingEdge() {
        for (double pitch : new double[] {-35, 0, 35}) {
            var blade = RotorKinematics.orientation(new Quaterniond(), 0, pitch);
            var edge = blade.transform(new Vector3d(0, 0, 1));
            var normal = blade.transform(new Vector3d(0, 1, 0));
            assertEquals(Math.sin(Math.toRadians(pitch)), edge.y, 1e-12);
            assertEquals(-edge.y, normal.z, 1e-12);
            assertEquals(Math.cos(Math.toRadians(pitch)), normal.y, 1e-12);
        }
    }

    @Test void reversingChangesTheTangentWithoutFlippingTheBlade() {
        var axis = new Vector3d(0, 1, 0);
        var radial = new Vector3d(1, 0, 0);
        var normal = RotorKinematics.orientation(new Quaterniond(), 0, 35).transform(new Vector3d(0, 1, 0));
        for (double rpm : new double[] {-512, 0, 153.6, 512}) {
            var omega = RotorKinematics.relativeAngularVelocity(axis, rpm, radial, 0);
            var tangent = omega.cross(radial);
            double speed = rpm * Math.PI / 30;
            assertEquals(speed, tangent.z, 1e-12);
            assertEquals(-speed * Math.sin(Math.toRadians(35)), tangent.dot(normal), 1e-12);
        }
    }

    @Test void angularVelocityMatchesCyclicBladeMotionOnATiltedParent() {
        var parent = new Quaterniond().rotateXYZ(0.35, 2.4, 1.2);
        assertCyclicVelocity(new Quaterniond(parent).rotateY(-Math.PI / 2), parent.transform(new Vector3d(0, 1, 0)));
    }

    @Test void sideMountSpinsAboutTheTransformedShaftWithAnUpwardArrow() {
        var parent = new Quaterniond().rotateXYZ(0.35, 2.4, 1.2);
        // 朝南横放，局部 +Y 变为南、−Z 变为上。 / South-facing mount maps +Y south and −Z up.
        assertCyclicVelocity(new Quaterniond(parent).rotateX(Math.PI / 2), parent.transform(new Vector3d(0, 0, 1)));
    }

    private static void assertCyclicVelocity(Quaterniond frame, Vector3d axis) {
        var point = new Vector3d(3, 0.1, 0.6);
        // 固定相位步长做四阶差分，避免半角余弦在 π 附近丢失精度。
        // Use a fixed phase step and a fourth-order stencil near the half-angle cosine zero.
        double h = 1e-3;
        for (double phase : new double[] {0, 0.7, Math.PI / 2, Math.PI, 2 * Math.PI}) {
            var radial = RotorKinematics.radial(phase, 1).rotate(frame);
            for (double rpm : new double[] {-512, 0, 153.6, 512}) {
                double rate = rpm * Math.PI / 30;
                double pitchRate = Math.toRadians(-15 * Math.sin(phase) + 8 * Math.cos(phase)) * rate;
                var omega = RotorKinematics.relativeAngularVelocity(axis, rpm, radial, pitchRate);
                var velocity = omega.cross(cyclicPosition(frame, point, phase));
                var difference = cyclicPosition(frame, point, phase + h)
                    .sub(cyclicPosition(frame, point, phase - h)).mul(8)
                    .sub(cyclicPosition(frame, point, phase + 2 * h))
                    .add(cyclicPosition(frame, point, phase - 2 * h)).mul(rate / (12 * h));
                assertEquals(0, velocity.distance(difference), 1e-6, "phase=" + phase + ", rpm=" + rpm);
            }
        }
    }

    private static Vector3d cyclicPosition(Quaterniond frame, Vector3d point, double phase) {
        double pitch = 5 + 15 * Math.cos(phase) + 8 * Math.sin(phase);
        return RotorKinematics.orientation(frame, phase, pitch).transform(new Vector3d(point));
    }

    @Test void bladeAlwaysPointsOutwardsWithParentRotationAndPitch() {
        Quaterniond parent = new Quaterniond().rotateXYZ(0.35, 2.4, 1.2);
        for (int index = 0; index < 8; index++) {
            double phase = CyclicPitchMath.mountAzimuth(index, 8);
            var radial = RotorKinematics.radial(phase, 1).rotate(parent);
            var rotation = RotorKinematics.orientation(parent, phase, index * 25 - 90);
            assertEquals(0, rotation.transform(new Vector3d(1, 0, 0)).distance(radial), 1e-10);
        }
    }

    @Test void massShiftAndScaleLeaveRootStationary() {
        var root = new Vector3d(421, 79, 7);
        var plot = new Vector3d(-4000000.5, 64.5, 6000000.5);
        var mass = new Vector3d(plot).add(7.75, -3, 5);
        var scale = new Vector3d(2, 2, 2);
        var orientation = RotorKinematics.orientation(new Quaterniond().rotateZ(1), 1.8, -45);
        var center = RotorKinematics.centerOfMass(root, plot, mass, scale, orientation);
        var reconstructed = new Vector3d(plot).sub(mass).mul(scale).rotate(orientation).add(center);
        assertEquals(0, reconstructed.distance(root), 1e-10);
    }

    @Test void physicsSubstepsDoNotChangeRotationRate() {
        double whole = CyclicPitchMath.advanceAzimuth(0, 512, .05);
        double divided = 0;
        for (int i = 0; i < 8; i++) divided = CyclicPitchMath.advanceAzimuth(divided, 512, .05 / 8);
        assertEquals(whole, divided, 1e-10);
        assertEquals(0, CyclicPitchMath.advanceAzimuth(divided, -512, .05), 1e-10);
    }
}
