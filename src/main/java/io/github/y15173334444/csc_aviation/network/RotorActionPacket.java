package io.github.y15173334444.csc_aviation.network;

import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.VarInt;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 侧栏「旋翼核心」设置页的操作包（C→S）：底座数量、组装/收起、移动、删除。服务端按
 * 64 格距离门与方块实体类型校验后落到 {@link io.github.y15173334444.csc_aviation.rotor.RotorBaseManager}。
 *
 * <p>The sidebar rotor-settings action packet (C→S): base count, assemble/retract, move and
 * delete. The server gates on a 64-block distance and the block-entity type, then applies
 * to the base manager.</p>
 *
 * @param pos 核心坐标 / the hub position
 * @param action 操作 / the action
 * @param index 底座序位（-1 = 全部，用于组装/收起）/ the base index (-1 = all, for assemble/retract)
 * @param a 第一参数（数量 / 半径 / 角度弧度）/ the first argument (count / radius / angle radians)
 * @param b 第二参数（角度弧度）/ the second argument (angle radians)
 */
public record RotorActionPacket(BlockPos pos, Action action, int index, float a, float b)
        implements CustomPacketPayload {

    /** 操作类型。/ the action kind. */
    public enum Action {
        /** 设置底座数量（a = 数量）/ set the base count (a = count). */
        SET_COUNT,
        /** 组装（index &lt; 0 = 全部）/ assemble (index &lt; 0 = all). */
        ASSEMBLE,
        /** 收起（index &lt; 0 = 全部）/ retract (index &lt; 0 = all). */
        RETRACT,
        /** 删除（仅无结构且未组装）/ delete (structure-free and retracted only). */
        DELETE,
        /** 移动（a = 半径，b = 安装方位角弧度）/ move (a = radius, b = mount azimuth radians). */
        MOVE
    }

    /** 包类型。/ the payload type. */
    public static final Type<RotorActionPacket> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(Aviation.MOD_ID, "rotor_action"));

    /** 线缆编解码。/ the wire codec. */
    public static final StreamCodec<ByteBuf, RotorActionPacket> CODEC = new StreamCodec<>() {
        @Override
        public RotorActionPacket decode(ByteBuf buf) {
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            int ordinal = VarInt.read(buf);
            Action[] actions = Action.values();
            Action action = ordinal >= 0 && ordinal < actions.length ? actions[ordinal] : Action.SET_COUNT;
            int index = VarInt.read(buf);
            return new RotorActionPacket(pos, action, index, buf.readFloat(), buf.readFloat());
        }

        @Override
        public void encode(ByteBuf buf, RotorActionPacket pkt) {
            BlockPos.STREAM_CODEC.encode(buf, pkt.pos);
            VarInt.write(buf, pkt.action.ordinal());
            VarInt.write(buf, pkt.index);
            buf.writeFloat(pkt.a);
            buf.writeFloat(pkt.b);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** 服务端处理：距离门 + 类型门 + 落管理器。/ Server handling: the distance and type
     *  gates, then the manager.
     *  @param ctx 包上下文 / the payload context */
    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var player = ctx.player();
            if (!(player.level() instanceof ServerLevel level)) return;
            // 距离门按 Sable 的世界距离算：底座/核心可能在子级里（plot 坐标离玩家两千万格）。
            // The gate uses Sable's world distance: a hub inside a sub-level sits at plot
            // coordinates (20M blocks from the player in raw terms).
            double distanceSq = dev.ryanhcode.sable.companion.SableCompanion.INSTANCE
                .distanceSquaredWithSubLevels(level,
                    new org.joml.Vector3d(player.getX(), player.getY(), player.getZ()),
                    new org.joml.Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
            if (distanceSq > 64.0 * 64.0) {
                org.slf4j.LoggerFactory.getLogger("csc_aviation").warn(
                    "[aviation] action {} rejected: distance^2 {} at {}", action, distanceSq, pos);
                return;
            }
            if (!(level.getBlockEntity(pos) instanceof CyclicRotorBlockEntity hub)) {
                org.slf4j.LoggerFactory.getLogger("csc_aviation")
                    .warn("[aviation] action {} rejected: no rotor hub at {}", action, pos);
                return;
            }
            org.slf4j.LoggerFactory.getLogger("csc_aviation")
                .info("[aviation] action {} idx={} a={} b={} at {}", action, index, a, b, pos);
            var bases = hub.bases();
            switch (action) {
                case SET_COUNT -> hub.setBaseCount(Math.round(a));
                case ASSEMBLE -> {
                    if (index < 0) bases.assembleAll(level);
                    else bases.assemble(index, level);
                }
                case RETRACT -> {
                    if (index < 0) bases.retractAll(level);
                    else bases.retract(index, level);
                }
                case DELETE -> bases.deleteBase(index);
                case MOVE -> bases.moveBase(index, a, b);
            }
            level.sendBlockUpdated(pos, hub.getBlockState(), hub.getBlockState(), 3);
        });
    }
}
