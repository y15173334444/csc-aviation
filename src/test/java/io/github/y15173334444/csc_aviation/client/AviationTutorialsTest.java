package io.github.y15173334444.csc_aviation.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.y15173334444.create_schematic_compute.api.CustomNodeType;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.csc_aviation.bearing.BearingControl;
import io.github.y15173334444.csc_aviation.node.BearingNodes;
import io.github.y15173334444.csc_aviation.node.CyclicPitchNodes;
import io.github.y15173334444.csc_aviation.rotor.CyclicPitchMath;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** 按公开课程脚本核对手调、接线和双语目标值。 / Check controls, wiring and both locales through the public lesson API. */
class AviationTutorialsTest {
    @Test
    void rotorPanelShowsBothDriveModesAndPracticesOneStickAxis() {
        var panel = AviationTutorials.cyclicPitch().panel();
        var finalValues = checkPanel(panel, CyclicPitchNodes.schema());
        assertEquals(Map.of("rpmMode", 0f, "rpm", 128f, "reverse", 0f, "throttle", .25f, "a", 10f,
            "s", 15f, "x", 1f, "y", 1f, "yawRpm", .25f, "yawPitch", .5f), finalValues);
        checkGoal(panel.goals().getFirst(), "throttle", .25f, .03f);
        checkGoal(panel.goals().getLast(), "x", 1, .1f);
    }

    @Test
    void bearingPanelPracticesServoPositionWithoutChangingTheDefaultLimit() {
        var panel = AviationTutorials.physicsBearing().panel();
        var finalValues = checkPanel(panel, BearingNodes.schema());
        assertEquals(Map.of("rpm", 128f, "mode", 1f, "angle", 90f, "limit", 60f), finalValues);
        checkGoal(panel.goals().getFirst(), "mode", 1, 0);
        checkGoal(panel.goals().getLast(), "angle", 90, 3);
    }

    // 每个参数都要动到。演示沿用上一步的值，练习从默认值开始。
    // Cover every parameter. Demo values accumulate, while practice starts from defaults.
    private static Map<String, Float> checkPanel(Panel panel, CustomNodeType schema) {
        assertNotNull(panel);
        var values = new HashMap<String, Float>();
        for (var step : panel.demo()) {
            float previous = values.getOrDefault(step.key(), preset(schema, step.key()));
            assertNotEquals(previous, step.value(), step.key());
            values.put(step.key(), step.value());
        }
        assertEquals(schema.params().size(), values.size());
        assertEquals(2, panel.goals().size());
        for (var goal : panel.goals()) {
            assertTrue(Math.abs(preset(schema, goal.key()) - goal.value()) > goal.tolerance(), goal.key());
            assertTrue(panel.demo().stream().anyMatch(step ->
                step.key().equals(goal.key()) && step.value() == goal.value()), goal.key());
        }
        return values;
    }

    private static void checkGoal(Goal goal, String key, float value, float tolerance) {
        assertEquals(key, goal.key());
        assertEquals(value, goal.value(), key);
        assertEquals(tolerance, goal.tolerance(), key);
    }

    @Test
    void quarterThrottleAndCollectiveSetTheRotorTargets() throws IOException {
        var schema = CyclicPitchNodes.schema();
        assertSame(schema, CyclicPitchNodes.schema());
        var lesson = AviationTutorials.cyclicPitch();
        var expected = Map.of("float:4", .25f, "float:3", 10f);
        var scenes = checkPractice(lesson, schema, expected);
        checkFeedback(scenes, Map.of("float:4", 10f, "float:3", .25f), Feedback.RETRY);
        assertEquals("drive", schema.inputLabels().get(4));
        assertEquals("a", schema.inputLabels().get(3));
        assertEquals(0f, preset(schema, "rpmMode"));
        assertEquals(0f, preset(schema, "reverse"));
        assertEquals(128f, CyclicPitchMath.rpmFromThrottle(expected.get("float:4")));
        checkTranslations(lesson, scenes.get(expected), 128, 10);
    }

    @Test
    void servoUsesTheTargetAngleAndDefaultSpeedLimit() throws IOException {
        var schema = BearingNodes.schema();
        assertSame(schema, BearingNodes.schema());
        var lesson = AviationTutorials.physicsBearing();
        var expected = Map.of("float:0", 1f, "float:2", 90f);
        var scenes = checkPractice(lesson, schema, expected);
        // 90 也超过舵机阈值，但接反后目标只剩 1°。
        // A mode signal of 90 also selects servo, but swapped wires set the target to just 1°.
        checkFeedback(scenes, Map.of("float:0", 90f, "float:2", 90f), Feedback.ALTERNATE);
        checkFeedback(scenes, Map.of("float:0", 90f, "float:2", 1f), Feedback.RETRY);
        assertEquals("mode", schema.inputLabels().get(0));
        assertEquals("angle", schema.inputLabels().get(2));
        assertEquals(BearingControl.DEFAULT_LIMIT, preset(schema, "limit"));
        assertEquals(30f, BearingControl.DEFAULT_LIMIT);
        checkTranslations(lesson, scenes.get(expected), 90, 30);
    }

