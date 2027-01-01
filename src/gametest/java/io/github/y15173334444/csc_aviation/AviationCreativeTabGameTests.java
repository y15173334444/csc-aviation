package io.github.y15173334444.csc_aviation;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Collections;
import java.util.List;

/** 从注册表验证合并后的创造页。 / Verify the shared creative tab through the game registry. */
@GameTestHolder(Aviation.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AviationCreativeTabGameTests {
    @GameTest(template = "rotor_empty")
    public static void aviationItemsShareTheCscTabInOrder(GameTestHelper test) {
        var tabs = BuiltInRegistries.CREATIVE_MODE_TAB;
        test.assertTrue(tabs.keySet().stream().noneMatch(id -> Aviation.MOD_ID.equals(id.getNamespace())),
            "Aviation must not register a separate creative tab");

        // 只构建 CSC 页，不重建其余模组的创造页。 / Populate only the CSC tab on the test server.
        var tab = tabs.get(ResourceLocation.parse("create_schematic_compute:main"));
        test.assertTrue(tab != null, "Missing CSC creative tab");
        var level = test.getLevel();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(level.enabledFeatures(), false, level.registryAccess()));
        var expected = List.of(Aviation.CYCLIC_ROTOR_ITEM.get(), Aviation.COAXIAL_ROTOR_ITEM.get(),
            Aviation.PHYSICS_BEARING_ITEM.get());
        var items = tab.getDisplayItems().stream().map(ItemStack::getItem).toList();
        test.assertTrue(Collections.indexOfSubList(items, expected) >= 0,
            "Expected consecutive Aviation items " + expected + " in CSC, found " + items);
        for (var item : expected) {
            test.assertTrue(tab.contains(item.getDefaultInstance()), "Missing from creative search: " + item);
        }
        test.succeed();
    }
}
