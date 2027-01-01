package io.github.y15173334444.csc_aviation.bearing;

import net.minecraft.core.BlockPos;

/**
 * 指令只在服务端存活。本机图优先，外部控制器必须每刻续写。
 * Transient server commands. The local graph takes priority and remote owners must refresh every tick.
 */
public final class BearingDrive {
    private BearingControl control;
    private BlockPos controller;
    private boolean localWritten;
    private long lastWrite;

    public void beginEvaluation() { localWritten = false; }

    public void finishEvaluation() {
        if (!localWritten) stopLocal();
    }

    public void stopLocal() {
        if (controller == null) reset();
    }

    public void stopRemote() {
        if (controller != null) reset();
    }

    public void expire(long now) {
        // 图在 tick 末尾求值，下一刻开始时上次指令仍有效。
        // Graphs run at tick end. The following tick starts with the last command.
        if (now < lastWrite || now - lastWrite > 1) reset();
    }

    /** 来源为空表示本机图。 / A null source denotes the local graph. */
    public boolean accept(BearingControl next, BlockPos source, long now) {
        if (next == null) return false;
        expire(now);
        if (source != null && control != null && !source.equals(controller)) return false;
        control = next;
        controller = source == null ? null : source.immutable();
        localWritten = source == null;
        lastWrite = now;
        return true;
    }

    public void reset() {
        control = null;
        controller = null;
        localWritten = false;
    }

    /** 无动力、失控时释放关节。有效的零转速指令仍需主动制动。
     *  Release an unpowered or uncommanded joint. An explicit zero speed still brakes it. */
    public BearingControl poweredControl(boolean inputConnected, float input, boolean overstressed) {
        return inputConnected && Float.isFinite(input) && input != 0 && !overstressed ? control : null;
    }

    public float demandRpm() {
        return control == null ? 0f : control.demandRpm();
    }
}
