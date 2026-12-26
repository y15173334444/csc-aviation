package io.github.y15173334444.csc_aviation.rotor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link CyclicPitchMath} 的纯函数锚（无 Minecraft 依赖，headless 可跑）。
 *  Pure-function anchors for {@link CyclicPitchMath} (no Minecraft dependency, headless). */
class CyclicPitchMathTest {

    private static final float EPS = 1e-4f;

    @Test
    void mountSliderKeepsTheChosenEndpointAfterServerEcho() {
        for (int degrees = -180; degrees <= 180; degrees += 5) {
            float wire = CyclicPitchMath.mountAngleForPacket(degrees);
            double stored = CyclicPitchMath.normalizeRadians(wire);
            assertEquals((float) degrees, CyclicPitchMath.mountAngleForSlider(stored), 0f);
        }
        assertEquals(360f / 7f, CyclicPitchMath.mountAngleForSlider(2 * Math.PI / 7), EPS);
    }

    @Test
    void clampCollapsesNonFiniteInput() {
        assertEquals(0f, CyclicPitchMath.clamp(Float.NaN, 0f, 90f), EPS);
        assertEquals(0f, CyclicPitchMath.clamp(Float.POSITIVE_INFINITY, 0f, 90f), EPS);
        assertEquals(5f, CyclicPitchMath.clamp(5f, 0f, 90f), EPS);
        assertEquals(0f, CyclicPitchMath.clamp(-1f, 0f, 90f), EPS);
        assertEquals(90f, CyclicPitchMath.clamp(100f, 0f, 90f), EPS);
    }

    @Test
    void throttleMapsLinearlyToRpm() {
        assertEquals(0f, CyclicPitchMath.rpmFromThrottle(0f), EPS);
        assertEquals(512f, CyclicPitchMath.rpmFromThrottle(1f), EPS);
        assertEquals(-512f, CyclicPitchMath.rpmFromThrottle(-1f), EPS);
        assertEquals(512f, CyclicPitchMath.rpmFromThrottle(4f), EPS);
        assertEquals(-512f, CyclicPitchMath.rpmFromThrottle(-4f), EPS);
    }

    @Test
    void directionIsAppliedAsSign() {
        assertEquals(300f, CyclicPitchMath.signedRpm(-300f, 1), EPS);
        assertEquals(-300f, CyclicPitchMath.signedRpm(300f, -1), EPS);
        assertEquals(0f, CyclicPitchMath.signedRpm(300f, 0), EPS);
        assertEquals(512f, CyclicPitchMath.signedRpm(900f, 1), EPS);
    }

    @Test
    void zeroCyclicGivesEveryBaseTheBasePitch() {
        for (int i = 0; i < 4; i++) {
            double az = CyclicPitchMath.mountAzimuth(i, 4);
            assertEquals(12f, CyclicPitchMath.pitchDegrees(12f, 30f, 0f, 0f, az), EPS);
        }
    }

    @Test
    void forwardStickPeaksOnRightBladeAndRightStickPeaksAft() {
        float[] forward = { 30, 0, -30, 0 };
        float[] right = { 0, 30, 0, -30 };
        for (int i = 0; i < 4; i++) {
            double phase = CyclicPitchMath.mountAzimuth(i, 4);
            assertEquals(forward[i], CyclicPitchMath.pitchDegrees(0, 30, 0, 1, phase), EPS);
            assertEquals(right[i], CyclicPitchMath.pitchDegrees(0, 30, 1, 0, phase), EPS);
            assertEquals(35, CyclicPitchMath.pitchDegrees(35, 0, 1, 1, phase), EPS);
        }
    }

    @Test
    void pitchClampsAtBothEnds() {
        assertEquals(90f, CyclicPitchMath.pitchDegrees(80f, 45f, 0f, 1f, 0.0), EPS);
        assertEquals(-90f, CyclicPitchMath.pitchDegrees(-80f, 45f, 0f, 1f, Math.PI), EPS);
    }

    @Test
    void azimuthAdvancesWithRpmAndTime() {
        // 60 RPM = 每秒一整圈。
        assertEquals(Math.PI * 2, CyclicPitchMath.advanceAzimuth(0.0, 60f, 1.0), 1e-9);
        // 半秒半圈。
        assertEquals(Math.PI, CyclicPitchMath.advanceAzimuth(0.0, 60f, 0.5), 1e-9);
        // 负转速反向。
        assertEquals(-Math.PI, CyclicPitchMath.advanceAzimuth(0.0, -60f, 0.5), 1e-9);
        // 零/负 dt 不动。
        assertEquals(1.0, CyclicPitchMath.advanceAzimuth(1.0, 60f, 0.0), 1e-9);
        assertEquals(1.0, CyclicPitchMath.advanceAzimuth(1.0, 60f, -1.0), 1e-9);
    }

    @Test
    void normalizeKeepsAngleInsideOneTurn() {
        assertEquals(0.0, CyclicPitchMath.normalizeRadians(Math.PI * 2), 1e-9);
        assertEquals(Math.PI, CyclicPitchMath.normalizeRadians(3 * Math.PI), 1e-9);
        double n = CyclicPitchMath.normalizeRadians(-Math.PI / 2);
        assertTrue(n >= 0.0 && n < Math.PI * 2);
        assertEquals(Math.PI * 1.5, n, 1e-9);
        assertEquals(0.0, CyclicPitchMath.normalizeRadians(Double.NaN), 1e-9);
    }

    @Test
    void mountRadiusClearsHubAndAdjacentRootsAtEveryPitch() {
        double[] radii = {.9375, .9375, .9375, .9375, 1.1875, 1.4375, 1.6875, 1.9375};
        double gap = 1.0 / 16;
        for (int count = 1; count <= radii.length; ++count) {
            double radius = CyclicPitchMath.mountRadius(count);
            assertEquals(radii[count - 1], radius, "count " + count);
            double innerEdge = radius - 2.0 / 16;
            assertEquals(radius + 2.0 / 16, radius - CyclicPitchMath.PLATE_OFFSET + .5);
            assertTrue(innerEdge - Math.hypot(0.5, 0.5) >= gap);
            if (count == 1) continue;
            // 绕一圈检查首尾两片之间的夹角。 / Include the last-to-first pair across the wrap.
            for (int i = 0; i < count; i++) {
                double angle = CyclicPitchMath.normalizeRadians(CyclicPitchMath.mountAzimuth(i + 1, count)
                    - CyclicPitchMath.mountAzimuth(i, count));
                assertEquals(2 * Math.PI / count, angle, 1e-12);
                for (int pitch = -90; pitch <= 90; pitch++) {
                    double p = Math.toRadians(pitch);
                    double halfWidth = (Math.abs(Math.sin(p)) + Math.abs(Math.cos(p))) / 2;
                    double clearance = 2 * (innerEdge * Math.sin(angle / 2) - halfWidth * Math.cos(angle / 2));
                    assertTrue(clearance >= gap);
                }
            }
        }
    }

    @Test
    void mountAzimuthSpacesBasesEvenlyAndWraps() {
        assertEquals(0.0, CyclicPitchMath.mountAzimuth(0, 4), 1e-9);
        assertEquals(Math.PI / 2, CyclicPitchMath.mountAzimuth(1, 4), 1e-9);
        assertEquals(Math.PI, CyclicPitchMath.mountAzimuth(2, 4), 1e-9);
        // 负序号/越界按模收口。
        assertEquals(Math.PI / 2, CyclicPitchMath.mountAzimuth(-3, 4), 1e-9);
        assertFalse(CyclicPitchMath.mountAzimuth(0, 0) != 0.0);
    }
}
