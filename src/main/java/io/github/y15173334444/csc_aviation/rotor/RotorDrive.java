package io.github.y15173334444.csc_aviation.rotor;

import net.minecraft.core.BlockPos;

/**
 * 只有背面的输入轴提供动力。自持图优先于外部控制，远端失联自动停车。
 * Power enters at the rear. Local graph commands take priority and remote commands expire.
 */
public final class RotorDrive {
    public static final float BASE_STRESS = 4f;
    public static final float STRESS_PER_RPM = 0.02f;
    private RotorControl control = RotorControl.IDLE;
    private RotorControl upper = RotorControl.IDLE;
    private final boolean coaxial;
    private BlockPos controller;
    private long lastWrite;
    private boolean localWritten;

    public RotorDrive() { this(false); }

    public RotorDrive(boolean coaxial) { this.coaxial = coaxial; }

    public RotorControl control() { return control; }

    public RotorControl control(int layer) {
        if (layer == 0) return control;
        if (layer == 1 && coaxial) return upper;
        throw new IndexOutOfBoundsException(layer);
    }

    public void beginEvaluation() { localWritten = false; }

    /** 空图、移除节点、运行停止均撤销本机指令。 / Stop a local command when its node vanishes. */
    public void finishEvaluation() {
        if (!localWritten && controller == null) reset();
    }

    public void stopLocal() {
        if (controller == null) reset();
    }

    public void stopRemote() {
        if (controller != null) reset();
    }

    public void expire(long now) {
        // 允许前段 tick 和 Post 求值跨一拍。 / Allow one tick between prologue and Post evaluation.
        if (now < lastWrite || now - lastWrite > 1) reset();
    }

    /** null 来源表示核心自持图。 / A null source denotes the hub's own graph. */
    public boolean accept(RotorControl next, BlockPos source, long now) {
        if (next == null) return false;
        expire(now);
        if (source != null && (localWritten || (controller != null && !controller.equals(source))))
            return false;
        controller = source == null ? null : source.immutable();
        localWritten = source == null;
        // 每次指令只混合一次，物理子步共享结果。 / Mix once per command, shared across physics steps.
        control = coaxial ? next.forDisk(false) : next;
        if (coaxial) upper = next.forDisk(true);
        lastWrite = now;
        return true;
    }

    public void reset() {
        control = RotorControl.IDLE;
        upper = RotorControl.IDLE;
        controller = null;
        localWritten = false;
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
