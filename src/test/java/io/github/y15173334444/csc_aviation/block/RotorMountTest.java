package io.github.y15173334444.csc_aviation.block;

import net.minecraft.core.Direction;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RotorMountTest {
    private static Vector3d unit(Direction direction) {
        return new Vector3d(direction.getStepX(), direction.getStepY(), direction.getStepZ());
    }

    @Test void wallMountsKeepTheArrowUpAndZeroPhaseToTheViewersRight() {
        for (var axis : Direction.Plane.HORIZONTAL) {
            var frame = RotorMount.rotation(Direction.UP, axis);
            assertEquals(0, frame.transform(unit(Direction.UP)).distance(unit(axis)), 1e-12);
            assertEquals(0, frame.transform(unit(Direction.NORTH)).distance(unit(Direction.UP)), 1e-12);
            assertEquals(0, frame.transform(unit(Direction.EAST)).distance(unit(axis.getCounterClockWise())), 1e-12);
        }
    }

    @Test void uprightMountsPreserveTheOldCompassAndPhase() {
        for (var arrow : Direction.Plane.HORIZONTAL) {
            var frame = RotorMount.rotation(arrow, Direction.UP);
            assertEquals(0, frame.transform(unit(Direction.UP)).distance(unit(Direction.UP)), 1e-12);
            assertEquals(0, frame.transform(unit(Direction.NORTH)).distance(unit(arrow)), 1e-12);
            assertEquals(0, frame.transform(unit(Direction.EAST)).distance(unit(arrow.getClockWise())), 1e-12);
        }
    }
}
