package io.github.y15173334444.csc_aviation.node;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NodeInputsTest {
    @Test void emptyTargetsOnlyTheHost() {
        var home = new BlockPos(10, 4, 3);
        assertSame(home, NodeInputs.resolveTarget(" ", home));
        assertSame(home, NodeInputs.resolveTarget(null, home));
        assertNull(NodeInputs.resolveTarget("x y z", home));
        assertNull(NodeInputs.resolveTarget("0, 0, 0,", home));
        assertNull(NodeInputs.resolveTarget("1 2 " + "3".repeat(100), home));
    }

    @Test void coordinatesAcceptSpacesTabsAndCommas() {
        var pos = new BlockPos(-3800000, -63, 400000);
        assertEquals(pos, NodeInputs.parsePos(" -3800000\t-63 400000 "));
        assertEquals(pos, NodeInputs.parsePos("-3800000, -63, 400000"));
    }
}
