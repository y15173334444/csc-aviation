package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.free.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.free.FreeConstraintHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.joml.Quaterniond;

import java.util.BitSet;
import java.util.UUID;

/**
 * 一个底座的布局与存档。组装后由 Sable 保存方块，收起后由核心保存模板。
 * <p>One blade's layout and persistence. Sable owns live blocks, the hub owns retracted templates.</p>
 */
public final class BladeBase {

    /** 结构各轴上限。/ Maximum length on each template axis. */
    public static final int MAX_STRUCTURE_AXIS = 64;
    /** 新底座只占原点，旧存档的预制排沿 +X 共五格。/ One root plate replaces the old five-block row. */
    public static final int PREFAB_LENGTH = 1;
    static final int LEGACY_LENGTH = 5;
    /** 内置底座注册名。/ Registry ID of the integral plate. */
    public static final String PREFAB_BLOCK = "csc_aviation:blade_base";

    /** 所在桨盘。布局决定层号，不能由单片存档改写。 / The layout assigns 0 for lower or single, 1 for upper. */
    public final int layer;

    /** 子级 UUID，卸载不清除。/ Live sub-level ID, retained across unloads. */
    public UUID subLevelId;
    /** 配对标识也保存在子级上。/ Pairing key stored on the sub-level as well. */
    UUID binding;
    /** 收起时的原版模板。/ Vanilla template while retracted. */
    public CompoundTag structure;
    /** 模板最小角相对底座原点的偏移。/ Template minimum corner relative to the base origin. */
    public BlockPos offset = BlockPos.ZERO;
    private Tag invalidOffset;
    // 只在读回活子级后检查一次，未加载的地块稍后再试。 / Check once per live load, retry unavailable plots.
    boolean needsPlateMigration;
    /** 安装方位角，弧度。/ Mount azimuth in radians. */
    public double mountAngle;
    /** 已组装，可能暂时卸载。/ Assembled, possibly unloaded. */
    public boolean assembled;
    private boolean clientHasStructure;
    // 仅用于同步连接臂的地块坐标，绝不进入结构、物品或蓝图。
    // Plot address for the visual link only. Never saved to templates, items or blueprints.
    BlockPos renderRoot;
    private FreeConstraintHandle contactFilter;
    private UUID carrierId;

    /** 叶片子级的根坐标。 / Root address in the tracked blade plot. */
    public BlockPos renderRoot() { return renderRoot; }

    /** 新建底座。/ Creates a base. */
    public BladeBase(double mountAngle) {
        this(mountAngle, 0);
    }

    BladeBase(double mountAngle, int layer) {
        this.layer = layer;
        this.mountAngle = CyclicPitchMath.normalizeRadians(mountAngle);
    }

    /** 客户端只读服务端标记。/ The client reads the server's metadata flag only. */
    public boolean hasStructure() {
        return clientHasStructure || structure != null && !structure.isEmpty();
    }

    boolean deletable() {
        return !assembled && subLevelId == null && !hasStructure();
    }

    /**
     * 随动叶片与所属机身不能相互推挤。自由约束只屏蔽这对刚体的接触，不锁轴、不加马达。
     * Disable contacts only between the driven blade and its own hull, without locks or motors.
     */
    void filterContacts(PhysicsPipeline pipeline, ServerSubLevel ship, ServerSubLevel blade) {
        if (ship.getUniqueId().equals(carrierId) && (contactFilter == null || contactFilter.isValid())) return;
        releaseContacts();
        var config = new FreeConstraintConfiguration(ship.getMassTracker().getCenterOfMass(),
            blade.getMassTracker().getCenterOfMass(), new Quaterniond());
        carrierId = ship.getUniqueId();
        try {
            contactFilter = pipeline.addConstraint(ship, blade, config);
        } catch (UnsupportedOperationException disabled) {
            // Sable 静态后端没有接触求解。 / The static backend has no contact solver.
            return;
        }
        if (contactFilter != null) contactFilter.setContactsEnabled(false);
    }

