package io.github.y15173334444.csc_aviation.rotor;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RotorDriveTest {
    private static final RotorControl FULL = new RotorControl(1, 1, 20, 5, -512, 0, RotorControl.Mode.RPM, false);
    private static final BlockPos A = new BlockPos(4, 5, 6);
    private static final BlockPos B = A.above();
    private final RotorDrive drive = new RotorDrive();

    @Test void inputIsPowerOnly() {
        drive.accept(FULL, null, 1);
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

    @Test void localTakesPriorityRegardlessOfEvaluationOrder() {
        assertTrue(drive.accept(RotorControl.IDLE, A, 40));
        drive.beginEvaluation();
        assertTrue(drive.accept(FULL, null, 40));
        drive.finishEvaluation();
        assertFalse(drive.accept(RotorControl.IDLE, A, 40));
        drive.stopRemote();
        assertSame(FULL, drive.control());
        drive.beginEvaluation();
        drive.finishEvaluation();
        assertSame(RotorControl.IDLE, drive.control());
        assertTrue(drive.accept(FULL, B, 41));
    }

    @Test void remoteOwnershipExpiresAndCannotBeStolenMidTick() {
        assertTrue(drive.accept(FULL, A, 10));
        drive.stopLocal();
        assertFalse(drive.accept(RotorControl.IDLE, B, 11));
        assertSame(FULL, drive.control());
        drive.expire(12);
        assertSame(RotorControl.IDLE, drive.control());
        assertTrue(drive.accept(FULL, B, 12));
        drive.expire(9);
        assertSame(RotorControl.IDLE, drive.control());
    }

    @Test void stopResetsOnlyItsOwnSource() {
        drive.accept(FULL, A, 10);
        drive.stopRemote();
        assertSame(RotorControl.IDLE, drive.control());
        drive.accept(FULL, null, 11);
        drive.stopLocal();
        assertSame(RotorControl.IDLE, drive.control());
    }

    @Test void diagonalStaysWithinTiltEnvelope() {
        assertEquals(25, FULL.pitchAt(Math.PI / 4), 1e-5);
        assertEquals(-15, FULL.pitchAt(5 * Math.PI / 4), 1e-5);
        assertEquals(5, FULL.pitchAt(Double.NaN));
        assertEquals(0, CyclicPitchMath.rpmFromThrottle(Float.NEGATIVE_INFINITY));
    }
}
