package io.github.y15173334444.csc_aviation.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        assertEquals(-1f, c.x(), EPS); // clamp(NaN) → lo
        assertEquals(0f, c.maxTiltDeg(), EPS);
        assertTrue(Float.isFinite(c.targetRpm()));
    }
}
