package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.Removal;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 收回与打印规则的无世界测试。/ World-free checks for packing and schematic requirements. */
class RotorPrintingTest {
    @Test
    void directDestructionOnlyPacksPayloadsAndWrenchKeepsTheGraph() {
        for (Removal path : Removal.values()) {
            assertTrue(path.pack(true));
            assertEquals(path == Removal.WRENCH, path.pack(false));
        }
    }

    @Test
    void fullPayloadIncludesTheGraphAndComponentOverhead() {
        CompoundTag tag = new CompoundTag();
        tag.putByteArray("Graph", new byte[512 * 1024]);
        assertTrue(RotorPrinting.fitsPayload(tag));
        tag.putByteArray("Structures", new byte[1024 * 1024]);
        assertFalse(RotorPrinting.fitsPayload(tag));
    }

    @Test
    void createUnionKeepsItsSentinelsThroughBothHubAndBladeCosts() {
        // Create 用单例区分无消耗与禁止打印，空列表自身无法表达这两个状态。
        // Create distinguishes its two sentinel objects by identity, independent of their lists.
        ItemRequirement rows = new ItemRequirement(List.of());
        assertFalse(rows.isEmpty());
        assertSame(rows, ItemRequirement.NONE.union(rows));
        assertSame(rows, rows.union(ItemRequirement.NONE));
        assertSame(ItemRequirement.INVALID, rows.union(ItemRequirement.NONE.union(ItemRequirement.INVALID)));
        assertSame(ItemRequirement.INVALID, ItemRequirement.INVALID.union(rows));
    }

    @Test
    void oneMaterialRowAggregatesAllBasesWithoutOverflow() {
        int first = RotorPrinting.totalCount(0, 2, 12, 64);
        assertEquals(24, first);
        assertEquals(64, RotorPrinting.totalCount(first, 1, 40, 64));
        assertEquals(-1, RotorPrinting.totalCount(first, 1, 41, 64));
        assertEquals(-1, RotorPrinting.totalCount(0, Integer.MAX_VALUE, 3, 64));
        assertEquals(-1, RotorPrinting.totalCount(0, 0, 1, 64));
    }

    @Test
    void rejectsAnEntireHubWhenOneBaseIsLiveOrUnresolved() {
        var manager = new RotorBaseManager(null, 2);
        var base = manager.bases().getLast();
        CompoundTag tag = new CompoundTag();
        manager.save(tag);
        base.assembled = true;
        RotorPrinting.write(tag, manager);
        assertTrue(tag.getBoolean(RotorPrinting.REJECTED));
        assertFalse(tag.contains("Bases"));
        base.assembled = false;
        base.subLevelId = UUID.randomUUID();
        assertSame(ItemRequirement.INVALID, RotorPrinting.requirements(manager));
        base.subLevelId = null;
        RotorPrinting.write(tag, manager);
        assertFalse(tag.contains(RotorPrinting.REJECTED));
        assertEquals(2, tag.getList("Bases", Tag.TAG_COMPOUND).size());
    }

    @Test
    void integralBaseCostsNothingOnlyInItsOriginalFootprint() {
        var manager = new RotorBaseManager(null, 1);
        var base = manager.bases().getFirst();
        base.structure = template();
        assertSame(ItemRequirement.NONE, RotorPrinting.requirements(manager));
        base.offset = new BlockPos(0, 0, 1);
        assertSame(ItemRequirement.INVALID, RotorPrinting.requirements(manager));
        base.offset = BlockPos.ZERO;
        base.structure.getList("palette", Tag.TAG_COMPOUND).getCompound(0).putUUID("Uuid", UUID.randomUUID());
        assertSame(ItemRequirement.INVALID, RotorPrinting.requirements(manager));
    }

    @Test
    void neverExportsContainerDataEntitiesAlternatePalettesOrChildLevels() {
        var manager = new RotorBaseManager(null, 1);
        var base = manager.bases().getFirst();
        base.structure = template();
        var row = base.structure.getList("blocks", Tag.TAG_COMPOUND).getCompound(0);
        row.put("nbt", new CompoundTag());
        CompoundTag tag = new CompoundTag();
        RotorPrinting.write(tag, manager);
        assertTrue(tag.getBoolean(RotorPrinting.REJECTED));
        assertFalse(tag.contains("Bases"));
        assertTrue(row.contains("nbt"));
        for (String key : new String[]{"palettes", "entities", "sub_levels", "Required"}) {
            base.structure = template();
            var hidden = new ListTag();
            hidden.add(new CompoundTag());
            base.structure.put(key, hidden);
            assertSame(ItemRequirement.INVALID, RotorPrinting.requirements(manager), key);
        }
    }

    private static CompoundTag template() {
        var tag = new CompoundTag();
        tag.put("size", triple(1));
        var palette = new ListTag();
        var state = new CompoundTag();
        state.putString("Name", "csc_aviation:blade_base");
        palette.add(state);
        tag.put("palette", palette);
        var blocks = new ListTag();
        var row = new CompoundTag();
        row.putInt("state", 0);
        row.put("pos", triple(0));
        blocks.add(row);
        tag.put("blocks", blocks);
        tag.put("entities", new ListTag());
        return tag;
    }

    private static ListTag triple(int value) {
        ListTag list = new ListTag();
        for (int i = 0; i < 3; i++) list.add(IntTag.valueOf(value));
        return list;
    }
}
