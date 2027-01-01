package io.github.y15173334444.csc_aviation.network;

import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.VarInt;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 侧栏操作包（C→S），包括底座数量、组装/收起、安装角和删除。
 * 服务端校验 64 格范围和方块实体类型后处理。
 *
 * <p>Sidebar actions (C→S) cover base count, assembly, retraction, azimuth and deletion.
 * The server checks the 64-block range and block-entity type.</p>
 *
 * @param pos 核心坐标 / the hub position
 * @param action 操作 / the action
 * @param index 单片 0–7 下、8–15 上，整层操作传层号，-1 表示整机 / fixed disk slots, disk number or -1 for all
 * @param value 数量或角度（弧度）/ count or azimuth in radians
 */
public record RotorActionPacket(BlockPos pos, Action action, int index, float value)
        implements CustomPacketPayload {

    /** 固定网络编号，已删除的 5 不再使用，防止旧包误触发整层操作。
     *  Keep stable wire IDs. Retire 5 so stale packets cannot trigger a layer action. */
    public enum Action {
        /** 设置底座数量。/ Set the base count. */
        SET_COUNT(0),
        /** 组装（index = -1 = 全部）/ assemble (index = -1 = all). */
        ASSEMBLE(1),
        /** 收起（index = -1 = 全部）/ retract (index = -1 = all). */
        RETRACT(2),
        /** 删除（仅无结构且未组装）/ delete (structure-free and retracted only). */
        DELETE(3),
        /** 安装方位角（弧度）。/ Mount azimuth in radians. */
        ANGLE(4),
        /** 组装指定层。 / Assemble one layer. */
        ASSEMBLE_LAYER(6),
        /** 收起指定层。 / Retract one layer. */
        RETRACT_LAYER(7);

        private final int wireId;

        Action(int wireId) { this.wireId = wireId; }

        private static Action fromWireId(int id) {
            for (Action action : values())
                if (action.wireId == id) return action;
            throw new DecoderException("Unknown rotor action " + id);
        }
    }

    /** 包类型。/ the payload type. */
    public static final Type<RotorActionPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(Aviation.MOD_ID, "rotor_action"));

    /** 线缆编解码。/ the wire codec. */
    public static final StreamCodec<ByteBuf, RotorActionPacket> CODEC = new StreamCodec<>() {
        @Override
        public RotorActionPacket decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            Action action = Action.fromWireId(VarInt.read(buf));
            int index = VarInt.read(buf);
            return new RotorActionPacket(pos, action, index, buf.readFloat());
        }

        @Override
        public void encode(ByteBuf buf, RotorActionPacket pkt) {
            BlockPos.STREAM_CODEC.encode(buf, pkt.pos);
            VarInt.write(buf, pkt.action.wireId);
            VarInt.write(buf, pkt.index);
            buf.writeFloat(pkt.value);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static boolean valid(Action action, int index, float value, int count) {
        return valid(action, index, value, count, false);
    }

    static boolean valid(Action action, int index, float value, int count, boolean coaxial) {
        if (action == null || !Float.isFinite(value)) return false;
        boolean one = index >= 0 && index < count || coaxial
            && index >= RotorBaseManager.MAX_BASES && index < RotorBaseManager.MAX_BASES + count;
        return switch (action) {
            case SET_COUNT -> index == 0 && value == Math.rint(value)
                && value >= 1 && value <= RotorBaseManager.MAX_BASES;
            case ASSEMBLE, RETRACT -> index == -1 || one;
            case ASSEMBLE_LAYER, RETRACT_LAYER -> coaxial && (index == 0 || index == 1);
            case DELETE -> one;
            case ANGLE -> one && Math.abs(value) <= (float) Math.PI;
        };
    }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var player = ctx.player();
            if (!(player.level() instanceof ServerLevel level) || player.isSpectator()
                || !player.mayBuild() || level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)
                || !level.mayInteract(player, pos)) return;
            double distanceSq = dev.ryanhcode.sable.companion.SableCompanion.INSTANCE
                .distanceSquaredWithSubLevels(level,
                    new org.joml.Vector3d(player.getX(), player.getY(), player.getZ()),
                    new org.joml.Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
            if (!Double.isFinite(distanceSq) || distanceSq > 64 * 64) return;
            if (!(level.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub)
                || !valid(action, index, value, hub.baseCount(), hub.isCoaxial())) return;
            var bases = hub.bases();
            // 上层在包中固定从 8 开始，避免并发调整数量把操作投到另一层。
            // The upper disk always starts at wire slot eight, even during concurrent resizes.
            int slot = index < RotorBaseManager.MAX_BASES ? index : index - RotorBaseManager.MAX_BASES + hub.baseCount();
            boolean ok = switch (action) {
                case SET_COUNT -> bases.ensureCount((int) value);
                case ASSEMBLE -> index == -1 ? bases.assembleAll(level) : bases.assemble(slot, level);
                case RETRACT -> index == -1 ? bases.retractAll(level) : bases.retract(slot, level);
                case ASSEMBLE_LAYER -> bases.assembleLayer(index, level);
                case RETRACT_LAYER -> bases.retractLayer(index, level);
                case DELETE -> bases.deleteBase(slot);
                case ANGLE -> bases.setMountAngle(slot, value);
            };
            // 拒绝也回送实际布局，撤销客户端滑块预览。 / Reconcile a rejected slider preview too.
            if (!ok) {
                String key = switch (action) {
                    case ASSEMBLE, ASSEMBLE_LAYER -> "rotor_assemble_failed";
                    case RETRACT, RETRACT_LAYER -> "rotor_retract_failed";
                    default -> "rotor_layout_locked";
                };
                player.displayClientMessage(Component.translatable("message.csc_aviation." + key), true);
            }
            if (action == Action.ANGLE) hub.settingsChanged();
            else hub.layoutChanged();
        });
    }
}
