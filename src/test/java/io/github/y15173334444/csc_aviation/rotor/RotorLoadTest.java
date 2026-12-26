package io.github.y15173334444.csc_aviation.rotor;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RotorLoadTest {
    private static final double EPS = 1e-10;

    @Test void mirroredBladesSumLiftAndCancelLeverArms() {
        var load = new RotorLoad(2, new Matrix3d());
        var rotation = new Quaterniond();
        for (int x : new int[]{-2, 2}) {
            var arm = new Vector3d(x, 0, 0);
            load.addMass(1, new Matrix3d(), rotation, arm);
            load.addImpulse(new Vector3d(0, 4, 0), new Vector3d(), rotation, arm);
        }
        var result = load.response();
        assertNotNull(result);
        assertEquals(4, result.linear().y, EPS);
        assertEquals(0, result.angular().length(), EPS);
    }

    @Test void offsetLoadUsesCombinedCenterAndLocalMomentExactlyOnce() {
        var load = new RotorLoad(1, new Matrix3d());
        var rotation = new Quaterniond();
        var arm = new Vector3d(2, 0, 0);
        load.addMass(1, new Matrix3d(), rotation, arm);
        load.addImpulse(new Vector3d(0, 4, 0), new Vector3d(0, 0, 2), rotation, arm);
        // 合质心为 x=1，Izz=4，绕合质心的角冲量为 6。 / Combined COM x=1, Izz=4, moment=6.
        var result = load.response();
        assertNotNull(result);
        assertEquals(1.5, result.angular().z, EPS);
        assertEquals(.5, result.linear().y, EPS);
    }

    @Test void rotationMapsBothAnisotropicInertiaAndLocalImpulse() {
        var body = new Matrix3d().scaling(2, 3, 4);
        var load = new RotorLoad(2, body);
        var rotation = new Quaterniond().rotateZ(Math.PI / 2);
        load.addMass(2, new Matrix3d().scaling(9, 6, 3), rotation, new Vector3d());
        load.addImpulse(new Vector3d(2, 0, 0), new Vector3d(12, 0, 0), rotation, new Vector3d());
        var result = load.response();
        assertNotNull(result);
        assertEquals(1, result.linear().y, EPS);
        assertEquals(3, result.angular().y, EPS);
        assertEquals(3, body.m11(), EPS);
    }

    @Test void opposedDragProducesPureTorque() {
        var load = new RotorLoad(2, new Matrix3d());
        for (int x : new int[]{-1, 1}) {
            var arm = new Vector3d(x, 0, 0);
            load.addMass(1, new Matrix3d(), new Quaterniond(), arm);
            load.addImpulse(new Vector3d(0, 0, -x), new Vector3d(), new Quaterniond(), arm);
        }
        var result = load.response();
        assertNotNull(result);
        assertEquals(0, result.linear().length(), EPS);
        assertEquals(.4, result.angular().y, EPS);
    }

    @Test void emptyAndSingularBodiesDoNotReceiveInvalidImpulses() {
        var load = new RotorLoad(1, new Matrix3d().zero());
        assertNull(load.response());
        load.addImpulse(new Vector3d(0, 2, 0), new Vector3d(), new Quaterniond(), new Vector3d());
        assertNull(load.response());
    }
}
