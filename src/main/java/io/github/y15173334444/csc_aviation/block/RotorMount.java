package io.github.y15173334444.csc_aviation.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaterniond;

import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.FACING;
import static io.github.y15173334444.csc_aviation.block.CyclicRotorBlock.HORIZONTAL;

/**
 * 两种核心及共轴外壳共用安装坐标。局部 +Y 从动力口指向端盖，−Z 沿箭头。
 * Both hubs and the coaxial casing share a frame. Local +Y runs from input to cap, −Z follows the arrow.
 */
public final class RotorMount {
    private RotorMount() {}

    public static Direction outward(BlockState state) {
        return state.getValue(HORIZONTAL) ? state.getValue(FACING) : Direction.UP;
    }

    public static Direction arrow(BlockState state) {
        return state.getValue(HORIZONTAL) ? Direction.UP : state.getValue(FACING);
    }

    public static Quaterniond rotation(BlockState state) {
        return rotation(arrow(state), outward(state));
    }

    // lookAlong 把安装方向变换到观察坐标，取逆得到从桨盘到机身的旋转。
    // Invert the view rotation from lookAlong to map the disk frame into the airframe.
    static Quaterniond rotation(Direction front, Direction axis) {
        return new Quaterniond().lookAlong(front.getStepX(), front.getStepY(), front.getStepZ(),
            axis.getStepX(), axis.getStepY(), axis.getStepZ()).conjugate();
    }

    static BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    static BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }
}
