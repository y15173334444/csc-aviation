package io.github.y15173334444.csc_aviation.bearing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BearingDriveTest {
    private static final BearingControl SPEED = new BearingControl(false, -256, 0, 30);
    private static final BearingControl SERVO = new BearingControl(true, 0, 45, 30);
    private final BearingDrive drive = new BearingDrive();

    @Test void poweredBrakesDifferFromAnUncontrolledJoint() {
        assertNull(drive.poweredControl(true, 16, false));
        for (var brake : new BearingControl[] {
            new BearingControl(false, 0, 60, 30), new BearingControl(true, 256, 60, 0)
        }) {
            assertTrue(drive.accept(brake));
            assertSame(brake, drive.poweredControl(true, 16, false));
            assertEquals(0f, drive.demandRpm());
            drive.reset();
            assertNull(drive.poweredControl(true, 16, false));
        }
    }

    @Test void powerLossAndOverloadReleaseTheJointButKeepDemand() {
        assertTrue(drive.accept(SERVO));
        assertSame(SERVO, drive.poweredControl(true, -1, false));
        assertNull(drive.poweredControl(false, 32, false));
        assertNull(drive.poweredControl(true, 0, false));
        assertNull(drive.poweredControl(true, Float.NaN, false));
        assertNull(drive.poweredControl(true, 32, true));
        assertEquals(30f, drive.demandRpm());
        assertSame(SERVO, drive.poweredControl(true, 256, false));
    }

    @Test void emptyEvaluationReleasesServoAndClearsDemand() {
        drive.beginEvaluation();
        assertTrue(drive.accept(SERVO));
        drive.finishEvaluation();
        assertSame(SERVO, drive.poweredControl(true, 16, false));
        drive.beginEvaluation();
        drive.finishEvaluation();
        assertNull(drive.poweredControl(true, 16, false));
        assertEquals(0f, drive.demandRpm());
    }

    @Test void stopReleasesSpeedControlUntilAFreshCommand() {
        assertTrue(drive.accept(SPEED));
        drive.reset();
        assertNull(drive.poweredControl(true, 16, false));
        assertEquals(0f, drive.demandRpm());
        drive.beginEvaluation();
        assertFalse(drive.accept(null));
        drive.finishEvaluation();
        assertNull(drive.poweredControl(true, 16, false));
        drive.beginEvaluation();
        assertTrue(drive.accept(SERVO));
        drive.finishEvaluation();
        assertSame(SERVO, drive.poweredControl(true, 16, false));
    }
}
