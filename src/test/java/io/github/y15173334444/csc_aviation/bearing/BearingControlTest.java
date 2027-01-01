package io.github.y15173334444.csc_aviation.bearing;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BearingControlTest {
    @Test void commandRangesAndNonFiniteSignals() {
        var upper = new BearingControl(true, 900, 181, 777);
        var lower = new BearingControl(false, -900, -181, -30);
        assertEquals(new BearingControl(true, 512, 180, 512), upper);
        assertEquals(new BearingControl(false, -512, -180, 0), lower);
        for (float bad : new float[] { Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY })
            assertEquals(new BearingControl(true, 0, 0, 0), new BearingControl(true, bad, bad, bad));
    }

    @Test void shortestPathWrapsAtTheSeamAndKeepsHalfTurnDirection() {
        assertEquals(2f, new BearingControl(true, 0, -179, 30).error(179));
        assertEquals(-2f, new BearingControl(true, 0, 179, 30).error(-179));
        assertEquals(180f, new BearingControl(true, 0, 180, 30).error(0));
        assertEquals(-180f, new BearingControl(true, 0, -180, 30).error(0));
        assertTrue(new BearingControl(true, 0, -180, 30).arrived(180, 0));
    }

    @Test void arrivalNeedsServoAndBothMeasuredTolerances() {
        var servo = new BearingControl(true, 512, 90, 30);
        assertTrue(servo.arrived(89, -1));
        assertTrue(servo.arrived(91, 1));
        assertFalse(servo.arrived(88.99f, 0));
        assertFalse(servo.arrived(90, -1.01f));
        assertFalse(servo.arrived(Float.NaN, 0));
        assertFalse(servo.arrived(90, Float.NaN));
        assertFalse(new BearingControl(false, 0, 90, 30).arrived(90, 0));
    }

    @Test void onlyTheActiveModeContributesToDemand() {
        assertEquals(120f, new BearingControl(false, -120, 90, 30).demandRpm());
        assertEquals(30f, new BearingControl(true, -120, 90, 30).demandRpm());
        assertEquals(0f, new BearingControl(true, 512, 90, 0).demandRpm());
    }
}
