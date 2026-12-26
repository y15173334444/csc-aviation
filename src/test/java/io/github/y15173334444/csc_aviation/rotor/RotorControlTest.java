package io.github.y15173334444.csc_aviation.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** {@link RotorControl} 的纯函数锚。Pure-function anchors for {@link RotorControl}. */
class RotorControlTest {

    private static final float EPS = 1e-4f;

    @Test
    void constructorClampsEveryPart() {
        var c = new RotorControl(4f, -4f, 200f, -300f, 900f, -9f, null, false);
        assertEquals(1f, c.x(), EPS);
        assertEquals(-1f, c.y(), EPS);
        assertEquals(90f, c.maxTiltDeg(), EPS);
        assertEquals(-90f, c.basePitchDeg(), EPS);
        assertEquals(512f, c.rpm(), EPS);
        assertEquals(-1f, c.throttle(), EPS);
        assertEquals(RotorControl.Mode.THROTTLE, c.mode());
    }

    @Test
    void throttleModeMapsToRpm() {
        var c = new RotorControl(0, 0, 0, 0, 400f, 0.5f, RotorControl.Mode.THROTTLE, false);
        assertEquals(256f, c.magnitudeRpm(), EPS);
        assertEquals(256f, c.targetRpm(), EPS);
    }

    @Test
    void rpmModeIgnoresThrottle() {
        var c = new RotorControl(0, 0, 0, 0, -300f, 1f, RotorControl.Mode.RPM, false);
        assertEquals(-300f, c.magnitudeRpm(), EPS);
        assertEquals(-300f, c.targetRpm(), EPS);
    }

    @Test
    void reverseNegatesTargetOnly() {
        var c = new RotorControl(0, 0, 0, 0, 300f, 0f, RotorControl.Mode.RPM, true);
        assertEquals(300f, c.magnitudeRpm(), EPS);
        assertEquals(-300f, c.targetRpm(), EPS);
    }

    @Test
    void idleIsSilent() {
        assertEquals(0f, RotorControl.IDLE.targetRpm(), EPS);
        assertEquals(0f, RotorControl.IDLE.maxTiltDeg(), EPS);
    }

    @Test
    void nonFiniteInputsFallToSafeValues() {
        var c = new RotorControl(Float.NaN, Float.NaN, Float.NaN, Float.NaN,
            Float.NaN, Float.NaN, RotorControl.Mode.RPM, false);
        assertEquals(0f, c.x(), EPS);
        assertEquals(0f, c.maxTiltDeg(), EPS);
        assertEquals(0f, c.targetRpm(), EPS);
    }

    @Test
    void asymmetricStickRateMatchesBladeMotionInBothDirections() {
        var c = new RotorControl(0.6f, -0.9f, 20, 35, 60, 0, RotorControl.Mode.RPM, false);
        for (int i = 0; i < 16; i++) {
            double phase = CyclicPitchMath.mountAzimuth(i, 16);
            double h = 0.005;
            double slope = Math.toRadians(c.pitchAt(phase + h) - c.pitchAt(phase - h)) / (2 * h);
            for (float rpm : new float[] {-60, 60})
                assertEquals(slope * rpm * Math.PI / 30, c.pitchRate(phase, rpm), 1e-4);
        }
        assertEquals(0, c.pitchRate(Double.NaN, 60));
    }

    @Test
    void pitchRateUsesActualDirectionAndStopsAtLimits() {
        var c = new RotorControl(1, 1, 30, 5, 512, 0, RotorControl.Mode.RPM, false);
        double expected = Math.toRadians(30 / Math.sqrt(2)) * 2 * Math.PI;
        assertEquals(expected, c.pitchRate(0, 60), EPS);
        assertEquals(-expected, c.pitchRate(0, -60), EPS);
        assertEquals(0, c.pitchRate(0, 0), EPS);
        var clipped = new RotorControl(1, 1, 30, 85, 60, 0, RotorControl.Mode.RPM, false);
        assertEquals(0, clipped.pitchRate(0, 60), EPS);
    }
}
