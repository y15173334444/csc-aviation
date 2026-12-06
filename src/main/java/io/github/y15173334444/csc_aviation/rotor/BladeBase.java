package io.github.y15173334444.csc_aviation.rotor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;

import java.util.UUID;

/**
 * 一个物理叶片底座的存档态（① 独立结构）：独立 Sable 子级的 UUID、搭载结构快照、
 * 安装方位角与半径、是否已组装。结构数据统一存 NBT；组装/收起按底座粒度写读。
 *
 * <p>One physical blade base's saved state (① an independent structure): the Sable
 * sub-level UUID, the carried structure snapshot, the mount azimuth and radius, and
 * whether it is assembled. Structure data lives in NBT; assemble/retract writes and reads
 * per base.</p>
 */
public final class BladeBase {

    /** 未组装时的空态结构快照上限（StructureTemplate 各轴）。/ the per-axis cap on a saved
     *  structure snapshot (StructureTemplate). */
    public static final int MAX_STRUCTURE_AXIS = 64;

    /** 子级 UUID（未组装 = null）。/ the sub-level UUID (null while retracted). */
    public UUID subLevelId;

    /** 搭载结构快照（StructureTemplate 的 save 标签；无结构 = null）。/ the carried
     *  structure snapshot (a StructureTemplate save tag; null = none). */
    public CompoundTag structure;

    /** 安装方位角（弧度，等分圆周）。/ the mount azimuth (radians, evenly spaced). */
    public double mountAngle;

    /** 底座距核心的水平半径（方块）。/ the base's horizontal radius from the hub. */
    public double radius = 2.5;

    /** 是否已组装（子级在世界里）。/ whether the base is assembled (its sub-level exists). */
    public boolean assembled;

    /** 结构消耗清单（打印需求用；收回时按方块统计）。/ the structure's consumables (for
     *  printing requirements; counted from the blocks at retract time). */
    public final java.util.List<net.minecraft.world.item.ItemStack> required = new java.util.ArrayList<>();

    /** 新建底座。/ Creates a base.
     *  @param mountAngle 安装方位角 / the mount azimuth */
    public BladeBase(double mountAngle) {
        this.mountAngle = mountAngle;
    }

    /** 是否有结构可还原 / whether it carries a structure to restore.
     *  @return 有快照时为 true / true when a snapshot exists */
    public boolean hasStructure() {
        return structure != null && !structure.isEmpty();
    }

    /** 写 NBT。/ Writes NBT.
     *  @param tag 目标标签 / the destination tag */
    public void save(CompoundTag tag) {
        if (subLevelId != null) tag.put("Uuid", NbtUtils.createUUID(subLevelId));
        if (structure != null) tag.put("Structure", structure.copy());
        tag.putDouble("Mount", mountAngle);
        tag.putDouble("Radius", radius);
        tag.putBoolean("Assembled", assembled);
        net.minecraft.nbt.ListTag req = new net.minecraft.nbt.ListTag();
        for (net.minecraft.world.item.ItemStack stack : required) {
            if (stack.isEmpty()) continue;
            CompoundTag one = new CompoundTag();
            one.putString("id", net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(stack.getItem()).toString());
            one.putInt("count", stack.getCount());
            req.add(one);
        }
        tag.put("Required", req);
    }

    /** 读 NBT。/ Reads NBT.
     *  @param tag 源标签 / the source tag
     *  @return 底座 / the base */
    public static BladeBase load(CompoundTag tag) {
        BladeBase base = new BladeBase(tag.getDouble("Mount"));
        if (tag.contains("Uuid")) base.subLevelId = NbtUtils.loadUUID(tag.get("Uuid"));
        if (tag.contains("Structure")) base.structure = tag.getCompound("Structure").copy();
        base.radius = tag.contains("Radius") ? tag.getDouble("Radius") : 2.5;
        base.assembled = tag.getBoolean("Assembled");
        if (tag.contains("Required", net.minecraft.nbt.Tag.TAG_LIST)) {
            var list = tag.getList("Required", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag one = list.getCompound(i);
                var id = net.minecraft.resources.ResourceLocation.tryParse(one.getString("id"));
                if (id == null) continue;
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
                int count = Math.max(1, one.getInt("count"));
                base.required.add(new net.minecraft.world.item.ItemStack(item, count));
            }
        }
        return base;
    }

    /** 预置叶片结构：沿 +X 的一排占位方块（成品叶片的暂代形态）。/ The prefab blade
     *  structure: a row of placeholder blocks along +X (the finished-blade stand-in).
     *  @param plot 内嵌访问器 / the plot's embedded accessor */
    public static void placePrefab(net.minecraft.world.level.LevelAccessor plot) {
        for (int x = 0; x < 5; x++) {
            plot.setBlock(new net.minecraft.core.BlockPos(x, 0, 0),
                Blocks.WHITE_CONCRETE.defaultBlockState(), 3, 0);
        }
    }
}
