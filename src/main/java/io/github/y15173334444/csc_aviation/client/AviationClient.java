package io.github.y15173334444.csc_aviation.client;

import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import io.github.y15173334444.csc_aviation.network.RotorActionPacket;
import io.github.y15173334444.csc_aviation.rotor.BladeBase;
import io.github.y15173334444.csc_aviation.rotor.CyclicPitchMath;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanel;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanels;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsUi;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import io.github.y15173334444.csc_aviation.network.RotorActionPacket.Action;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 在 CSC 的方块侧栏登记旋翼和物理轴承设置页。页面读取已同步的设置，
 * 通过 {@link RotorActionPacket} 将操作发给服务端校验和执行。
 *
 * <p>Register rotor and bearing panels in the CSC block sidebar. Panels read synchronized
 * settings and send actions via {@link RotorActionPacket} for the server to validate and apply.</p>
 */
@EventBusSubscriber(modid = Aviation.MOD_ID, value = Dist.CLIENT)
public final class AviationClient {

    private AviationClient() {}

    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(ModelResourceLocation.standalone(RotorArmRenderer.COLLAR.modelLocation()));
        event.register(RotorArmRenderer.ARM);
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Aviation.CYCLIC_ROTOR_BE.get(), RotorArmRenderer::new);
        event.registerBlockEntityRenderer(Aviation.PHYSICS_BEARING_BE.get(), BearingRenderer::new);
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            BlockSettingsPanels.register(Aviation.PHYSICS_BEARING.getId().toString(), new BearingPanel());
            BlockSettingsPanels.register(Aviation.CYCLIC_ROTOR.getId().toString(), new RotorPanel(false));
            BlockSettingsPanels.register(Aviation.COAXIAL_ROTOR.getId().toString(), new RotorPanel(true));
        });
    }

    private static void send(BlockPos pos, Action action, int index, float value) {
        PacketDistributor.sendToServer(new RotorActionPacket(pos, action, index, value));
    }

    private static String label(String key, Object... args) {
        return Component.translatable("gui.csc_aviation.rotor." + key, args).getString();
    }

    // 轴承出片和脱离由方块生命周期管理，侧栏只负责远程控制授权。
    // Placement and breaking own the plate lifecycle. The panel only grants remote access.
    private static final class BearingPanel implements BlockSettingsPanel {
        @Override public String title() {
            return Component.translatable("block.csc_aviation.physics_bearing").getString();
        }

        @Override public long revision(BlockSettingsContext context) {
            return context.blockEntity() instanceof PhysicsBearingBlockEntity hub ? hub.panelRevision() : -1;
        }

        @Override public void build(BlockSettingsContext context, BlockSettingsUi ui) {
            if (context.blockEntity() instanceof PhysicsBearingBlockEntity hub)
                ui.toggle(label("remote"), hub.remoteEnabled(),
                    enabled -> send(context.pos(), Action.REMOTE_CONTROL, 0, enabled ? 1 : 0));
        }
    }

    private static final class RotorPanel implements BlockSettingsPanel {
        // 选中项只属于本地视图，布局和操作结果只认服务端。
        // Only the selection is local. Layout and action results come from the server.
        // 早期 1.3.0 主仓只提供普通行。 / Earlier 1.3.0 hosts support only standard rows.
        private static final boolean HAS_WIDGETS = java.util.Arrays.stream(BlockSettingsUi.class.getMethods())
            .anyMatch(method -> method.getName().equals("widget"));
        private final boolean coaxial;
        private BlockPos lastHub;
        private int layer;
        private int selected;

        RotorPanel(boolean coaxial) {
            this.coaxial = coaxial;
        }

        @Override public String title() { return label(coaxial ? "coaxial" : "title"); }

        @Override public long revision(BlockSettingsContext context) {
            if (!(context.blockEntity() instanceof CyclicRotorBlockEntity hub)) return -1;
            return hub.panelRevision() * 16 + layer * RotorBaseManager.MAX_BASES + selected;
        }

        @Override
        public void build(BlockSettingsContext context, BlockSettingsUi ui) {
            if (!(context.blockEntity() instanceof CyclicRotorBlockEntity hub)) {
                ui.button(label("unavailable"), () -> {});
                return;
            }
            BlockPos pos = context.pos();
            if (!pos.equals(lastHub)) {
                lastHub = pos;
                layer = 0;
                selected = 0;
            }
            ui.toggle(label("remote"), hub.remoteEnabled(), v -> send(pos, Action.REMOTE_CONTROL, 0, v ? 1 : 0));
            ui.slider(label(coaxial ? "count_per_layer" : "count"), 1, RotorBaseManager.MAX_BASES, 1, hub.baseCount(),
                v -> send(pos, Action.SET_COUNT, 0, Math.round(v)));
            ui.button(label("assemble_all"), () -> send(pos, Action.ASSEMBLE, -1, 0));
            ui.button(label("retract_all"), () -> send(pos, Action.RETRACT, -1, 0));
            ui.separator();
            int disk = layer;
            if (coaxial) {
                String diskLabel = disk == 0 ? "lower" : "upper";
                if (hub.getBlockState().getValue(CyclicRotorBlock.HORIZONTAL))
                    diskLabel = disk == 0 ? "input_disk" : "outer_disk";
                ui.button(label(diskLabel), () -> {
                    layer = 1 - disk;
                    selected = 0;
                });
                ui.button(label("assemble_layer"), () -> send(pos, Action.ASSEMBLE_LAYER, disk, 0));
                ui.button(label("retract_layer"), () -> send(pos, Action.RETRACT_LAYER, disk, 0));
            }
            var bases = hub.bases().layer(disk);
            int count = bases.size();
            if (count == 0) return;
            selected = Math.clamp(selected, 0, count - 1);
            if (!HAS_WIDGETS) {
                for (int i = 0; i < count; i++) controls(ui, hub, bases.get(i), i);
                return;
            }
            ui.widget(105, (x, y, width, height) ->
                new BladeSelector(x, y, width, height, bases, selected, choice -> selected = choice));
            BladeBase base = bases.get(selected);
            String status = label(base.assembled ? "assembled" : "retracted");
            String payload = base.hasStructure() ? " · " + label("has_structure") : "";
            ui.button(label("blade", selected + 1) + " · " + status + payload + "  ▶",
                () -> selected = (selected + 1) % count);
            controls(ui, hub, base, selected);
        }

        private static void controls(BlockSettingsUi ui, CyclicRotorBlockEntity hub, BladeBase base, int index) {
            BlockPos pos = hub.getBlockPos();
            int slot = base.layer * RotorBaseManager.MAX_BASES + index;
            Action action = base.assembled ? Action.RETRACT : Action.ASSEMBLE;
            ui.button(label(base.assembled ? "retract" : "assemble", index + 1),
                () -> send(pos, action, slot, 0));
            float degrees = CyclicPitchMath.mountAngleForSlider(base.mountAngle);
            ui.slider(label("angle", index + 1), -180, 180, 5, degrees,
                v -> send(pos, Action.ANGLE, slot, CyclicPitchMath.mountAngleForPacket(v)));
            if (hub.bases().canDelete(base.layer * hub.baseCount() + index))
                ui.button(label(hub.isCoaxial() ? "delete_pair" : "delete", index + 1),
                    () -> send(pos, Action.DELETE, slot, 0));
        }
    }
}
