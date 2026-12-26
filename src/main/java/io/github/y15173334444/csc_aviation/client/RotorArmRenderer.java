package io.github.y15173334444.csc_aviation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.rotor.RotorPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** 连接臂取两端实际显示位置，无独立时钟或物理体。
 *  Visual links follow the two rendered endpoints without a separate clock or body. */
final class RotorArmRenderer implements BlockEntityRenderer<CyclicRotorBlockEntity> {
    static final ModelResourceLocation ARM = ModelResourceLocation.standalone(
        ResourceLocation.fromNamespaceAndPath(Aviation.MOD_ID, "block/rotor_arm"));
    private static final double INNER = 5.0 / 16;
    private static final double OUTER = 1.0 / 16;

    RotorArmRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public AABB getRenderBoundingBox(CyclicRotorBlockEntity hub) {
        return new AABB(hub.getBlockPos()).inflate(3);
    }

    @Override
    public void render(CyclicRotorBlockEntity hub, float partialTick, PoseStack stack,
                       MultiBufferSource buffers, int light, int overlay) {
        var level = hub.getLevel();
        var mc = Minecraft.getInstance();
        if (level == null || level != mc.level || hub.isRemoved()) return;
        var model = mc.getModelManager().getModel(ARM);
        if (model == mc.getModelManager().getMissingModel()) return;
        var pos = hub.getBlockPos();
        var parent = SableCompanion.INSTANCE.getContaining(level, pos);
        var type = RenderType.cutoutMipped();
        for (var base : hub.bases().bases()) {
            var anchor = base.renderRoot();
            if (!base.assembled || anchor == null) continue;
            var child = SableCompanion.INSTANCE.getContaining(level, anchor);
            if (!(child instanceof ClientSubLevel blade) || blade == parent || blade.isRemoved()
                || !anchor.equals(blade.getPlot().getCenterBlock())) continue;
            // 先用双精度回到核心地块，再转为模型局部坐标，避免远端地块的浮点抖动。
            // Convert the interpolated root to the hub plot in double precision before rendering.
            var end = blade.renderPose(partialTick).transformPosition(RotorPhysics.plateCenter(anchor), new Vector3d());
            if (parent instanceof ClientSubLevel carrier)
                end = carrier.renderPose(partialTick).transformPositionInverse(end, new Vector3d());
            double height = hub.rotorHeight(base.layer);
            end.sub(pos.getX() + .5, pos.getY() + height, pos.getZ() + .5);
            double length = end.length();
            if (!Double.isFinite(length) || length <= INNER + OUTER || length > 4) continue;
            float yaw = (float) -Math.atan2(end.z, end.x);
            float elevation = (float) Math.atan2(end.y, Math.hypot(end.x, end.z));
            stack.pushPose();
            stack.translate(.5, height, .5);
            stack.mulPose(new Quaternionf().rotateY(yaw).rotateZ(elevation));
            stack.translate(INNER, -.5, -.5);
            stack.scale((float) (length - INNER - OUTER), 1, 1);
            mc.getBlockRenderer().getModelRenderer().renderModel(stack.last(), buffers.getBuffer(type),
                hub.getBlockState(), model, 1, 1, 1, light, overlay, ModelData.EMPTY, type);
            stack.popPose();
        }
    }
}
