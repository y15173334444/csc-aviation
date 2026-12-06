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
    void cyclicComponentsPeakAlongTheirAxis() {
        // ψ=0：x 满量程贡献 +maxTilt；y 不贡献。
        assertEquals(30f, CyclicPitchMath.pitchDegrees(0f, 30f, 1f, 0f, 0.0), EPS);
        // ψ=π/2：y 满量程贡献 +maxTilt；x 不贡献。
        assertEquals(30f, CyclicPitchMath.pitchDegrees(0f, 30f, 0f, 1f, Math.PI / 2), EPS);
        // ψ=π：x 满量程贡献 −maxTilt。
        assertEquals(-30f, CyclicPitchMath.pitchDegrees(0f, 30f, 1f, 0f, Math.PI), EPS);
    }

    @Test
    void pitchClampsAtBothEnds() {
        assertEquals(90f, CyclicPitchMath.pitchDegrees(80f, 45f, 1f, 0f, 0.0), EPS);
        assertEquals(-90f, CyclicPitchMath.pitchDegrees(-80f, 45f, 1f, 0f, Math.PI), EPS);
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
    void mountAzimuthSpacesBasesEvenlyAndWraps() {
        assertEquals(0.0, CyclicPitchMath.mountAzimuth(0, 4), 1e-9);
        assertEquals(Math.PI / 2, CyclicPitchMath.mountAzimuth(1, 4), 1e-9);
        assertEquals(Math.PI, CyclicPitchMath.mountAzimuth(2, 4), 1e-9);
        // 负序号/越界按模收口。
        assertEquals(Math.PI / 2, CyclicPitchMath.mountAzimuth(-3, 4), 1e-9);
        assertFalse(CyclicPitchMath.mountAzimuth(0, 0) != 0.0);
    }
}
