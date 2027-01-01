package io.github.y15173334444.csc_aviation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlock;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** 仅输入半轴和压环跟随 Create 的相位。输出薄片由 Sable 的真实姿态绘制。
 *  Only the input shaft and collar follow Create's phase. Sable renders the physical output plate. */
final class BearingRenderer implements BlockEntityRenderer<PhysicsBearingBlockEntity> {
    BearingRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(PhysicsBearingBlockEntity hub, float partialTick, PoseStack stack,
                       MultiBufferSource buffers, int light, int overlay) {
        if (hub.getLevel() == null || hub.isRemoved()) return;
        var state = hub.getBlockState();
        var outward = state.getValue(PhysicsBearingBlock.FACING);
        var solid = buffers.getBuffer(RenderType.solid());
        var shaft = CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, state, outward.getOpposite());
        var collar = CachedBuffers.partialFacingVertical(RotorArmRenderer.COLLAR, state, outward);
        KineticBlockEntityRenderer.renderRotatingBuffer(hub, shaft, stack, solid, light);
        KineticBlockEntityRenderer.renderRotatingBuffer(hub, collar, stack, solid, light);
    }
}
