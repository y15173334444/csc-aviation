package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 周期变距节点 schema 的构造期锚：四部分的引脚/控件、fieldRow 收编与接入绑定都在
 * {@link CustomNodeType} 的跨字段校验里一次成立（构造不抛 = 声明自洽）。
 * Construction-time anchors for the cyclic-pitch schema: the four parts' pins/widgets,
 * the fieldRow opt-out and the connected-pin bindings all hold at
 * {@link CustomNodeType}'s cross-field check (no throw = a self-consistent declaration).
 */
class CyclicPitchNodesTest {

    @Test
    void schemaDeclaresTheFourParts() {
        CustomNodeType spec = CyclicPitchNodes.schema();
        assertEquals(CyclicPitchNodes.NODE_ID, spec.id());
        assertEquals(7, spec.inputs());
        assertEquals(2, spec.outputs());
        assertEquals(1, spec.ui().padCount());
        assertEquals(6, spec.ui().widgetCount());
        assertEquals(10, spec.paramCount());
        assertTrue(spec.params().stream().noneMatch(p -> p.kind() == CustomNodeType.CustomParam.ParamKind.TEXT));
        assertEquals("yawRpm", spec.params().get(8).key());
        assertEquals("yawPitch", spec.params().get(9).key());
        assertNotNull(CyclicPitchNodes.behavior());
    }

    @Test
    void onlyCyclicAmplitudeHasANonZeroDefault() {
        var spec = CyclicPitchNodes.schema();
        assertEquals("s", spec.params().get(2).key());
        for (var param : spec.params())
            assertEquals(param.key().equals("s") ? 10f : 0f, param.defaultNumber(), param.key());
    }

    @Test
    void sliderKnobsRoundTripNeutralAndFlightSettings() throws ReflectiveOperationException {
        var spec = CyclicPitchNodes.schema();
        int width = 140 + spec.ui().body().extraWidth();
        assertEquals(180, width);
        int right = (int) geometry("contentRight", CustomNodeType.class, int.class).invoke(null, spec, width);
        int row = (int) geometry("rowWidth", int.class).invoke(null, right);
        int leftX = (int) geometry("sliderTrackX0", int.class, int.class).invoke(null, 4, row);
        int rightX = (int) geometry("sliderTrackX1", int.class, int.class).invoke(null, 4, row);
        assertEquals(72, rightX - leftX);
        var knob = geometry("sliderKnobX", CustomWidget.class, float.class, int.class, int.class);
        var click = geometry("sliderValueAt", CustomWidget.class, int.class, int.class, int.class);
        for (var slider : spec.ui().widgets()) {
            float preset = switch (slider.paramKey()) {
                case "s" -> 10f;
                case "a" -> 5f;
                case "throttle", "yawRpm" -> 0.25f;
                case "yawPitch" -> -0.5f;
                case "rpm" -> 128f;
                default -> throw new AssertionError(slider.paramKey());
            };
            for (float target : new float[] { 0f, preset }) {
                int x = (int) knob.invoke(null, slider, target, leftX, rightX);
                assertEquals(target, (float) click.invoke(null, slider, x, leftX, rightX), slider.paramKey());
            }
        }
    }

    // 仅测试时访问主模组的包内几何，绘制、点击与拖动使用同一套坐标。
    // Test the host's package-private geometry directly so the test shares the renderer and input math.
    private static Method geometry(String name, Class<?>... parameters) throws ReflectiveOperationException {
        Class<?> type = Class.forName("io.github.y15173334444.create_schematic_compute.client.editor.EditWidgetGeometry");
        Method method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    @Test
    void controlsBindTheirPins() {
        CustomNodeType spec = CyclicPitchNodes.schema();
        var pad = spec.ui().pads().get(0);
        assertEquals("x", pad.xParamKey());
        assertEquals("y", pad.yParamKey());
        assertEquals(CyclicPitchNodes.PIN_X, pad.xPin());
        assertEquals(CyclicPitchNodes.PIN_Y, pad.yPin());

        var sliders = spec.ui().widgets().stream()
            .filter(w -> w.kind() == CustomWidget.Kind.SLIDER).toList();
        assertEquals(6, sliders.size());
        assertEquals(CyclicPitchNodes.PIN_S, sliders.get(0).pin());
        assertEquals(CyclicPitchNodes.PIN_A, sliders.get(1).pin());
        // rpm 与 throttle 共用同一个 drive 引脚。
        assertEquals(CyclicPitchNodes.PIN_DRIVE, sliders.get(2).pin());
        assertEquals(CyclicPitchNodes.PIN_DRIVE, sliders.get(3).pin());
        assertEquals(CyclicPitchNodes.PIN_YAW_RPM, sliders.get(4).pin());
        assertEquals(CyclicPitchNodes.PIN_YAW_PITCH, sliders.get(5).pin());
        assertTrue(sliders.get(0).max() > sliders.get(0).min());
    }

    @Test
    void everyManualParamIsPresentedByAControl() {
        CustomNodeType spec = CyclicPitchNodes.schema();
        for (var param : spec.params()) {
            if (param.kind() != CustomNodeType.CustomParam.ParamKind.NUMBER) continue;
            // 所有 NUMBER 参数都由 pad/slider/cycler 呈现，不再渲染原始字段行。
            // Every NUMBER param is presented by a pad/slider/cycler — no raw field row.
            assertTrue(!param.fieldRow(), "param '" + param.key() + "' still renders a field row");
        }
    }
}
