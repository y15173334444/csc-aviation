package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRoster;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.create_schematic_compute.graph.GraphNode;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;

/** 共享展示分类，分别验证各设备的准入名单。 / Check one shared category and separate device rosters. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AviationCategoryGameTests {
    @GameTest(template = "rotor_empty")
    public static void aviationCategoryPreservesDeviceRosters(GameTestHelper test) {
        // 本机图在方块实体构造时登记。 / Local hosts enrol their nodes when their block entities are created.
        test.setBlock(new BlockPos(5, 3, 7), Aviation.CYCLIC_ROTOR.get());
        test.setBlock(new BlockPos(9, 3, 7), Aviation.PHYSICS_BEARING.get());

        var ids = Set.of(CyclicPitchNodes.NODE_ID, BearingNodes.NODE_ID);
        for (String id : ids) {
            var category = CustomNodeRegistry.categoryOf(id);
            test.assertTrue(category != null && "csc_aviation:aviation".equals(category.id())
                && "category.csc_aviation.aviation".equals(category.translationKey()), "Aviation category for " + id);
        }
        test.assertTrue(java.util.Collections.disjoint(CustomNodeRoster.forHost(CustomNodes.HOST_BLUEPRINT), ids),
            "blueprint computers must not offer local device controls");
        test.assertTrue(CustomNodeRoster.forHost(CyclicPitchNodes.HOST_KEY).equals(Set.of(CyclicPitchNodes.NODE_ID)),
            "rotor hubs admit only Cyclic Pitch");
        test.assertTrue(CustomNodeRoster.forHost(BearingNodes.HOST_KEY).equals(Set.of(BearingNodes.NODE_ID)),
            "bearings admit only Physics Bearing");
        test.succeed();
    }

    @GameTest(template = "rotor_empty")
    public static void legacyRotorKeepsBothYawSliders(GameTestHelper test) {
        var registries = test.getLevel().registryAccess();
        var tag = new CompoundTag();
        tag.putString("type", "custom");
        tag.putString("cid", CyclicPitchNodes.NODE_ID);
        tag.putInt("id", 1);
        var text = new CompoundTag();
        text.putString("pos", "23000000 12 17000000");
        tag.put("ctp", text);
        tag.putFloat("p4", -128);
        tag.putFloat("p6", 1);
        tag.putFloat("p8", 99);
        for (int count : new int[]{9, 11}) {
            tag.putInt("pcount", count);
            if (count == 11) {
                tag.putFloat("p9", .25f);
                tag.putFloat("p10", -.5f);
            }
            var node = GraphNode.load(tag, registries);
            test.assertTrue(node.params.length == 10 && node.params[4] == -128 && node.params[6] == 1
                && node.params[8] == (count == 11 ? .25f : 0) && node.params[9] == (count == 11 ? -.5f : 0),
                "preserve RPM, mode and both yaw controls for " + count + " saved slots");
            var saved = node.save(registries);
            test.assertTrue(!saved.contains("ctp") && !saved.contains("p10") && saved.getInt("pcount") == 10,
                "a resave drops obsolete host addressing data");
        }
        test.succeed();
    }
}
