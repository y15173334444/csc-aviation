package io.github.y15173334444.csc_aviation.rotor;

/**
 * 背面的输入轴提供动力，核心自身的图设定转速和桨距。
 * Power enters at the rear. The hub's graph sets speed and pitch.
 */
public final class RotorDrive {
    public static final float BASE_STRESS = 4f;
    public static final float STRESS_PER_RPM = 0.02f;
    private RotorControl control = RotorControl.IDLE;
    private RotorControl upper = RotorControl.IDLE;
    private final boolean coaxial;
    private boolean commandWritten;

    public RotorDrive() { this(false); }

    public RotorDrive(boolean coaxial) { this.coaxial = coaxial; }

    public RotorControl control() { return control; }

    public RotorControl control(int layer) {
        if (layer == 0) return control;
        if (layer == 1 && coaxial) return upper;
        throw new IndexOutOfBoundsException(layer);
    }

    public void beginEvaluation() { commandWritten = false; }

    /** 空图或移除节点后，清除上一轮指令。 / Clear the previous command if its node no longer runs. */
    public void finishEvaluation() {
        if (!commandWritten) reset();
    }

    public boolean accept(RotorControl next) {
        if (next == null) return false;
        commandWritten = true;
        // 每次指令只混合一次，物理子步共享结果。 / Mix once per command, shared across physics steps.
        control = coaxial ? next.forDisk(false) : next;
        if (coaxial) upper = next.forDisk(true);
        return true;
    }

    public void reset() {
        control = RotorControl.IDLE;
        upper = RotorControl.IDLE;
        commandWritten = false;
    }

    public float actualRpm(boolean inputConnected, float input, boolean overstressed) {
        return actualRpm(0, inputConnected, input, overstressed);
    }

    public float actualRpm(int layer, boolean inputConnected, float input, boolean overstressed) {
        return inputConnected && !overstressed && Float.isFinite(input) && input != 0f
            ? control(layer).targetRpm() : 0f;
    }

    /** 按限速后的两层实际需求计价。 / Price both disks after applying their individual RPM caps. */
    public float stress(float input) {
        return stressPerInput(input, control.targetRpm())
            + (coaxial ? stressPerInput(input, upper.targetRpm()) : 0);
    }

    /** Create 会再乘理论输入转速，过载时也保留负载。 / Keep the demand while stalled. */
    public static float stressPerInput(float theoretical, float demandRpm) {
        float demand = BASE_STRESS + STRESS_PER_RPM * Math.abs(
            CyclicPitchMath.clamp(demandRpm, -CyclicPitchMath.MAX_RPM, CyclicPitchMath.MAX_RPM));
        float speed = Math.abs(theoretical);
        if (!Float.isFinite(speed) || speed == 0f) return demand;
        return Math.min(Float.MAX_VALUE, demand / speed);
    }
}
