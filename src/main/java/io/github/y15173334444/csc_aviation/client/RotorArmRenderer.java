package io.github.y15173334444.csc_aviation.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.block.RotorMount;
import io.github.y15173334444.csc_aviation.rotor.RotorPhysics;
import net.createmod.catnip.render.CachedBuffers;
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

/** 输入轴跟随 Create 动力网，连接臂取两端实际显示位置。
 *  The input follows Create's kinetic network. Each arm follows its two rendered endpoints. */
final class RotorArmRenderer implements BlockEntityRenderer<CyclicRotorBlockEntity> {
    static final PartialModel COLLAR = PartialModel.of(
        ResourceLocation.fromNamespaceAndPath(Aviation.MOD_ID, "block/rotor_input_collar"));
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
        if (level == null || hub.isRemoved()) return;
        // 半轴和带键压环都用输入转速及 Create 的相位，即使桨叶收起或油门为零也要渲染。
        // Match the input shaft's speed and phase even at zero throttle or with all blades retracted.
        var state = hub.getBlockState();
        var solid = buffers.getBuffer(RenderType.solid());
        var outward = RotorMount.outward(state);
        // 半轴原模型指向 +Z，压环位于 -Y 端。 / The half shaft points along +Z and the collar sits at -Y.
        var shaft = CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, state, outward.getOpposite());
        var collar = CachedBuffers.partialFacingVertical(COLLAR, state, outward);
        KineticBlockEntityRenderer.renderRotatingBuffer(hub, shaft, stack, solid, light);
        KineticBlockEntityRenderer.renderRotatingBuffer(hub, collar, stack, solid, light);

        var mc = Minecraft.getInstance();
        if (level != mc.level) return;
        var model = mc.getModelManager().getModel(ARM);
        if (model == mc.getModelManager().getMissingModel()) return;
        var pos = hub.getBlockPos();
        var parent = SableCompanion.INSTANCE.getContaining(level, pos);
        var frame = RotorMount.rotation(state);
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
            // 在桨盘坐标中求角度，横装时连接臂经过正上方也不会翻转。
            // Solve in disk coordinates so a horizontal rotor's arms stay aligned as they pass overhead.
            var pivot = RotorPhysics.center(hub, base.layer);
            frame.transformInverse(end.sub(pivot));
            double length = end.length();
            if (!Double.isFinite(length) || length <= INNER + OUTER || length > 4) continue;
            float yaw = (float) -Math.atan2(end.z, end.x);
            float elevation = (float) Math.atan2(end.y, Math.hypot(end.x, end.z));
            stack.pushPose();
            stack.translate(pivot.x - pos.getX(), pivot.y - pos.getY(), pivot.z - pos.getZ());
            stack.mulPose(new Quaternionf(frame).rotateY(yaw).rotateZ(elevation));
            stack.translate(INNER, -.5, -.5);
            stack.scale((float) (length - INNER - OUTER), 1, 1);
            mc.getBlockRenderer().getModelRenderer().renderModel(stack.last(), buffers.getBuffer(type),
                state, model, 1, 1, 1, light, overlay, ModelData.EMPTY, type);
            stack.popPose();
        }
    }
}
