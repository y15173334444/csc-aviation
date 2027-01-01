package io.github.y15173334444.csc_aviation.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RotorDriveTest {
    private static final RotorControl FULL = new RotorControl(1, 1, 20, 5, -512, 0, RotorControl.Mode.RPM, false);
    private final RotorDrive drive = new RotorDrive();

    @Test void inputIsPowerOnly() {
        drive.accept(FULL);
        assertEquals(-512, drive.actualRpm(true, 16, false));
        assertEquals(-512, drive.actualRpm(true, -256, false));
        assertEquals(0, drive.actualRpm(false, 16, false));
        assertEquals(0, drive.actualRpm(true, 0, false));
        assertEquals(0, drive.actualRpm(true, Float.NaN, false));
        assertEquals(0, drive.actualRpm(true, 16, true));
    }

    @Test void stressFollowsDemandAndIsIndependentOfSupply() {
        for (float input : new float[] { -256, -4, 1, 3.5f, 128, 256 }) {
            assertEquals(14.24, RotorDrive.stressPerInput(input, -512) * Math.abs(input), 1e-5);
            assertEquals(6, RotorDrive.stressPerInput(input, 100) * Math.abs(input), 1e-5);
            assertEquals(4, RotorDrive.stressPerInput(input, 0) * Math.abs(input), 1e-5);
        }
        assertTrue(Float.isFinite(RotorDrive.stressPerInput(0, Float.POSITIVE_INFINITY)));
    }

    @Test void emptyEvaluationClearsPreviousCommand() {
        drive.beginEvaluation();
        assertTrue(drive.accept(FULL));
        drive.finishEvaluation();
        assertSame(FULL, drive.control());
        drive.beginEvaluation();
        drive.finishEvaluation();
        assertSame(RotorControl.IDLE, drive.control());
        assertEquals(0f, drive.actualRpm(true, 16, false));
    }

    @Test void invalidCommandCannotKeepOldSpeed() {
        assertTrue(drive.accept(FULL));
        drive.beginEvaluation();
        assertFalse(drive.accept(null));
        drive.finishEvaluation();
        assertSame(RotorControl.IDLE, drive.control());
    }

    @Test void stopClearsDemandAndAllowsRestart() {
        drive.accept(FULL);
        drive.reset();
        assertSame(RotorControl.IDLE, drive.control());
        assertEquals(RotorDrive.BASE_STRESS, drive.stress(16) * 16);
        drive.beginEvaluation();
        assertTrue(drive.accept(FULL));
        drive.finishEvaluation();
        assertEquals(-512, drive.actualRpm(true, 16, false));
    }

    @Test void diagonalStaysWithinTiltEnvelope() {
        assertEquals(25, FULL.pitchAt(Math.PI / 4), 1e-5);
        assertEquals(-15, FULL.pitchAt(5 * Math.PI / 4), 1e-5);
        assertEquals(5, FULL.pitchAt(Double.NaN));
        assertEquals(0, CyclicPitchMath.rpmFromThrottle(Float.NEGATIVE_INFINITY));
    }
}
