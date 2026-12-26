package io.github.y15173334444.csc_aviation.block;

import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement.ItemUseType;
import com.simibubi.create.content.schematics.requirement.ItemRequirement.StackRequirement;
import com.simibubi.create.content.schematics.requirement.ItemRequirement.StrictNbtStackRequirement;
import io.github.y15173334444.csc_aviation.rotor.BladeBase;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 蓝图来自客户端。只接受可逐块核价的静态结构，永远从结构本身核算材料。
 * Schematics come from clients. Only accept static structures whose costs can be
 * recomputed from their block states.
 */
public final class RotorPrinting {
    /** 无法打印，须在蓝图采集和大炮临时 BE 之间保留。/ Propagate through capture and the cannon's temporary BE. */
    public static final String REJECTED = "RotorPrintRejected";

    // 为图和其他同步字段预留空间。/ Leave room for the graph and other synced fields.
    private static final int MAX_TEMPLATE_BYTES = 1024 * 1024;
    private static final int MAX_PAYLOAD_BYTES = 1536 * 1024;
    private static final Set<String> TEMPLATE_KEYS = Set.of("size", "palette", "blocks", "entities", "DataVersion");
    private static final Set<String> BLOCK_KEYS = Set.of("state", "pos");

    private RotorPrinting() {}

    /** 给网络包中的组件与其他字段留出余量。/ Reserve packet space for components and other fields. */
    public static boolean fitsPayload(CompoundTag tag) {
        int size = tag.sizeInBytes();
        return size >= 0 && size <= MAX_PAYLOAD_BYTES;
    }

    /** 写入可打印的底座或拒绝标记。/ Write printable bases or a rejection marker. */
    public static void write(CompoundTag tag, RotorBaseManager bases) {
        tag.remove("Bases");
        tag.remove(REJECTED);
        if (requirements(bases).isInvalid()) tag.putBoolean(REJECTED, true);
        else bases.save(tag);
    }

    /**
     * 只计算叶片材料，核心由方块本身计价。/ Price the blades only. The block prices the hub.
     * @param bases 底座 / blade bases
     * @return 结构消耗或拒绝标记 / material requirements or INVALID
     */
    public static ItemRequirement requirements(RotorBaseManager bases) {
        Map<Item, Integer> counts = new LinkedHashMap<>();
        long bytes = 0;
        for (BladeBase base : bases.bases()) {
            if (base.assembled || base.subLevelId != null || base.structure == null && base.hasStructure())
                return ItemRequirement.INVALID;
            if (base.structure == null) continue;
            CompoundTag template = base.structure;
            bytes += template.sizeInBytes();
            if (bytes > MAX_TEMPLATE_BYTES || !plainTemplate(template)
                || !BladeBase.validStructure(template, base.offset)) return ItemRequirement.INVALID;

            ListTag palette = template.getList("palette", Tag.TAG_COMPOUND);
            int[] uses = new int[palette.size()];
            for (Tag row : template.getList("blocks", Tag.TAG_COMPOUND))
                uses[((CompoundTag) row).getInt("state")]++;
            for (int i = 0; i < uses.length; i++) {
                if (uses[i] == 0 || !price(palette.getCompound(i), uses[i], counts))
                    return ItemRequirement.INVALID;
            }
        }
        if (counts.isEmpty()) return ItemRequirement.NONE;
        ArrayList<StackRequirement> bill = new ArrayList<>(counts.size());
        counts.forEach((item, count) ->
            bill.add(new StrictNbtStackRequirement(new ItemStack(item, count), ItemUseType.CONSUME)));
        return new ItemRequirement(bill);
    }

