package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.create_schematic_compute.api.CustomNodeContext;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType.CustomParam.ParamKind;
import io.github.y15173334444.create_schematic_compute.api.CustomWidget;
import io.github.y15173334444.csc_aviation.bearing.BearingControl;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BearingNodesTest {
    @Test void stablePinsAndManualDefaults() {
        var spec = BearingNodes.schema();
        assertEquals("csc_aviation:physics_bearing", spec.id());
        assertEquals(List.of("mode", "rpm", "angle", "limit"), spec.inputLabels());
        assertEquals(List.of("angle", "rpm", "arrived"), spec.outputLabels());
        assertEquals(5, spec.paramCount());
        assertEquals("pos", spec.params().get(4).key());
        assertEquals(ParamKind.TEXT, spec.params().get(4).kind());
        assertEquals(List.of(CustomWidget.cycler("mode", 2, 0),
            CustomWidget.slider("rpm", -512, 512, 1, 1),
            CustomWidget.slider("angle", -180, 180, 1, 2),
            CustomWidget.slider("limit", 0, 512, 1, 3)), spec.ui().widgets());
        for (int pin = 0; pin < spec.inputs(); pin++) {
            var param = spec.params().get(pin);
            assertEquals(spec.inputLabels().get(pin), param.key());
            assertEquals(ParamKind.NUMBER, param.kind());
            assertFalse(param.fieldRow());
            assertEquals(pin == BearingNodes.PIN_LIMIT ? 30f : 0f, param.defaultNumber());
        }
    }

    @Test void eachWireOverridesOnlyItsOwnManualControl() {
        assertEquals(new BearingControl(true, -128, 45, 30),
            BearingNodes.control(new Inputs(new float[4], 0)));
        assertEquals(new BearingControl(false, -128, 45, 0),
            BearingNodes.control(new Inputs(new float[4], 0b1001)));
        assertEquals(new BearingControl(true, 512, -90, 30),
            BearingNodes.control(new Inputs(new float[] { 0, 800, -90, 0 }, 0b0110)));
        assertEquals(new BearingControl(true, 0, 0, 0),
            BearingNodes.control(new Inputs(new float[] { 15 }, 0b1111)));
    }

    @Test void modeUsesTheHostThresholdAndInvalidSignalsCannotEnableServo() {
        for (float off : new float[] { -1, 0, .5f, Float.NaN, Float.POSITIVE_INFINITY })
            assertFalse(BearingNodes.control(new Inputs(new float[] { off }, 1)).servo());
        assertTrue(BearingNodes.control(new Inputs(new float[] { .51f }, 1)).servo());
    }

    @Test void missingWorldReturnsThreeZeroOutputs() {
        var result = BearingNodes.behavior().evaluate(new Inputs(new float[4], 0));
        assertArrayEquals(new float[3], result.outputs());
    }

    // 四位掩码分别表示 mode、rpm、angle 和 limit 是否接线。
    // One bit per connected input, starting with mode and ending with limit.
    private record Inputs(float[] inputs, int mask) implements CustomNodeContext {
        @Override public boolean inputConnected(int index) { return (mask & (1 << index)) != 0; }
        @Override public float numberParam(String key) {
            return switch (key) {
                case "mode" -> 1;
                case "rpm" -> -128;
                case "angle" -> 45;
                case "limit" -> 30;
                default -> throw new AssertionError(key);
            };
        }
        @Override public String textParam(String key) { return ""; }
        @Override public boolean boolParam(String key) { throw new AssertionError(key); }
        @Override public ItemStack itemParam(String key) { return null; }
        @Override public CompoundTag state() { return new CompoundTag(); }
        @Override public boolean sliceExpired() { return false; }
        @Override public ServerLevel level() { return null; }
        @Override public BlockPos hostPos() { return null; }
        @Override public long tick() { return 0; }
    }
}
