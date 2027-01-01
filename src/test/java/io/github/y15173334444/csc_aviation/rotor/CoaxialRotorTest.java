package io.github.y15173334444.csc_aviation.rotor;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 两层独立控制与共享布局。 / Independent controls and shared disk layout. */
class CoaxialRotorTest {
    private static RotorControl command(float rpm, float pitch, float yawRpm, float yawPitch) {
        return new RotorControl(1, 0, 10, pitch, rpm, 0, RotorControl.Mode.RPM, false, yawRpm, yawPitch);
    }

    @Test void combinedYawPreservesCyclicAndAddsBothLoads() {
        var drive = new RotorDrive(true);
        var raw = command(100, 35, 1, 1);
        assertTrue(drive.accept(raw));
        assertEquals(80, drive.actualRpm(0, true, 8, false));
        assertEquals(-120, drive.actualRpm(1, true, 8, false));
        assertEquals(35, drive.control(0).pitchAt(Math.PI / 2));
        assertEquals(-35, drive.control(1).pitchAt(Math.PI / 2));
        assertEquals(12, drive.stress(8) * 8, 1e-5);
        var single = new RotorDrive();
        assertTrue(single.accept(raw));
        assertEquals(100, single.actualRpm(true, 8, false));
        assertEquals(35, single.control().basePitchDeg());
        assertEquals(6, single.stress(8) * 8, 1e-5);
        drive.beginEvaluation();
        drive.finishEvaluation();
        for (int i = 0; i < 2; i++) assertSame(RotorControl.IDLE, drive.control(i));
    }

    @Test void symmetricReverseAndIndependentSpeedLimits() {
        var drive = new RotorDrive(true);
        for (float speed : new float[]{-512, -76, 0, 76, 512}) {
            for (float yaw : new float[]{-2, -.5f, 0, .3f, 1, Float.NaN}) {
                drive.accept(command(speed, 85, yaw, -yaw));
                float y = Float.isFinite(yaw) ? Math.clamp(yaw, -1f, 1f) : 0;
                for (int layer = 0; layer < 2; layer++) {
                    int sign = layer == 0 ? 1 : -1;
                    assertEquals(Math.clamp(sign * speed - Math.abs(speed) * y * .2f, -512f, 512f),
                        drive.actualRpm(layer, true, 16, false), .0001f);
                    assertEquals(Math.clamp(sign * 85 + 10 * y, -90f, 90f), drive.control(layer).basePitchDeg());
                    assertEquals(0, drive.actualRpm(layer, false, 16, false));
                    assertEquals(0, drive.actualRpm(layer, true, 16, true));
                }
            }
        }
    }

    @Test void sharedCountAndPairedDeletionPreserveBothDisks() {
        var manager = new RotorBaseManager(null, 4, true);
        var low = manager.layer(0).getFirst();
        var high = manager.layer(1).getFirst();
        for (int n : new int[]{1, 3, 8, 5, 2, 4}) {
            assertTrue(manager.ensureCount(n));
            assertEquals(n * 2, manager.bases().size());
            assertSame(low, manager.layer(0).getFirst());
            assertSame(high, manager.layer(1).getFirst());
            for (int i = 0; i < 2 * n; i++) {
                var base = manager.bases().get(i);
                assertEquals(i / n, base.layer);
                assertEquals(Math.PI * (2 * (i % n) + i / n) / n, base.mountAngle, 1e-12);
            }
        }
        assertTrue(manager.setMountAngle(7, .25));
        var last = manager.layer(1).getLast();
        last.assembled = true;
        assertFalse(manager.ensureCount(2));
        assertFalse(manager.deleteBase(3));
        assertEquals(4, manager.count());
        assertEquals(.25, last.mountAngle);
        last.assembled = false;
        assertTrue(manager.deleteBase(7));
        assertEquals(3, manager.count());
        assertFalse(manager.bases().contains(last));
    }

    @Test void sixteenBladesSurviveStorageAndSyncWithoutDuplicatingBindings() {
        var manager = new RotorBaseManager(null, 8, true);
        assertTrue(manager.setMountAngle(15, .75));
        var safe = new CompoundTag();
        manager.save(safe);
        var printed = new CompoundTag();
        assertTrue(manager.copyPrintableLayout(printed, safe));
        assertEquals(safe, printed);
        var slots = safe.getList("Bases", Tag.TAG_COMPOUND);
        UUID id = UUID.randomUUID();
        for (int i : new int[]{0, 8}) {
            slots.getCompound(i).putBoolean("Assembled", true);
            slots.getCompound(i).putUUID("Uuid", id);
        }
        manager.load(safe);
        assertEquals(8, manager.count());
        assertTrue(manager.layer(0).getFirst().assembled);
        assertFalse(manager.layer(1).getFirst().assembled);
        var packet = new CompoundTag();
        manager.writeClient(packet);
        var client = new RotorBaseManager(null, 4, true);
        client.loadClient(packet);
        assertEquals(8, client.count());
        assertEquals(.75, client.layer(1).getLast().mountAngle);
        assertEquals(1, client.layer(1).getLast().layer);
        assertNull(client.layer(0).getFirst().subLevelId);
        assertTrue(client.layer(0).getFirst().assembled);
    }
}
