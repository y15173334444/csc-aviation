package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.rotor.RotorControl;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeBehavior;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeContext;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeResult;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomPad;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.HostAdmission;
import io.github.y15173334444.create_schematic_compute.api.HostCategory;
import io.github.y15173334444.create_schematic_compute.api.HostGraphType;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * 周期变距只控制承载当前图的核心。共轴两格共用动力端的图，接线覆盖对应的手动值。
 * Cyclic pitch controls the hub hosting this graph. Both coaxial halves use the drive end's
 * graph. A connected input overrides the corresponding manual control.
 */
public final class CyclicPitchNodes {

    /** 节点 id：持久化在图 NBT 里（cid），改名=断档，勿动。
     *  The node id: persisted in the graph NBT (cid) — renaming breaks saves, keep it. */
    public static final String NODE_ID = "csc_aviation:cyclic_pitch";

    /** 宿主键（自声明，命名空间 = 本模组 id）。/ The host key (self-declared, namespace
     *  = this mod's id). */
    public static final String HOST_KEY = "csc_aviation:cyclic_rotor";

    /** 旋翼核心自持图的声明面：L 档 + 停机检查在图检查后（与电推同款控制型宿主）。
     *  The self-graph declaration: the Light tier + the stop check after the graph check
     *  (the control-host shape the electric push uses). */
    public static final HostGraphType HOST_SPEC = HostGraphType.of(
            HOST_KEY,
            HostAdmission.of(HostCategory.VALUES, HostCategory.MATH_BASIC, HostCategory.MATH_ADVANCED,
                HostCategory.TRIG, HostCategory.LOGIC, HostCategory.CONTROL,
                HostCategory.CUSTOM, HostCategory.DEBUG),
            HostGraphType.EvalVariant.BASIC)
        .withLightRecompile()
        .withStopSlot(HostGraphType.StopSlot.AFTER_GRAPH_CHECK);

    /** 输入引脚序位（A–C）：油门/RPM 共用第 5 个引脚，模式在编辑区切换。
     *  Input-pin ordinals (A–C): throttle/RPM share the fifth pin; the mode switches in
     *  the edit area. */
    public static final int PIN_X = 0;
    public static final int PIN_Y = 1;
    public static final int PIN_S = 2;
    public static final int PIN_A = 3;
    public static final int PIN_DRIVE = 4;
    public static final int PIN_YAW_RPM = 5;
    public static final int PIN_YAW_PITCH = 6;

    // 公共注册和客户端课程必须使用同一个不可变声明。
    // Common registration and the client lesson share the same immutable schema.
    private static final CustomNodeType SCHEMA = createSchema();

    private CyclicPitchNodes() {}

    /** 单旋翼和共轴共用引脚顺序，单旋翼忽略两项差动。
     *  Both hubs share the same pins. Single rotors ignore the two yaw controls.
     *  @return schema / the schema */
    public static CustomNodeType schema() {
        return SCHEMA;
    }

    private static CustomNodeType createSchema() {
        return new CustomNodeType(NODE_ID, "周期变距 / Cyclic Pitch",
            List.of("x", "y", "s", "a", "drive", "yawRpm", "yawPitch"),
            List.of("rpm", "pitch"),
            List.of(
                number("x", false),
                number("y", false),
                new CustomNodeType.CustomParam("s", CustomNodeType.CustomParam.ParamKind.NUMBER, false, 10f),
                number("a", false),
                number("rpm", false),
                number("throttle", false),
                new CustomNodeType.CustomParam("rpmMode",
                    CustomNodeType.CustomParam.ParamKind.BOOL),
                new CustomNodeType.CustomParam("reverse",
                    CustomNodeType.CustomParam.ParamKind.BOOL),
                number("yawRpm", false),
                number("yawPitch", false)),
            // 为滚动条留出 10 像素后，滑轨跨度为 72 像素，零位和四分之一油门都能落在整数坐标。
            // A 180-pixel node with scrollbar gives a 72-pixel track with exact neutral and quarter-throttle positions.
            new CustomNodeUi(new NodeBodySpec(40, 0),
                List.of(
                    CustomWidget.slider("s", 0f, 90f, 1f, PIN_S),
                    CustomWidget.slider("a", -90f, 90f, 1f, PIN_A),
                    // 同一个引脚，两个手动域：模式开关决定读哪个；接入时两行都只读显示
                    // 线圈值（未选中的那行仅供参考）。
                    // One pin, two manual domains: the mode switch picks the one to use;
                    // while connected both rows show the wire value read-only (the inactive
                    // one is a reference).
                    CustomWidget.slider("rpm", -512f, 512f, 1f, PIN_DRIVE),
                    CustomWidget.slider("throttle", -1f, 1f, 0.01f, PIN_DRIVE),
                    CustomWidget.slider("yawRpm", -1f, 1f, 0.01f, PIN_YAW_RPM),
                    CustomWidget.slider("yawPitch", -1f, 1f, 0.01f, PIN_YAW_PITCH)),
                List.of(new CustomPad("x", "y", PIN_X, PIN_Y))));
    }

    private static CustomNodeType.CustomParam number(String key, boolean fieldRow) {
        return new CustomNodeType.CustomParam(key,
            CustomNodeType.CustomParam.ParamKind.NUMBER, fieldRow);
    }

    /** 求值行为。/ the evaluation behavior.
     *  @return behavior / the behavior */
    public static CustomNodeBehavior behavior() {
        return ctx -> {
            ServerLevel level = ctx.level();
            BlockPos host = ctx.hostPos();
            if (level == null || host == null || !level.hasChunkAt(host)
                || !(level.getBlockEntity(host) instanceof CyclicRotorBlockEntity hub))
                return CustomNodeResult.done(0f, 0f);

            boolean rpmMode = ctx.boolParam("rpmMode");
            float drive = value(ctx, PIN_DRIVE, rpmMode ? "rpm" : "throttle");
            RotorControl control = new RotorControl(
                value(ctx, PIN_X, "x"),
                value(ctx, PIN_Y, "y"),
                value(ctx, PIN_S, "s"),
                value(ctx, PIN_A, "a"),
                rpmMode ? drive : 0f,
                rpmMode ? 0f : drive,
                rpmMode ? RotorControl.Mode.RPM : RotorControl.Mode.THROTTLE,
                ctx.boolParam("reverse"),
                hub.isCoaxial() ? value(ctx, PIN_YAW_RPM, "yawRpm") : 0,
                hub.isCoaxial() ? value(ctx, PIN_YAW_PITCH, "yawPitch") : 0);
            if (!hub.applyControl(control)) return CustomNodeResult.done(0f, 0f);
            return CustomNodeResult.done(hub.actualRpm(), hub.representativePitch());
        };
    }

    /** 值分流：接入（引脚有连线）读引脚，未接入读手动参数。inset {@code pin < 0} = 纯参数
     *  （模式开关没有引脚）。/ Value routing: connected reads the pin, unconnected reads
     *  the manual param; {@code pin < 0} = param-only (the mode switch has no pin).
     *  @param ctx 求值上下文 / the evaluation context
     *  @param pin 输入引脚序位（-1 = 纯参数）/ the input-pin ordinal (-1 = param only)
     *  @param key 参数键 / the param key
     *  @return 生效值 / the effective value */
    private static float value(CustomNodeContext ctx, int pin, String key) {
        if (pin >= 0 && ctx.inputConnected(pin)) {
            float[] inputs = ctx.inputs();
            return inputs != null && pin < inputs.length ? inputs[pin] : 0f;
        }
        return ctx.numberParam(key);
    }
}
