package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CoaxialRotorBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.block.RotorMount;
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
 * 自定义节点「周期变距」（{@code csc_aviation:cyclic_pitch}）：四部分合一——
 * A 周期变距俯仰（x/y/s）、B 基础攻角（a）、C RPM/油门双输入（drive + rpmMode）、
 * D 旋转方向（reverse）。每个控件绑定对应输入引脚；引脚有连线时服务端读引脚、控件
 * 在客户端转只读反馈（未接入 = 手动可调，接入 = 只读反馈）。
 *
 * <p>求值（服务端主线程、同 tick 双向）：决议目标旋翼核心（{@code pos} 留空 = 宿主自己；
 * 填 {@code "x y z"} = 远程直连；畸形文本 fail-closed 输出 0），把控制量写进核心，
 * 输出「实际目标转速 / 首叶攻角」供图内闭环。</p>
 *
 * <p>The custom node "cyclic pitch" ({@code csc_aviation:cyclic_pitch}): four parts in
 * one — A cyclic pitch (x/y/s), B collective (a), C the dual RPM/throttle input
 * (drive + rpmMode), D the rotation direction (reverse). Every control binds its input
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

    private CyclicPitchNodes() {}

    /** 在原有引脚及参数之后追加共轴差动。旧图的目标坐标和手动值保持原序号。
     *  Append coaxial yaw inputs and parameters without shifting old addresses or manual values.
     *  @return schema / the schema */
    public static CustomNodeType schema() {
        return new CustomNodeType(NODE_ID, "周期变距 / Cyclic Pitch",
            List.of("x", "y", "s", "a", "drive", "yawRpm", "yawPitch"),
            List.of("rpm", "pitch"),
            List.of(
                number("x", false),
                number("y", false),
                cyclicAmplitude(),
                number("a", false),
                number("rpm", false),
                number("throttle", false),
                new CustomNodeType.CustomParam("rpmMode",
                    CustomNodeType.CustomParam.ParamKind.BOOL),
                new CustomNodeType.CustomParam("reverse",
                    CustomNodeType.CustomParam.ParamKind.BOOL),
                new CustomNodeType.CustomParam("pos", CustomNodeType.CustomParam.ParamKind.TEXT),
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

    // 只在新建时初始化。旧版 CSC 的数值参数初始值固定为零，不能在求值时覆盖用户的零。
    // Seed new nodes only. Older CSC builds start at zero, which is also a valid user setting.
    private static CustomNodeType.CustomParam cyclicAmplitude() {
        try {
            return new CustomNodeType.CustomParam("s", CustomNodeType.CustomParam.ParamKind.NUMBER, false, 10f);
        } catch (NoSuchMethodError olderHost) {
            return number("s", false);
        }
    }

    /** 求值行为。/ the evaluation behavior.
     *  @return behavior / the behavior */
    public static CustomNodeBehavior behavior() {
        return ctx -> {
            ServerLevel level = ctx.level();
            BlockPos target = NodeInputs.resolveTarget(ctx.textParam("pos"), ctx.hostPos());
            // 只允许同一坐标系下的已加载目标，禁止节点帮远处区块加载。
            // Only loaded targets in the same coordinate frame, without forcing chunks.
            BlockPos from = ctx.hostPos();
            if (level == null || from == null || target == null || from.distSqr(target) > 64 * 64
                || level.isOutsideBuildHeight(target) || !level.hasChunkAt(target))
                return CustomNodeResult.done(0f, 0f);
            var sable = dev.ryanhcode.sable.companion.SableCompanion.INSTANCE;
            var state = level.getBlockState(target);
            if (state.is(Aviation.COAXIAL_ROTOR_TOP.get())) {
                // 横装时两格可能跨区块，校验后再读取动力端。
                // The casing can span a chunk boundary. Validate the input end before reading it.
                target = target.relative(RotorMount.outward(state).getOpposite());
                if (from.distSqr(target) > 64 * 64 || level.isOutsideBuildHeight(target) || !level.hasChunkAt(target)
                    || !CoaxialRotorBlock.matches(level.getBlockState(target), state))
                    return CustomNodeResult.done(0f, 0f);
            }
            if (sable.getContaining(level, from) != sable.getContaining(level, target)
                || !(level.getBlockEntity(target) instanceof CyclicRotorBlockEntity hub))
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
            if (!hub.applyControl(control, from)) return CustomNodeResult.done(0f, 0f);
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
