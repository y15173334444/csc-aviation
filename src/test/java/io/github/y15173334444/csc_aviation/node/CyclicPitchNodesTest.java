package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import org.junit.jupiter.api.Test;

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
        assertEquals(6, spec.inputs());
        assertEquals(2, spec.outputs());
        assertEquals(1, spec.ui().padCount());
        assertEquals(4, spec.ui().widgetCount());
        assertEquals(8, spec.paramCount());
        assertNotNull(CyclicPitchNodes.behavior());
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
        assertEquals(4, sliders.size());
        assertEquals(CyclicPitchNodes.PIN_S, sliders.get(0).pin());
        assertEquals(CyclicPitchNodes.PIN_A, sliders.get(1).pin());
        assertEquals(CyclicPitchNodes.PIN_RPM, sliders.get(2).pin());
        assertEquals(CyclicPitchNodes.PIN_THROTTLE, sliders.get(3).pin());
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
