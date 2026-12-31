package io.github.y15173334444.csc_aviation.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.Variant;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** 用游戏模型解析器验证独立连接臂和方块资源。 / Parse both block and standalone models with Minecraft. */
class RotorModelTest {
    private static JsonObject asset(String path) throws IOException {
        var data = RotorModelTest.class.getResourceAsStream("/assets/csc_aviation/" + path + ".json");
        assertNotNull(data, path);
        try (var reader = new InputStreamReader(data, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static BlockModel read(String name) throws IOException {
        return BlockModel.fromString(asset("models/block/" + name).toString());
    }

    @Test
    void hubPlateAndArmHaveResolvableFaces() throws IOException {
        for (String name : new String[]{"cyclic_rotor", "coaxial_rotor", "coaxial_rotor_top", "blade_base",
            "rotor_arm", "rotor_input_collar"}) {
            var model = read(name);
            assertFalse(model.getElements().isEmpty(), name);
            for (var part : model.getElements()) {
                assertTrue(part.from.x < part.to.x && part.from.y < part.to.y && part.from.z < part.to.z, name);
                for (var face : part.faces.values()) assertTrue(model.hasTexture(face.texture()), face.texture());
                if (name.equals("cyclic_rotor")) assertTrue(part.to.y <= 16, "cap inside hub block");
                if (name.equals("blade_base")) assertTrue(part.from.x >= 12, "thin outward face");
                if (name.equals("blade_base") || name.startsWith("coaxial_rotor")) {
                    for (int axis = 0; axis < 3; axis++)
                        assertTrue(part.from.get(axis) >= 0 && part.to.get(axis) <= 16, name);
                }
            }
        }
        assertNotEquals(read("cyclic_rotor").getMaterial("indicator"),
            read("cyclic_rotor_active").getMaterial("indicator"));
        assertNotEquals(read("coaxial_rotor").getMaterial("indicator"),
            read("coaxial_rotor_active").getMaterial("indicator"));
    }

    @Test
    void everyHubVariantAlignsTheShaftAndArrow() throws IOException {
        var single = asset("blockstates/cyclic_rotor").getAsJsonObject("variants");
        var lower = asset("blockstates/coaxial_rotor").getAsJsonObject("variants");
        var upper = asset("blockstates/coaxial_rotor_top").getAsJsonObject("variants");
        assertEquals(16, single.size());
        assertEquals(16, lower.size());
        assertEquals(8, upper.size());
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (boolean horizontal : new boolean[]{false, true}) {
                String key = "facing=" + facing + ",horizontal=" + horizontal;
                Direction outward = horizontal ? facing : Direction.UP;
                Direction arrow = horizontal ? Direction.UP : facing;
                checkVariant(upper, key, "coaxial_rotor_top", outward, arrow);
                for (boolean active : new boolean[]{false, true}) {
                    String state = key + ",active=" + active;
                    String suffix = active ? "_active" : "";
                    checkVariant(single, state, "cyclic_rotor" + suffix, outward, arrow);
                    checkVariant(lower, state, "coaxial_rotor" + suffix, outward, arrow);
                }
            }
        }
    }

    private static void checkVariant(JsonObject variants, String key, String model, Direction outward, Direction arrow) {
        assertTrue(variants.has(key), key);
        var variant = new Variant.Deserializer().deserialize(variants.get(key), Variant.class, null);
        assertEquals("csc_aviation:block/" + model, variant.getModelLocation().toString(), key);
        // 用游戏的变换矩阵同时检查轴向和箭头，防止绕轴倒置。
        // Check both axes with Minecraft's matrix to catch a correct shaft with an upside-down arrow.
        var rotation = variant.getRotation().getMatrix();
        assertEquals(outward, Direction.rotate(rotation, Direction.UP), key);
        assertEquals(arrow, Direction.rotate(rotation, Direction.NORTH), key);
    }

    @Test
    void coaxialHalvesKeepBothPivots() throws IOException {
        checkPivot("coaxial_rotor", 4);
        checkPivot("coaxial_rotor_top", 28 - 16);
    }

    private static void checkPivot(String name, int height) throws IOException {
        assertTrue(read(name).getElements().stream().anyMatch(part ->
            (part.from.y + part.to.y) / 2 == height && part.from.x < 1 && part.to.x > 15
                && part.faces.values().stream().anyMatch(face -> face.texture().equals("#black"))), name);
    }

    @Test
    void onlyItemsBakeTheInputIntoTheHubModel() throws IOException {
        for (String name : new String[]{"cyclic_rotor", "coaxial_rotor"}) {
            // 世界中半轴和压环由渲染器绘制，物品没有方块实体，必须自带朝下的半轴。
            // World hubs draw the input dynamically. Items have no renderer and need the downward shaft baked in.
            assertTrue(read(name).getElements().stream().noneMatch(part -> part.from.y == 0), name);
            assertEquals("csc_aviation:block/" + name,
                asset("models/block/" + name + "_active").get("parent").getAsString());
            var item = asset("models/item/" + name);
            assertEquals("neoforge:composite", item.get("loader").getAsString());
            var children = item.getAsJsonObject("children");
            var shaft = children.getAsJsonObject("shaft");
            var collar = children.getAsJsonObject("collar");
            assertEquals("create:block/shaft_half", shaft.get("parent").getAsString());
            assertEquals("csc_aviation:block/rotor_input_collar", collar.get("parent").getAsString());
            float y = name.equals("cyclic_rotor") ? 0 : -.5f;
            var transform = BlockModel.fromString(shaft.toString()).customData.getRootTransform();
            var end = transform.getMatrix().transformPosition(.5f, .5f, 1, new org.joml.Vector3f());
            assertEquals(.5f, end.x, 1e-5);
            assertEquals(y, end.y, 1e-5);
            assertEquals(.5f, end.z, 1e-5);
            assertEquals(y, BlockModel.fromString(collar.toString()).customData.getRootTransform().getTranslation().y);
        }
    }

    @Test
    void coaxialItemCentersBothHalves() throws IOException {
        var item = asset("models/item/coaxial_rotor");
        assertEquals("neoforge:composite", item.get("loader").getAsString());
        var children = item.getAsJsonObject("children");
        assertEquals(4, children.size());
        for (String key : new String[]{"lower", "upper"}) {
            var child = children.getAsJsonObject(key);
            boolean lower = key.equals("lower");
            assertEquals("csc_aviation:block/coaxial_rotor" + (lower ? "" : "_top"),
                child.get("parent").getAsString());
            var transform = BlockModel.fromString(child.toString()).customData.getRootTransform();
            assertEquals(lower ? -.5f : .5f, transform.getTranslation().y);
        }
    }
}
