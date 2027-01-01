package io.github.y15173334444.csc_aviation.bearing;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BearingMotorTest {
    @Test void relativeTwistIgnoresCarrierPoseAndQuaternionSignOnAllSixFaces() {
        var carrier = new Quaterniond().rotateXYZ(0.85, -1.4, 2.1);
        for (int i = 0; i < 3; i++) {
            for (int sign : new int[]{1, -1}) {
                var axis = new Vector3d().setComponent(i, sign);
                for (int angle : new int[]{-179, -60, 0, 45, 179}) {
                    var plate = new Quaterniond(carrier).rotateAxis(Math.toRadians(-angle), axis);
                    var opposite = new Quaterniond(-plate.x, -plate.y, -plate.z, -plate.w);
                    assertEquals(angle, BearingMotor.angle(carrier, plate, axis), 1e-8);
                    assertEquals(angle, BearingMotor.angle(carrier, opposite, axis), 1e-8);
                }
            }
        }
    }

    @Test void servoRespectsLimitAcrossTheSeamAndStopsAtTarget() {
        var motor = new BearingMotor();
        var servo = new BearingControl(true, 0, -178, 30);
        assertEquals(-179.2, motor.advance(servo, 179, .01), 1e-5);
        assertEquals(-178, motor.advance(servo, -179.2, .01), 1e-5);
        assertEquals(-178, motor.advance(servo, -178, .01), 1e-5);
    }

    @Test void brakeHoldsItsCapturePointAndRecapturesOnPowerReturn() {
        var motor = new BearingMotor();
        var brake = new BearingControl(false, 0, 0, 30);
        motor.advance(new BearingControl(true, 0, 90, 30), 0, .05);
        assertEquals(5, motor.advance(brake, 5, .05));
        assertEquals(5, motor.advance(brake, 12, .05));
        motor.release();
        assertEquals(-80, motor.advance(brake, -80, .05));
    }

    @Test void stalledMotorCannotBankMoreThanItsLeadLimit() {
        var motor = new BearingMotor();
        var servo = new BearingControl(true, 0, 160, 30);
        for (int i = 0; i < 100; i++) motor.advance(servo, 0, .05);
        assertEquals(75, motor.advance(servo, 0, .05));
        motor.release();
        assertEquals(9, motor.advance(servo, 0, .05), 1e-10);
    }
}
