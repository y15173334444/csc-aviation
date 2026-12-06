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
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * 自定义节点「周期变距」（{@code csc_aviation:cyclic_pitch}）：四部分合一——
 * A 周期变距俯仰（x/y/s）、B 基础攻角（a）、C RPM/油门双输入（rpm/throttle/mode）、
 * D 旋转方向（reverse）。每个控件绑定对应输入引脚；引脚有连线时服务端读引脚、控件
 * 在客户端转只读反馈（未接入 = 手动可调，接入 = 只读反馈）。
 *
 * <p>求值（服务端主线程、同 tick 双向）：决议目标旋翼核心（{@code pos} 留空 = 宿主自己；
 * 填 {@code "x y z"} = 远程直连；畸形文本 fail-closed 输出 0），把控制量写进核心，
 * 输出「实际目标转速 / 首叶攻角」供图内闭环。</p>
 *
 * <p>The custom node "cyclic pitch" ({@code csc_aviation:cyclic_pitch}): four parts in
 * one — A cyclic pitch (x/y/s), B collective (a), C the dual RPM/throttle input
 * (rpm/throttle/mode), D the rotation direction (reverse). Every control binds its input
 * pin; once the pin is connected the server reads the pin and the client widget turns
 * read-only feedback (unconnected = manual, connected = read-only). Evaluation is
 * server-main-thread and same-tick both ways: resolve the target hub (blank {@code pos} =
 * the host itself; {@code "x y z"} = remote-direct; malformed text fails closed to 0),
 * write the control, and output "applied target RPM / first-blade pitch" for in-graph
 * feedback.</p>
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

    /** 输入引脚序位（A–C）。/ input-pin ordinals (A–C). */
    public static final int PIN_X = 0;
    public static final int PIN_Y = 1;
    public static final int PIN_S = 2;
    public static final int PIN_A = 3;
    public static final int PIN_RPM = 4;
    public static final int PIN_THROTTLE = 5;

    private CyclicPitchNodes() {}

    /** 节点 schema：6 入（x/y/s/a/rpm/throttle）、2 出（rpm/pitch）、8 参数
     *  （6 个手控值 + 模式 + 反向）、1 个二维面板 + 5 个组件。
     *  The schema: 6 inputs (x/y/s/a/rpm/throttle), 2 outputs (rpm/pitch), 8 params
     *  (6 manual values + mode + reverse), one 2-D pad and five widgets.
     *  @return schema / the schema */
    public static CustomNodeType schema() {
        return new CustomNodeType(NODE_ID, "周期变距 / Cyclic Pitch",
            List.of("x", "y", "s", "a", "rpm", "throttle"),
            List.of("rpm", "pitch"),
            List.of(
                number("x", false),
                number("y", false),
                number("s", false),
                number("a", false),
                number("rpm", false),
                number("throttle", false),
                new CustomNodeType.CustomParam("rpmMode",
                    CustomNodeType.CustomParam.ParamKind.BOOL),
                new CustomNodeType.CustomParam("reverse",
                    CustomNodeType.CustomParam.ParamKind.BOOL)),
            new CustomNodeUi(CustomNodeUi.NONE.body(),
                List.of(
                    CustomWidget.slider("s", 0f, 90f, 1f, PIN_S),
                    CustomWidget.slider("a", -90f, 90f, 1f, PIN_A),
                    CustomWidget.slider("rpm", -512f, 512f, 1f, PIN_RPM),
                    CustomWidget.slider("throttle", -1f, 1f, 0.01f, PIN_THROTTLE)),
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
            BlockPos target = NodeInputs.resolveTarget(ctx.textParam("pos"), ctx.hostPos());
            if (level == null || target == null) return CustomNodeResult.done(0f, 0f);
            if (!(level.getBlockEntity(target) instanceof CyclicRotorBlockEntity hub)) {
                if (ctx.tick() % 100 == 0)
                    org.slf4j.LoggerFactory.getLogger("csc_aviation").warn(
                        "[aviation] node target {} is not a rotor hub (host {})", target, ctx.hostPos());
                return CustomNodeResult.done(0f, 0f);
            }

            RotorControl control = new RotorControl(
                value(ctx, PIN_X, "x"),
                value(ctx, PIN_Y, "y"),
                value(ctx, PIN_S, "s"),
                value(ctx, PIN_A, "a"),
                value(ctx, PIN_RPM, "rpm"),
                value(ctx, PIN_THROTTLE, "throttle"),
                resolveMode(ctx),
                ctx.boolParam("reverse"));
            hub.applyControl(control);
            return CustomNodeResult.done(hub.targetRpm(), hub.representativePitch());
        };
    }

    /** 双输入模式：只接 rpm → RPM 档；只接 throttle → 油门档；两路都接（或都不接）看
     *  编辑区的「RPM 模式」开关。这样单路接线的直觉用法不必再手动切档。
     *  Dual-input mode: rpm wired only → RPM; throttle wired only → throttle; both (or
     *  neither) wired → the edit area's "RPM mode" switch. A single wired input needs no
     *  manual mode flip.
     *  @param ctx 求值上下文 / the evaluation context
     *  @return 模式 / the mode */
    private static RotorControl.Mode resolveMode(CustomNodeContext ctx) {
        boolean rpm = ctx.inputConnected(PIN_RPM);
        boolean throttle = ctx.inputConnected(PIN_THROTTLE);
        if (rpm && !throttle) return RotorControl.Mode.RPM;
        if (throttle && !rpm) return RotorControl.Mode.THROTTLE;
        return ctx.boolParam("rpmMode") ? RotorControl.Mode.RPM : RotorControl.Mode.THROTTLE;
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
            if (pin < inputs.length) return inputs[pin];
        }
        return ctx.numberParam(key);
    }
}