    private static float preset(CustomNodeType schema, String key) {
        return schema.params().stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow().defaultNumber();
    }

    private static Map<Map<String, Float>, Scene> checkPractice(NodeTutorial lesson, CustomNodeType schema,
                                                               Map<String, Float> expected) {
        assertTrue(lesson.initial().isEmpty());
        assertNotNull(lesson.practice());
        assertEquals(2, lesson.demo().size());
        var nodes = new HashMap<String, Node>();
        for (var node : lesson.nodes()) assertNull(nodes.put(node.key(), node), node.key());
        assertNotNull(nodes.get(lesson.target()), lesson.target());
        assertEquals(schema.id(), nodes.get(lesson.target()).typeId());
        var demo = lesson.demo().stream().map(Demo::wire).toList();
        assertEquals(expected, signals(lesson, nodes, demo));

        var states = new HashMap<Map<String, Float>, Scene>();
        for (var scene : lesson.scenes()) {
            var inputs = signals(lesson, nodes, scene.wires());
            assertNull(states.put(inputs, scene), inputs.toString());
        }
        checkFeedback(states, expected, Feedback.CORRECT);
        assertEquals(Set.copyOf(demo), Set.copyOf(states.get(expected).wires()));
        return states;
    }

    private static void checkFeedback(Map<Map<String, Float>, Scene> scenes, Map<String, Float> inputs,
                                      Feedback expected) {
        var scene = scenes.get(inputs);
        assertNotNull(scene, inputs.toString());
        assertEquals(expected, scene.feedback(), inputs.toString());
    }

    // 用实际常量和目标引脚比对整张接线图，忽略局部名称与接线顺序。
    // Compare the full wiring by constant value and input pin, independent of local names and wire order.
    private static Map<String, Float> signals(NodeTutorial lesson, Map<String, Node> nodes, List<Wire> wires) {
        var inputs = new HashMap<String, Float>();
        for (var wire : wires) {
            var source = nodes.get(wire.from().node());
            assertNotNull(source, wire.toString());
            assertEquals("const", source.typeId());
            assertEquals("float:0", wire.from().pinId());
            assertEquals(lesson.target(), wire.to().node());
            assertNull(inputs.put(wire.to().pinId(), source.value()), wire.toString());
        }
        return inputs;
    }

    private static void checkTranslations(NodeTutorial lesson, Scene answer, int... targets) throws IOException {
        for (String locale : List.of("zh_cn", "en_us")) {
            var lang = language(locale);
            var panel = lesson.panel();
            checkLine(lang, panel.open());
            for (var step : panel.demo()) checkLine(lang, step.line());
            checkLine(lang, panel.result());
            checkLine(lang, panel.invite());
            for (var goal : panel.goals()) {
                checkLine(lang, goal.task());
                text(lang, goal.retry());
            }
            checkLine(lang, panel.success());
            for (var line : lesson.intro()) checkLine(lang, line);
            for (var step : lesson.demo()) checkLine(lang, step.line());
            checkLine(lang, lesson.result());
            checkLine(lang, lesson.practice().invite());
            checkLine(lang, lesson.practice().task());
            text(lang, lesson.practice().invalid());
            text(lang, lesson.practice().occupied());
            for (var scene : lesson.scenes()) {
                text(lang, scene.dialogue());
                if (!scene.readout().isEmpty()) text(lang, scene.readout());
                if (!scene.occupied().isEmpty()) text(lang, scene.occupied());
            }
            String result = text(lang, answer.readout()) + " " + text(lang, lesson.result().dialogue());
            for (int target : targets)
                assertTrue(Pattern.compile("(?<![0-9.])" + target + "(?![0-9])").matcher(result).find(),
                    locale + " " + target + " in " + result);
        }
    }

    private static void checkLine(JsonObject lang, Line line) {
        text(lang, line.dialogue());
        text(lang, line.caption());
    }

    private static String text(JsonObject lang, String key) {
        assertTrue(lang.has(key), key);
        String value = lang.get(key).getAsString();
        assertFalse(value.isBlank(), key);
        return value;
    }

    private static JsonObject language(String locale) throws IOException {
        String path = "/assets/csc_aviation/lang/" + locale + ".json";
        var data = AviationTutorialsTest.class.getResourceAsStream(path);
        assertNotNull(data, path);
        try (var reader = new InputStreamReader(data, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
