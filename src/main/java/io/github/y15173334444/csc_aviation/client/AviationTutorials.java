package io.github.y15173334444.csc_aviation.client;

import io.github.y15173334444.create_schematic_compute.api.client.CustomNodeTutorials;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial;
import io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.*;
import io.github.y15173334444.csc_aviation.node.BearingNodes;
import io.github.y15173334444.csc_aviation.node.CyclicPitchNodes;

import java.util.List;

import static io.github.y15173334444.create_schematic_compute.api.client.NodeTutorial.Feedback.*;

/** 航空节点的手调和接线课。读数只表示示例指令，绝不读取或驱动玩家的设备。
 *  Manual controls and wiring for aviation nodes. No live device is read or driven. */
final class AviationTutorials {
    private AviationTutorials() {}

    static void register() {
        CustomNodeTutorials.register(CyclicPitchNodes.schema(), cyclicPitch());
        CustomNodeTutorials.register(BearingNodes.schema(), physicsBearing());
    }

    static NodeTutorial cyclicPitch() {
        var text = new Script("tutorial.csc_aviation.cyclic_pitch.");
        // 基础桨距在油门引脚上方。常量也按此排列，避免两根线交叉。
        // Place pitch above throttle to match the input rows and keep the wires separate.
        var nodes = List.of(Node.constant("pitch", 0, 10), Node.constant("throttle", 0, 0.25f),
            new Node("rotor", CyclicPitchNodes.NODE_ID, 1));
        Wire drive = wire("throttle", "rotor", CyclicPitchNodes.PIN_DRIVE);
        Wire pitch = wire("pitch", "rotor", CyclicPitchNodes.PIN_A);
        Wire high = new Wire(pitch.from(), drive.to());
        Wire low = new Wire(drive.from(), pitch.to());
        return new NodeTutorial("rotor", nodes, List.of(),
            List.of(text.line("intro"), text.line("predict")),
            List.of(new Demo(drive, text.line("drive")), new Demo(pitch, text.line("pitch"))),
            text.line("result"), text.practice(),
            List.of(
                text.scene(HINT, "empty", "idle"),
                text.scene(HINT, "need_pitch", "spinning", drive),
                text.scene(HINT, "need_drive", "pitched", pitch),
                text.scene(CORRECT, "correct", "target", drive, pitch),
                text.scene(RETRY, "saturated", "max", high),
                text.scene(RETRY, "small_pitch", "", low),
                text.scene(RETRY, "swapped", "", high, low),
                text.scene(RETRY, "saturated", "", high, pitch),
                text.scene(RETRY, "small_pitch", "", drive, low),
                text.scene(RETRY, "range", "", wire("pitch", "rotor", CyclicPitchNodes.PIN_S)),
                text.scene(RETRY, "range", "", drive, wire("pitch", "rotor", CyclicPitchNodes.PIN_S))),
            text.panel(List.of(
                text.adjust("rpmMode", 1, "rpm_mode"),
                text.adjust("rpm", 128, "speed"),
                text.adjust("reverse", 1, "reverse"),
                text.adjust("reverse", 0, "forward"),
                text.adjust("rpmMode", 0, "throttle_mode"),
                text.adjust("throttle", .25f, "throttle"),
                text.adjust("a", 10, "pitch"),
                text.adjust("s", 15, "range"),
                text.adjust("x", 1, "right"),
                text.adjust("y", 1, "forward_tilt"),
                text.adjust("yawRpm", .25f, "yaw_rpm"),
                text.adjust("yawPitch", .5f, "yaw_pitch")),
                List.of(text.goal("throttle", .25f, .03f), text.goal("x", 1, .1f))));
    }

    static NodeTutorial physicsBearing() {
        var text = new Script("tutorial.csc_aviation.physics_bearing.");
        var nodes = List.of(Node.constant("servo", 0, 1), Node.constant("angle", 0, 90),
            new Node("bearing", BearingNodes.NODE_ID, 1));
        Wire mode = wire("servo", "bearing", BearingNodes.PIN_MODE);
        Wire angle = wire("angle", "bearing", BearingNodes.PIN_ANGLE);
        Wire high = new Wire(angle.from(), mode.to());
        Wire small = new Wire(mode.from(), angle.to());
        Wire speed = wire("angle", "bearing", BearingNodes.PIN_RPM);
        // 工作模式按 > 0.5 识别。90 同接两端也会发出正确的定位指令。
        // Mode is a threshold (> 0.5). Feeding 90 to both pins is also a valid servo command.
        return new NodeTutorial("bearing", nodes, List.of(),
            List.of(text.line("intro"), text.line("predict")),
            List.of(new Demo(mode, text.line("mode")), new Demo(angle, text.line("angle"))),
            text.line("result"), text.practice(),
            List.of(
                text.scene(HINT, "empty", "idle"),
                text.scene(HINT, "need_angle", "servo", mode),
                text.scene(HINT, "need_mode", "idle", angle),
                text.scene(CORRECT, "correct", "target", mode, angle),
                text.scene(HINT, "threshold", "servo", high),
                text.scene(ALTERNATE, "shared", "target", high, angle),
                text.scene(RETRY, "small_angle", "", small),
                text.scene(RETRY, "small_angle", "", mode, small),
                text.scene(RETRY, "swapped", "", high, small),
                text.scene(RETRY, "speed", "", speed),
                text.scene(RETRY, "speed", "", mode, speed)),
            text.panel(List.of(
                text.adjust("rpm", 128, "speed"),
                text.adjust("mode", 1, "servo"),
                text.adjust("angle", 90, "angle"),
                text.adjust("limit", 60, "limit")),
                List.of(text.goal("mode", 1, 0), text.goal("angle", 90, 3))));
    }

    private static Wire wire(String constant, String node, int input) {
        return new Wire(constant, "float:0", node, "float:" + input);
    }

    // 按附属语言文件的完整译键注册，切换语言时由 CSC 重新解析。
    // Use full addon translation keys so CSC can resolve them in the active language.
    private record Script(String prefix) {
        Line line(String step) {
            return new Line(prefix + step, prefix + step + ".caption");
        }

        Panel panel(List<Adjustment> demo, List<Goal> goals) {
            return new Panel(line("panel.open"), demo, line("panel.result"),
                line("panel.invite"), goals, line("panel.success"));
        }

        Adjustment adjust(String key, float value, String step) {
            return new Adjustment(key, value, line("panel." + step));
        }

        Goal goal(String key, float value, float tolerance) {
            String step = "panel.task." + key;
            return new Goal(key, value, tolerance, line(step), prefix + step + ".retry");
        }

        Practice practice() {
            return new Practice(line("invite"), line("task"),
                "tutorial.csc_aviation.invalid", "tutorial.csc_aviation.occupied");
        }

        Scene scene(Feedback feedback, String dialogue, String reading, Wire... wires) {
            return new Scene(List.of(wires), reading.isEmpty() ? "" : prefix + "readout." + reading,
                feedback, prefix + dialogue);
        }
    }
}
