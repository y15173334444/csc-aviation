package io.github.y15173334444.csc_aviation.rotor;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 无世界测试，覆盖布局、快照边界和服务端状态。/ World-free layout, template and authority tests. */
class BladeBaseTest {

    @Test
    void blockedResizeIsAtomicAndRepeatedCountKeepsManualPositions() {
        var manager = new RotorBaseManager(null, 4);
        var bases = manager.bases();
        bases.getFirst().mountAngle = 0.37;
        bases.get(1).structure = template("minecraft:stone");
        assertFalse(manager.ensureCount(1));
        assertEquals(4, manager.count());
        assertTrue(manager.ensureCount(4));
        assertEquals(0.37, bases.getFirst().mountAngle);
        assertFalse(manager.deleteBase(1));
        assertFalse(manager.ensureCount(0));
        assertFalse(manager.ensureCount(9));
        assertTrue(manager.ensureCount(2));
        assertEquals(Math.PI, bases.get(1).mountAngle);
        bases.get(1).structure = null;
        bases.get(1).subLevelId = UUID.randomUUID();
        assertFalse(manager.ensureCount(1));
        bases.get(1).subLevelId = null;
        assertTrue(manager.ensureCount(1));
        assertFalse(manager.deleteBase(0));
    }

    @Test
    void invalidAngleOrIndexCannotChangeTheMount() {
        var manager = new RotorBaseManager(null, 1);
        assertFalse(manager.setMountAngle(0, Double.NaN));
        assertFalse(manager.setMountAngle(0, Double.POSITIVE_INFINITY));
        assertFalse(manager.setMountAngle(-1, Math.PI));
        assertFalse(manager.setMountAngle(1, Math.PI));
        assertEquals(0.0, manager.bases().getFirst().mountAngle);
    }

    @Test
    void retractedTemplateKeepsOffsetAndAngleButDropsLegacyCostsAndRadius() {
        var base = new BladeBase(-Math.PI / 2);
        base.offset = new BlockPos(-7, 1, -8);
        base.structure = template("minecraft:stone");
        CompoundTag tag = new CompoundTag();
        base.save(tag);
        tag.put("Required", new ListTag());
        tag.putDouble("Radius", 7.5);
        BladeBase restored = BladeBase.load(tag);
        assertEquals(base.offset, restored.offset);
        assertEquals(base.structure, restored.structure);
        assertNotSame(base.structure, restored.structure);
        assertEquals(1.5 * Math.PI, restored.mountAngle);
        tag.remove("Offset");
        assertEquals(BlockPos.ZERO, BladeBase.load(tag).offset);
        CompoundTag next = new CompoundTag();
        restored.save(next);
        assertFalse(next.contains("Radius"));
        assertFalse(next.contains("Required"));
        assertFalse(next.contains("Uuid"));
    }

    @Test
    void liveBindingSurvivesUnavailabilityAndDoesNotKeepASecondTemplate() {
        UUID id = UUID.randomUUID(), binding = UUID.randomUUID();
        CompoundTag entry = new CompoundTag();
        entry.putUUID("Uuid", id);
        entry.putUUID("Binding", binding);
        entry.putBoolean("Assembled", true);
        entry.putDouble("Mount", 0.37);
        entry.putDouble("Radius", 6.5);
        entry.put("Structure", template("minecraft:stone"));
        ListTag list = new ListTag();
        for (int i = 0; i < 12; i++) list.add(entry.copy());
        CompoundTag tag = new CompoundTag();
        tag.put("Bases", list);
        var manager = new RotorBaseManager(null, 1);
        manager.load(tag);
        assertEquals(RotorBaseManager.MAX_BASES, manager.count());
        assertEquals(1, manager.bases().stream().filter(b -> b.assembled).count());
        var base = manager.bases().getFirst();
        assertNull(RotorBaseManager.resolve(null, base));
        assertFalse(manager.retract(0, null));
        assertFalse(manager.deleteBase(0));
        assertTrue(base.assembled);
        assertTrue(base.needsPlateMigration);
        assertEquals(id, base.subLevelId);
        assertEquals(binding, base.binding);
        assertEquals(0.37, base.mountAngle);
        assertFalse(base.hasStructure());
        CompoundTag saved = new CompoundTag();
        base.save(saved);
        assertEquals(binding, saved.getUUID("Binding"));
        assertEquals(id, saved.getUUID("Uuid"));
        assertEquals(0.37, saved.getDouble("Mount"));
        assertFalse(saved.contains("Radius"));
        assertFalse(saved.contains("Structure"));
    }

