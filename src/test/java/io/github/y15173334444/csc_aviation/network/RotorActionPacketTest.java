package io.github.y15173334444.csc_aviation.network;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.VarInt;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.github.y15173334444.csc_aviation.network.RotorActionPacket.Action.*;
import static io.github.y15173334444.csc_aviation.network.RotorActionPacket.valid;
import static org.junit.jupiter.api.Assertions.*;

class RotorActionPacketTest {
    @Test void diskSlotsNeverCrossLayersAfterResize() {
        assertTrue(valid(ASSEMBLE_LAYER, 1, 0, 4, true));
        assertTrue(valid(RETRACT_LAYER, 0, 0, 4, true));
        assertFalse(valid(ASSEMBLE_LAYER, 0, 0, 4, false));
        assertFalse(valid(RETRACT_LAYER, 2, 0, 4, true));
        assertFalse(valid(ANGLE, 4, 0, 4, true));
        assertFalse(valid(ANGLE, 8, 0, 8, false));
        assertTrue(valid(ANGLE, 8, 0, 1, true));
        assertTrue(valid(DELETE, 11, 0, 4, true));
        assertFalse(valid(DELETE, 11, 0, 3, true));
        assertFalse(valid(ASSEMBLE, Integer.MAX_VALUE, 0, 8, true));
        assertTrue(valid(ASSEMBLE, 15, 0, 8, true));
    }

    @Test void validatesRangesAndAllBladeSentinel() {
        assertTrue(valid(ASSEMBLE, -1, 0, 4));
        assertTrue(valid(RETRACT, 3, 0, 4));
        assertFalse(valid(DELETE, -1, 0, 4));
        assertFalse(valid(DELETE, 4, 0, 4));
        assertFalse(valid(SET_COUNT, 0, 1.2f, 4));
        assertFalse(valid(SET_COUNT, 0, 9, 4));
        assertTrue(valid(SET_COUNT, 0, 8, 4));
        assertFalse(valid(ANGLE, 0, Float.NaN, 4));
        assertFalse(valid(ANGLE, 0, 3.15f, 4));
        assertFalse(valid(ANGLE, 4, 0, 4));
        assertTrue(valid(ANGLE, 0, (float) -Math.PI, 4));
    }

    @Test void anglePacketCarriesOneValue() {
        var buf = Unpooled.buffer();
        try {
            var packet = new RotorActionPacket(BlockPos.ZERO, ANGLE, 7, -0.75f);
            RotorActionPacket.CODEC.encode(buf, packet);
            buf.markReaderIndex();
            assertEquals(packet.pos(), BlockPos.STREAM_CODEC.decode(buf));
            assertEquals(4, VarInt.read(buf));
            assertEquals(packet.index(), VarInt.read(buf));
            assertEquals(Float.BYTES, buf.readableBytes());
            buf.resetReaderIndex();
            assertEquals(packet, RotorActionPacket.CODEC.decode(buf));
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }

    @Test void survivingActionsKeepTheirOriginalWireIds() {
        var expected = Map.of(SET_COUNT, 0, ASSEMBLE, 1, RETRACT, 2, DELETE, 3, ANGLE, 4,
            ASSEMBLE_LAYER, 6, RETRACT_LAYER, 7);
        var buf = Unpooled.buffer();
        try {
            expected.forEach((action, id) -> {
                var packet = new RotorActionPacket(BlockPos.ZERO, action, 0, 1);
                RotorActionPacket.CODEC.encode(buf.clear(), packet);
                BlockPos.STREAM_CODEC.decode(buf);
                assertEquals(id.intValue(), VarInt.read(buf));
                assertEquals(packet, RotorActionPacket.CODEC.decode(buf.readerIndex(0)));
            });
        } finally {
            buf.release();
        }
    }

    @Test void rejectsRetiredAndUnknownActionsInsteadOfOperatingOnBlades() {
        var buf = Unpooled.buffer();
        try {
            for (int id : new int[]{5, 999, -1}) {
                BlockPos.STREAM_CODEC.encode(buf.clear(), BlockPos.ZERO);
                VarInt.write(buf, id);
                VarInt.write(buf, 0);
                buf.writeFloat(1);
                assertThrows(DecoderException.class, () -> RotorActionPacket.CODEC.decode(buf));
            }
        } finally {
            buf.release();
        }
    }
}