    void releaseContacts() {
        if (contactFilter != null && contactFilter.isValid()) contactFilter.remove();
        forgetContacts();
    }

    void onBodyRemoved(UUID id) {
        // Sable 已移除刚体和关联约束，不再查询原生句柄。 / Sable already removed the body and its joints.
        if (id.equals(carrierId) || id.equals(subLevelId)) forgetContacts();
    }

    void forgetContacts() {
        contactFilter = null;
        carrierId = null;
    }

    void unbind() {
        releaseContacts();
        subLevelId = null;
        binding = null;
        renderRoot = null;
        needsPlateMigration = false;
        assembled = false;
    }

    /** 只有模板在三个方向都靠近原点，才允许写入新地块。/ Bound every template axis near its origin. */
    public static boolean validDimensions(BlockPos offset, int sx, int sy, int sz) {
        return offset != null && validAxis(offset.getX(), sx) && validAxis(offset.getY(), sy)
            && validAxis(offset.getZ(), sz);
    }

    private static boolean validAxis(int origin, int length) {
        return length > 0 && length <= MAX_STRUCTURE_AXIS
            && origin > -MAX_STRUCTURE_AXIS && origin <= MAX_STRUCTURE_AXIS - length;
    }

    static int legacySlot(BlockPos offset, ListTag pos) {
        int x = offset.getX() + pos.getInt(0);
        return x >= 0 && x < LEGACY_LENGTH && offset.getY() + pos.getInt(1) == 0
            && offset.getZ() + pos.getInt(2) == 0 ? x : -1;
    }

    /**
     * 原版模板加载器容忍越界坐标和缺失的调色板项，放置前单独校验。
     * <p>Validate positions and palette references before passing the template to vanilla's permissive loader.</p>
     */
    public static boolean validStructure(CompoundTag template, BlockPos offset) {
        return validStructure(template, offset, false);
    }

