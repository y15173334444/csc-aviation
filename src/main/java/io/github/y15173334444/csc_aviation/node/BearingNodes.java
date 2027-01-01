package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeBehavior;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeContext;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeResult;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeUi;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.create_schematic_compute.api.HostGraphType;
import io.github.y15173334444.create_schematic_compute.api.NodeBodySpec;
import io.github.y15173334444.csc_aviation.bearing.BearingControl;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/** 物理轴承本机图的转速与舵机控制节点。
 *  Speed and servo control for the bearing's own graph. */
public final class BearingNodes {
    public static final String NODE_ID = "csc_aviation:physics_bearing";
    public static final String HOST_KEY = "csc_aviation:physics_bearing";
    public static final HostGraphType HOST_SPEC = HostGraphType.of(
            HOST_KEY, CyclicPitchNodes.HOST_SPEC.admission(), HostGraphType.EvalVariant.BASIC)
        .withLightRecompile()
        .withStopSlot(HostGraphType.StopSlot.AFTER_GRAPH_CHECK);

    public static final int PIN_MODE = 0;
    public static final int PIN_RPM = 1;
    public static final int PIN_ANGLE = 2;
    public static final int PIN_LIMIT = 3;
    private static final List<String> INPUTS = List.of("mode", "rpm", "angle", "limit");

    // 公共注册和客户端课程必须使用同一个不可变声明。
    // Common registration and the client lesson share the same immutable schema.
    private static final CustomNodeType SCHEMA = createSchema();

    private BearingNodes() {}

    public static CustomNodeType schema() {
        return SCHEMA;
    }

    private static CustomNodeType createSchema() {
        float max = BearingControl.MAX_RPM;
        return new CustomNodeType(NODE_ID, "物理轴承 / Physics Bearing",
            INPUTS, List.of("angle", "rpm", "arrived"),
            List.of(new CustomParam("mode", ParamKind.NUMBER, false),
                new CustomParam("rpm", ParamKind.NUMBER, false),
                new CustomParam("angle", ParamKind.NUMBER, false),
                new CustomParam("limit", ParamKind.NUMBER, false, BearingControl.DEFAULT_LIMIT)),
            // 120 像素滑轨可精确选中零位、±90°、±128 RPM 和默认限速 30 RPM。
            // A 120-pixel track lands on neutral, ±90°, ±128 RPM and the 30 RPM default.
            new CustomNodeUi(new NodeBodySpec(80, 0), List.of(
                CustomWidget.cycler("mode", 2, PIN_MODE),
                CustomWidget.slider("rpm", -max, max, 1, PIN_RPM),
                CustomWidget.slider("angle", -180, 180, 1, PIN_ANGLE),
                CustomWidget.slider("limit", 0, max, 1, PIN_LIMIT))));
    }

    public static CustomNodeBehavior behavior() {
        return ctx -> {
            ServerLevel level = ctx.level();
            BlockPos host = ctx.hostPos();
            if (level == null || host == null || !level.hasChunkAt(host)
                || !(level.getBlockEntity(host) instanceof PhysicsBearingBlockEntity bearing)
                || !bearing.applyControl(control(ctx)))
                return CustomNodeResult.done(0f, 0f, 0f);
            return CustomNodeResult.done(bearing.actualAngle(), bearing.actualRpm(), bearing.arrived() ? 1f : 0f);
        };
    }

    static BearingControl control(CustomNodeContext ctx) {
        float[] inputs = ctx.inputs();
        float mode = value(ctx, inputs, PIN_MODE);
        return new BearingControl(Float.isFinite(mode) && mode > .5f,
            value(ctx, inputs, PIN_RPM), value(ctx, inputs, PIN_ANGLE), value(ctx, inputs, PIN_LIMIT));
    }

    // 是否接线按图判定，零信号和断线含义不同。 / A wired zero must override the manual setting.
    private static float value(CustomNodeContext ctx, float[] inputs, int pin) {
        if (!ctx.inputConnected(pin)) return ctx.numberParam(INPUTS.get(pin));
        return inputs != null && pin < inputs.length ? inputs[pin] : 0f;
    }
}