    @Test
    void malformedLayoutCannotFeedNonFiniteValuesIntoPhysics() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("Radius", Double.NaN);
        tag.putDouble("Mount", Double.NEGATIVE_INFINITY);
        tag.putBoolean("Assembled", true);
        tag.putIntArray("Uuid", new int[] {1, 2, 3});
        BladeBase base = BladeBase.load(tag);
        assertFalse(base.assembled);
        assertNull(base.subLevelId);
        assertEquals(0, base.mountAngle);
    }

    @Test
    void clientReceivesOnlyMetadataAndClearsStaleFlag() {
        var server = new RotorBaseManager(null, 1);
        var client = new RotorBaseManager(null, 4);
        var base = server.bases().getFirst();
        base.structure = template("minecraft:stone");
        CompoundTag packet = new CompoundTag();
        server.writeClient(packet);
        var metadata = packet.getList("Bases", Tag.TAG_COMPOUND).getCompound(0);
        assertFalse(metadata.contains("Radius"));
        assertFalse(metadata.contains("Structure"));
        assertFalse(metadata.contains("Offset"));
        assertFalse(metadata.contains("Uuid"));
        client.loadClient(packet);
        assertEquals(1, client.count());
        assertTrue(client.bases().getFirst().hasStructure());
        assertNull(client.bases().getFirst().structure);
        base.structure = null;
        server.writeClient(packet);
        client.loadClient(packet);
        assertFalse(client.bases().getFirst().hasStructure());
    }

    @Test
    void quillCopiesTemplateAndCurrentAngleWithoutOldLayoutFields() {
        var manager = new RotorBaseManager(null, 1);
        var base = manager.bases().getFirst();
        base.structure = template("minecraft:stone");
        base.offset = new BlockPos(2, -1, 3);
        var printable = new CompoundTag();
        manager.save(printable);
        var cached = printable.getList("Bases", Tag.TAG_COMPOUND).getCompound(0);
        cached.putDouble("Radius", 4.5);
        base.mountAngle = 0.75;
        var output = new CompoundTag();
        assertTrue(manager.copyPrintableLayout(output, printable));
        var printed = output.getList("Bases", Tag.TAG_COMPOUND).getCompound(0);
        assertFalse(printed.contains("Radius"));
        assertEquals(0.75, printed.getDouble("Mount"));
        assertEquals(base.structure, printed.getCompound("Structure"));
        assertEquals(base.offset, BladeBase.load(printed).offset);
        assertEquals(0.0, cached.getDouble("Mount"));
    }

    @Test
    void dimensionsBoundBothEndsEvenForCorruptIntegers() {
        assertTrue(BladeBase.validDimensions(new BlockPos(-63, 0, 0), 64, 64, 64));
        assertTrue(BladeBase.validDimensions(new BlockPos(63, 0, 0), 1, 1, 1));
        assertFalse(BladeBase.validDimensions(new BlockPos(-64, 0, 0), 1, 1, 1));
        assertFalse(BladeBase.validDimensions(new BlockPos(Integer.MAX_VALUE, 0, 0), 2, 1, 1));
        assertFalse(BladeBase.validDimensions(BlockPos.ZERO, 1, 65, 1));
        assertFalse(BladeBase.validDimensions(BlockPos.ZERO, 1, 1, 0));
    }

    @Test
    void invalidPaletteEscapesAndDuplicateBlocksAreRejected() {
        var template = template("minecraft:stone");
        var offset = new BlockPos(1, 0, 0);
        assertTrue(BladeBase.validStructure(template, offset));
        var blocks = template.getList("blocks", Tag.TAG_COMPOUND);
        var row = blocks.getCompound(0);
        row.putInt("state", 1);
        assertFalse(BladeBase.validStructure(template, offset));
        row.putInt("state", 0);
        row.put("pos", triple(-1, 0, 0));
        assertFalse(BladeBase.validStructure(template, offset));
        row.put("pos", triple(0, 0, 0));
        blocks.add(row.copy());
        assertFalse(BladeBase.validStructure(template, offset));
        blocks.getCompound(1).put("pos", triple(1, 0, 0));
        assertTrue(BladeBase.validStructure(template, offset));
        template.put("palettes", new ListTag());
        assertFalse(BladeBase.validStructure(template, offset));
    }

    @Test
    void legacyConcreteConvertsOnlyTheFiveIntegralBlocks() {
        var tag = new CompoundTag();
        var data = template("minecraft:white_concrete");
        tag.put("Structure", data);
        var blocks = data.getList("blocks", Tag.TAG_COMPOUND);
        data.put("size", triple(5, 1, 1));
        for (int x = 1; x < 5; x++) {
            CompoundTag block = blocks.getCompound(0).copy();
            block.put("pos", triple(x, 0, 0));
            blocks.add(block);
        }
        assertTrue(BladeBase.load(tag).deletable());
        data.put("size", triple(6, 1, 1));
        CompoundTag cargo = blocks.getCompound(0).copy();
        cargo.put("pos", triple(5, 0, 0));
        blocks.add(cargo);
        var base = BladeBase.load(tag);
        assertTrue(BladeBase.validStructure(base.structure, base.offset));
        var palette = base.structure.getList("palette", Tag.TAG_COMPOUND);
        var rows = base.structure.getList("blocks", Tag.TAG_COMPOUND);
        assertEquals(2, rows.size());
        assertEquals(BladeBase.PREFAB_BLOCK, palette.getCompound(rows.getCompound(0).getInt("state")).getString("Name"));
        assertEquals("minecraft:white_concrete", palette.getCompound(rows.getCompound(1).getInt("state")).getString("Name"));
        assertEquals(triple(1, 0, 0), rows.getCompound(1).get("pos"));
        assertEquals(1, data.getList("palette", Tag.TAG_COMPOUND).size());
        tag.putIntArray("Offset", new int[] {0, 0, 0});
        assertEquals(data, BladeBase.load(tag).structure);
        blocks.remove(1);
        tag.remove("Offset");
        assertEquals(data, BladeBase.load(tag).structure);
    }

    @Test
    void anEmptyPlateOrOldIntegralRowRetractsWithoutCargo() {
        var data = template(BladeBase.PREFAB_BLOCK);
        assertEquals(1, BladeBase.PREFAB_LENGTH);
        assertTrue(BladeBase.validStructure(data, BlockPos.ZERO));
        assertNull(BladeSnapshot.normalize(data.copy(), BlockPos.ZERO, false).template());
        data.put("size", triple(5, 1, 1));
        for (int x = 1; x < 5; x++) addBlock(data, x, 0);
        assertFalse(BladeBase.validStructure(data, BlockPos.ZERO));
        var tag = stored(data, 0);
        assertTrue(BladeBase.load(tag).deletable());
        assertEquals(5, data.getList("blocks", Tag.TAG_COMPOUND).size());
    }

    @Test
    void onlyExtraIntegralPartsDisappearEvenWithNegativeOffsetsAndMixedCargo() {
        var data = template("minecraft:barrel");
        data.put("size", triple(6, 1, 1));
        var barrel = data.getList("blocks", Tag.TAG_COMPOUND).getCompound(0);
        var contents = new CompoundTag();
        contents.putString("CustomName", "Cargo");
        barrel.put("nbt", contents);
        addState(data, BladeBase.PREFAB_BLOCK);
        addState(data, "create:white_sail");
        addState(data, "minecraft:white_concrete");
        addBlock(data, 1, 1);
        addBlock(data, 2, 1);
        addBlock(data, 3, 2);
        addBlock(data, 4, 1);
        addBlock(data, 5, 3);
        var base = BladeBase.load(stored(data, -1));
        assertEquals(new BlockPos(-1, 0, 0), base.offset);
        assertTrue(BladeBase.validStructure(base.structure, base.offset));
        var rows = base.structure.getList("blocks", Tag.TAG_COMPOUND);
        assertEquals(4, rows.size());
        assertEquals(barrel, rows.getCompound(0));
        assertEquals(triple(1, 0, 0), rows.getCompound(1).get("pos"));
        assertEquals(triple(2, 0, 0), rows.getCompound(2).get("pos"));
        assertEquals(triple(3, 0, 0), rows.getCompound(3).get("pos"));
        assertEquals(6, data.getList("blocks", Tag.TAG_COMPOUND).size());
        var saved = new CompoundTag();
        base.save(saved);
        assertEquals(base.structure, BladeBase.load(saved).structure);
    }

    @Test
    void disconnectedCargoKeepsOriginalTemplateInsteadOfSplitting() {
        var data = template(BladeBase.PREFAB_BLOCK);
        data.put("size", triple(4, 2, 2));
        addState(data, "minecraft:barrel");
        addBlock(data, 1, 0);
        addBlock(data, 2, 0);
        addBlock(data, 2, 1);
        // 仅角接触无法连接到薄片。 / Corner-only contact cannot hold cargo on the plate.
        data.getList("blocks", Tag.TAG_COMPOUND).getCompound(3).put("pos", triple(2, 1, 1));
        var base = BladeBase.load(stored(data, 0));
        assertEquals(data, base.structure);
        assertFalse(BladeBase.validStructure(base.structure, base.offset));
        assertFalse(base.deletable());
    }

    @Test
    void fourSailsAtTheFormerSparPositionsRemainUntouched() {
        var data = template(BladeBase.PREFAB_BLOCK);
        data.put("size", triple(5, 1, 1));
        addState(data, "create:white_sail");
        var properties = new CompoundTag();
        properties.putString("facing", "up");
        data.getList("palette", Tag.TAG_COMPOUND).getCompound(1).put("Properties", properties);
        for (int x = 1; x <= 4; x++) addBlock(data, x, 1);
        assertEquals(data, BladeBase.load(stored(data, 0)).structure);
    }

    @Test
    void missingRootLeavesCargoAtItsOffsetAndReindexesTheRemainingPalette() {
        var data = template(BladeBase.PREFAB_BLOCK);
        addState(data, "minecraft:gold_block");
        addBlock(data, 1, 1);
        var base = BladeBase.load(stored(data, 1));
        assertEquals(new BlockPos(1, 0, 0), base.offset);
        assertTrue(BladeBase.validStructure(base.structure, base.offset));
        var palette = base.structure.getList("palette", Tag.TAG_COMPOUND);
        var rows = base.structure.getList("blocks", Tag.TAG_COMPOUND);
        assertEquals(1, palette.size());
        assertEquals("minecraft:gold_block", palette.getCompound(0).getString("Name"));
        assertEquals(1, rows.size());
        assertEquals(0, rows.getCompound(0).getInt("state"));
        assertEquals(triple(1, 0, 0), rows.getCompound(0).get("pos"));
    }

    @Test
    void occupiedRootDamagedOffsetsAndInvalidFreePartsCannotBeOverwritten() {
        var cargo = template("minecraft:gold_block");
        var occupied = BladeBase.load(stored(cargo, 0));
        assertEquals(cargo, occupied.structure);
        assertFalse(occupied.deletable());
        assertFalse(BladeBase.validStructure(occupied.structure, occupied.offset));
        assertNull(BladeSnapshot.normalize(cargo, BlockPos.ZERO, false));

        var broken = stored(template(BladeBase.PREFAB_BLOCK), 0);
        broken.putIntArray("Offset", new int[]{1, 2});
        var preserved = BladeBase.load(broken);
        assertFalse(BladeBase.validStructure(preserved.structure, preserved.offset));
        var saved = new CompoundTag();
        preserved.save(saved);
        assertEquals(broken.get("Offset"), saved.get("Offset"));
        assertEquals(broken.get("Structure"), saved.get("Structure"));

        var data = template(BladeBase.PREFAB_BLOCK);
        assertNull(BladeSnapshot.normalize(data, new BlockPos(5, 0, 0), false));
        addBlock(data, 1, 0);
        data.getList("blocks", Tag.TAG_COMPOUND).getCompound(1).put("nbt", new CompoundTag());
        var malformed = BladeBase.load(stored(data, 0));
        assertEquals(data, malformed.structure);
        assertFalse(BladeBase.validStructure(malformed.structure, malformed.offset));
    }

    @Test
    void liveBearingCannotBeDuplicatedInsideARetractedBlade() {
        var template = template("csc_aviation:physics_bearing");
        CompoundTag nbt = new CompoundTag();
        nbt.putUUID("BearingBody", UUID.randomUUID());
        template.getList("blocks", Tag.TAG_COMPOUND).getCompound(0).put("nbt", nbt);
        assertFalse(BladeBase.validStructure(template, BlockPos.ZERO.above()));
        nbt.remove("BearingBody");
        assertTrue(BladeBase.validStructure(template, BlockPos.ZERO.above()));
    }

    @Test
    void nestedLiveRotorCannotBeCapturedAsAnOrdinaryBlockEntity() {
        var template = template("csc_aviation:cyclic_rotor");
        CompoundTag nbt = new CompoundTag();
        ListTag blades = new ListTag();
        var child = new CompoundTag();
        child.putUUID("Uuid", UUID.randomUUID());
        blades.add(child);
        nbt.put("Bases", blades);
        template.getList("blocks", Tag.TAG_COMPOUND).getCompound(0).put("nbt", nbt);
        assertFalse(BladeBase.validStructure(template, BlockPos.ZERO.above()));
        child.remove("Uuid");
        assertTrue(BladeBase.validStructure(template, BlockPos.ZERO.above()));
    }

    private static CompoundTag stored(CompoundTag data, int x) {
        var tag = new CompoundTag();
        tag.put("Structure", data);
        tag.putIntArray("Offset", new int[] {x, 0, 0});
        return tag;
    }

    private static void addState(CompoundTag data, String name) {
        var state = new CompoundTag();
        state.putString("Name", name);
        data.getList("palette", Tag.TAG_COMPOUND).add(state);
    }

    private static void addBlock(CompoundTag data, int x, int state) {
        var block = new CompoundTag();
        block.put("pos", triple(x, 0, 0));
        block.putInt("state", state);
        data.getList("blocks", Tag.TAG_COMPOUND).add(block);
    }

    private static CompoundTag template(String block) {
        var template = new CompoundTag();
        template.put("size", triple(2, 1, 1));
        var palette = new ListTag();
        var state = new CompoundTag();
        state.putString("Name", block);
        palette.add(state);
        template.put("palette", palette);
        var blocks = new ListTag();
        var row = new CompoundTag();
        row.putInt("state", 0);
        row.put("pos", triple(0, 0, 0));
        blocks.add(row);
        template.put("blocks", blocks);
        template.put("entities", new ListTag());
        return template;
    }

    private static ListTag triple(int x, int y, int z) {
        var list = new ListTag();
        list.add(IntTag.valueOf(x));
        list.add(IntTag.valueOf(y));
        list.add(IntTag.valueOf(z));
        return list;
    }
}