    // 仅第一次读旧模板时放宽预制件范围，放置、核价只接受原点薄片。
    // Accept the former footprint only during migration. Placement and pricing require the root plate.
    static boolean validStructure(CompoundTag template, BlockPos offset, boolean migrating) {
        if (template == null || template.contains("palettes")) return false;
        ListTag size = template.getList("size", Tag.TAG_INT);
        if (size.size() != 3) return false;
        int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
        if (!validDimensions(offset, sx, sy, sz)) return false;
        ListTag blocks = template.getList("blocks", Tag.TAG_COMPOUND);
        ListTag palette = template.getList("palette", Tag.TAG_COMPOUND);
        if (blocks.isEmpty() || blocks.size() > sx * sy * sz
            || palette.isEmpty() || palette.size() > blocks.size()) return false;
        int plate = -1;
        for (int i = 0; i < palette.size(); i++) {
            CompoundTag entry = palette.getCompound(i);
            String name = entry.getString("Name");
            if (name.isBlank()) return false;
            if (PREFAB_BLOCK.equals(name)) {
                if (plate != -1 || entry.size() != 1) return false;
                plate = i;
            }
        }

        BitSet occupied = new BitSet(sx * sy * sz);
        BitSet used = new BitSet(palette.size());
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag entry = blocks.getCompound(i);
            int state = entry.getInt("state");
            if (!entry.contains("state", Tag.TAG_INT) || state < 0 || state >= palette.size()) return false;
            used.set(state);
            ListTag pos = entry.getList("pos", Tag.TAG_INT);
            if (pos.size() != 3) return false;
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            if (x < 0 || x >= sx || y < 0 || y >= sy || z < 0 || z >= sz) return false;
            int slot = legacySlot(offset, pos);
            if (state == plate) {
                if (slot < 0 || !migrating && slot != 0 || entry.size() != 2) return false;
            } else if (slot == 0 && !migrating) {
                // 根可缺省，但不能用免费薄片覆盖原位载荷。 / An omitted root is safe. Never overwrite cargo.
                return false;
            }
            if (entry.contains("nbt")) {
                if (!entry.contains("nbt", Tag.TAG_COMPOUND)) return false;
                // 活轴承必须先拆离，不能在收起旋翼时复制其配对。
                // A live bearing must be detached before its host blade can be packed.
                if (entry.getCompound("nbt").contains("BearingBody")) return false;
                // 活旋翼必须先自行收起，不能把子级控制权装入外层结构。
                // Retract nested rotors first so a parent template cannot carry a live binding.
                for (Tag child : entry.getCompound("nbt").getList("Bases", Tag.TAG_COMPOUND)) {
                    CompoundTag blade = (CompoundTag) child;
                    if (blade.getBoolean("Assembled") || blade.contains("Uuid")) return false;
                }
            }
            int index = (y * sz + z) * sx + x;
            if (occupied.get(index)) return false;
            occupied.set(index);
        }
        // 未使用的调色板项不能暗示缺失的根存在。 / Unused palette entries cannot stand in for a missing root.
        return used.cardinality() == palette.size();
    }

    /** 写服务端存档，不保留过期结构或打印清单。/ Save without stale live templates or old printing costs. */
    public void save(CompoundTag tag) {
        writeLayout(tag);
        if (assembled && subLevelId != null) {
            tag.putUUID("Uuid", subLevelId);
            if (binding != null) tag.putUUID("Binding", binding);
        } else if (structure != null && !structure.isEmpty()) {
            tag.put("Structure", structure.copy());
            if (invalidOffset != null) tag.put("Offset", invalidOffset.copy());
            else tag.putIntArray("Offset", new int[]{offset.getX(), offset.getY(), offset.getZ()});
        }
    }

    void writeLayout(CompoundTag tag) {
        tag.putDouble("Mount", mountAngle);
        tag.putBoolean("Assembled", assembled);
    }

    static BladeBase readLayout(CompoundTag tag, boolean client, int layer) {
        BladeBase base = new BladeBase(tag.getDouble("Mount"), layer);
        base.assembled = tag.getBoolean("Assembled");
        base.clientHasStructure = client && tag.getBoolean("HasStructure");
        if (client && base.assembled && tag.contains("RenderRoot", Tag.TAG_LONG))
            base.renderRoot = BlockPos.of(tag.getLong("RenderRoot"));
        return base;
    }

    /** 读存档，旧模板未存相对坐标时仍从零点恢复。/ Old templates without an offset still start at zero. */
    public static BladeBase load(CompoundTag tag) {
        return load(tag, 0);
    }

    static BladeBase load(CompoundTag tag, int layer) {
        BladeBase base = readLayout(tag, false, layer);
        if (base.assembled && tag.hasUUID("Uuid")) {
            base.subLevelId = tag.getUUID("Uuid");
            if (tag.hasUUID("Binding")) base.binding = tag.getUUID("Binding");
            base.needsPlateMigration = base.binding != null;
            return base;
        }
        base.unbind();
        if (!tag.getCompound("Structure").isEmpty()) {
            base.structure = tag.getCompound("Structure").copy();
            int[] offset = tag.getIntArray("Offset");
            if (offset.length == 3) base.offset = new BlockPos(offset[0], offset[1], offset[2]);
            else if (tag.contains("Offset")) {
                // 损坏的偏移不能当作旧档的零偏移。 / Preserve corrupt offsets instead of assuming a legacy zero.
                base.invalidOffset = tag.get("Offset").copy();
                base.offset = null;
                return base;
            }
            BladeSnapshot migrated = BladeSnapshot.normalize(base.structure, base.offset, !tag.contains("Offset"));
            if (migrated != null) {
                base.structure = migrated.template();
                base.offset = migrated.offset();
            } else {
                // 旧梁移除后无法安全接回的载荷，保留原始记录。 / Keep the original if migration would split cargo.
                base.structure = tag.getCompound("Structure").copy();
            }
        }
        return base;
    }
}
