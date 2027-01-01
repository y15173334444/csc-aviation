package io.github.y15173334444.csc_aviation.bearing;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BearingDriveTest {
    private static final BlockPos A = new BlockPos(3, 4, 5);
    private static final BlockPos B = A.above();
    private static final BearingControl SPEED = new BearingControl(false, -256, 0, 30);
    private static final BearingControl SERVO = new BearingControl(true, 0, 45, 30);
    private final BearingDrive drive = new BearingDrive();

    @Test void poweredBrakesDifferFromAnUncontrolledJoint() {
        assertNull(drive.poweredControl(true, 16, false));
        for (var brake : new BearingControl[] {
            new BearingControl(false, 0, 60, 30), new BearingControl(true, 256, 60, 0)
        }) {
            assertTrue(drive.accept(brake, null, 5));
            assertSame(brake, drive.poweredControl(true, 16, false));
            assertEquals(0f, drive.demandRpm());
            drive.stopLocal();
            assertNull(drive.poweredControl(true, 16, false));
        }
    }

    @Test void powerLossAndOverloadReleaseTheJointButKeepDemand() {
        assertTrue(drive.accept(SERVO, A, 4));
        assertSame(SERVO, drive.poweredControl(true, -1, false));
        assertNull(drive.poweredControl(false, 32, false));
        assertNull(drive.poweredControl(true, 0, false));
        assertNull(drive.poweredControl(true, Float.NaN, false));
        assertNull(drive.poweredControl(true, 32, true));
        assertEquals(30f, drive.demandRpm());
        assertSame(SERVO, drive.poweredControl(true, 256, false));
    }

    @Test void localGraphHasPriorityInEitherEvaluationOrder() {
        assertTrue(drive.accept(SPEED, A, 10));
        drive.beginEvaluation();
        assertTrue(drive.accept(SERVO, null, 10));
        drive.finishEvaluation();
        assertFalse(drive.accept(SPEED, A, 10));
        drive.stopRemote();
        assertSame(SERVO, drive.poweredControl(true, 16, false));
        drive.beginEvaluation();
        drive.finishEvaluation();
        assertNull(drive.poweredControl(true, 16, false));
        assertTrue(drive.accept(SPEED, A, 11));
        drive.stopLocal();
        assertSame(SPEED, drive.poweredControl(true, 16, false));
        drive.stopRemote();
        assertNull(drive.poweredControl(true, 16, false));
    }

    @Test void remoteLeaseCanBeRenewedButNotStolen() {
        assertTrue(drive.accept(SPEED, A, 8));
        assertTrue(drive.accept(SERVO, A, 9));
        assertFalse(drive.accept(SPEED, B, 10));
        drive.expire(10);
        assertSame(SERVO, drive.poweredControl(true, 16, false));
        drive.expire(11);
        assertNull(drive.poweredControl(true, 16, false));
        assertEquals(0f, drive.demandRpm());
        assertTrue(drive.accept(SPEED, B, 11));
        drive.expire(7);
        assertNull(drive.poweredControl(true, 16, false));
    }
}
