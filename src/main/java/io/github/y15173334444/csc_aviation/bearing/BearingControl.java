package io.github.y15173334444.csc_aviation.bearing;

import io.github.y15173334444.csc_aviation.rotor.CyclicPitchMath;

/**
 * 轴承指令。面向输出端顺时针为正，角度用度，转速和舵机限速用 RPM。
 * Bearing command. Clockwise is positive when looking at the output face.
 * Angles are in degrees, speed and servo limit in RPM.
 */
public record BearingControl(boolean servo, float rpm, float angle, float limit) {
    public static final float MAX_RPM = CyclicPitchMath.MAX_RPM;
    public static final float DEFAULT_LIMIT = 30f;

    public BearingControl {
        rpm = CyclicPitchMath.clamp(rpm, -MAX_RPM, MAX_RPM);
        angle = CyclicPitchMath.clamp(angle, -180, 180);
        limit = CyclicPitchMath.clamp(limit, 0, MAX_RPM);
    }

    /** 取最短角差，恰好半圈时保留原差值方向。 / Keep the original sign on a half-turn tie. */
    public float error(float actualAngle) {
        return (float) BearingMotor.wrap((double) angle - actualAngle);
    }

    /** 经过目标点时仍在高速转动不算到位。 / Crossing the target at speed is not arrival. */
    public boolean arrived(float actualAngle, float actualRpm) {
        return servo && Math.abs(error(actualAngle)) <= 1f && Math.abs(actualRpm) <= 1f;
    }

    /** 按指令计应力，堵转及过载时保留需求。 / Keep the commanded demand through a stall. */
    public float demandRpm() {
        return servo ? limit : Math.abs(rpm);
    }
}
