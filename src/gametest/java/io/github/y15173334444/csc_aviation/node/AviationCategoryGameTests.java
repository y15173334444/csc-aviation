package io.github.y15173334444.csc_aviation.node;

import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRegistry;
import io.github.y15173334444.create_schematic_compute.graph.CustomNodeRoster;
import io.github.y15173334444.csc_aviation.Aviation;
import net.minecraft.core.BlockPos;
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
        test.assertTrue(CustomNodeRoster.forHost(CyclicPitchNodes.HOST_KEY).equals(Set.of(CyclicPitchNodes.NODE_ID)),
            "rotor hubs admit only Cyclic Pitch");
        test.assertTrue(CustomNodeRoster.forHost(BearingNodes.HOST_KEY).equals(Set.of(BearingNodes.NODE_ID)),
            "bearings admit only Physics Bearing");
        test.succeed();
    }
}
