package io.github.y15173334444.csc_aviation.bearing;

/**
 * 轴承只接收本机图在服务端求值时发出的指令。
 * The bearing is driven by its own graph on the server.
 */
public final class BearingDrive {
    private BearingControl control;
    private boolean commandWritten;

    public void beginEvaluation() { commandWritten = false; }

    /** 空图或移除节点后，清除上一轮指令。 / Clear the previous command if its node no longer runs. */
    public void finishEvaluation() {
        if (!commandWritten) reset();
    }

    public boolean accept(BearingControl next) {
        if (next == null) return false;
        control = next;
        commandWritten = true;
        return true;
    }

    public void reset() {
        control = null;
        commandWritten = false;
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