    // 只允许原版单调色板结构。实体、方块实体 NBT、嵌套子级不可复制。
    // Only vanilla single-palette templates. Entities, BE data and nested plots cannot be copied.
    private static boolean plainTemplate(CompoundTag template) {
        if (!TEMPLATE_KEYS.containsAll(template.getAllKeys())
            || template.contains("DataVersion") && !template.contains("DataVersion", Tag.TAG_INT)
            || template.contains("entities") && (!(template.get("entities") instanceof ListTag entities)
                || !entities.isEmpty())) return false;
        ListTag blocks = template.getList("blocks", Tag.TAG_COMPOUND);
        if (blocks.isEmpty()) return false;
        for (Tag row : blocks) {
            CompoundTag block = (CompoundTag) row;
            if (!BLOCK_KEYS.equals(block.getAllKeys()) || !block.contains("state", Tag.TAG_INT)) return false;
        }
        return true;
    }

    private static boolean price(CompoundTag entry, int copies, Map<Item, Integer> counts) {
        if (BladeBase.PREFAB_BLOCK.equals(entry.getString("Name"))) return entry.size() == 1;
        try {
            BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry);
            // 规范化后必须逐字段相同，避免未知状态被默认值吞掉。
            // Round-trip exactly to reject unknown blocks, hidden data and defaulted properties.
            if (state.isAir() || !NbtUtils.writeBlockState(state).equals(entry)) return false;
            if (state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || !(state.getBlock().asItem() instanceof BlockItem item) || item.getBlock() != state.getBlock()
                || !simpleState(state)) return false;
            ItemRequirement cost = ItemRequirement.of(state, null);
            if (cost.isInvalid() || cost.isEmpty() || cost.getRequiredItems().size() != 1) return false;
            StackRequirement row = cost.getRequiredItems().getFirst();
            if (row.usage != ItemUseType.CONSUME || row.stack.isEmpty()
                || !ItemStack.isSameItemSameComponents(row.stack, new ItemStack(item))) return false;
            // Create 6.0.10 已计双半砖、龟蛋、海泡菜和积雪，额外补蜡烛与粉红花簇。
            // Create already prices double slabs, eggs, pickles and snow. Cover candles and petals too.
            int perBlock = Math.max(row.stack.getCount(),
                Math.max(state.getOptionalValue(BlockStateProperties.CANDLES).orElse(1),
                    state.getOptionalValue(BlockStateProperties.FLOWER_AMOUNT).orElse(1)));
            int total = totalCount(counts.getOrDefault(item, 0), perBlock, copies, row.stack.getMaxStackSize());
            if (total < 0) return false;
            counts.put(item, total);
            return true;
        } catch (RuntimeException invalid) {
            // 外部蓝图名称或第三方材料接口可能无效。/ Malformed names or unsupported mod prices.
            return false;
        }
    }

    // 非默认属性只放行几何变化及 Create 能核价的叠放。拒绝成熟度、充能、额外内容物等。
    // Allow changed geometry and Create-priced stacks only. Reject growth, charges and extra contents.
    private static boolean simpleState(BlockState state) {
        BlockState defaults = state.getBlock().defaultBlockState();
        for (var value : state.getValues().entrySet()) {
            var property = value.getKey();
            if (value.getValue().equals(defaults.getValues().get(property))) continue;
            if (property == BlockStateProperties.SLAB_TYPE || property == BlockStateProperties.LAYERS
                || property == BlockStateProperties.EGGS || property == BlockStateProperties.PICKLES
                || property == BlockStateProperties.CANDLES || property == BlockStateProperties.FLOWER_AMOUNT) continue;
            switch (property.getName()) {
                case "axis", "facing", "vertical_direction", "rotation", "orientation", "face",
                     "half", "shape", "north", "south", "east", "west", "up", "down" -> {}
                default -> { return false; }
            }
        }
        return true;
    }

    // 大炮逐行独立模拟扣料，各底座同类材料必须合并；一次提取上限为一组。
    // The cannon simulates each row independently. Merge all bases and respect one-stack extraction.
    static int totalCount(int existing, int perBlock, int copies, int maxStack) {
        long total = existing + (long) perBlock * copies;
        return existing >= 0 && perBlock > 0 && copies > 0 && total <= maxStack ? (int) total : -1;
    }
}
