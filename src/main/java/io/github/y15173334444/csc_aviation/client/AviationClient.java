package io.github.y15173334444.csc_aviation.client;

import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.network.RotorActionPacket;
import io.github.y15173334444.csc_aviation.rotor.BladeBase;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsContext;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanel;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsPanels;
import io.github.y15173334444.create_schematic_compute.api.client.BlockSettingsUi;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 客户端接线：把「旋翼核心」设置页登记进 CSC 侧栏的「方块」板块（客户端专用；专用服务器
 * 不加载本类）。页面读客户端 BE 的底座元数据（数量/组装态/半径/角度），操作经
 * {@link RotorActionPacket} 发服务端权威落地。
 *
 * <p>Client wiring: registers the "Rotor" settings page into CSC's sidebar Block section
 * (client-only; a dedicated server never loads this class). The page reads the client BE's
 * base metadata (count / assembled / radius / angle) and sends operations through
 * {@link RotorActionPacket} for server-authoritative application.</p>
 */
@EventBusSubscriber(modid = Aviation.MOD_ID, value = Dist.CLIENT)
public final class AviationClient {

    private static final org.slf4j.Logger LOGGER =
        org.slf4j.LoggerFactory.getLogger("csc_aviation");

    private AviationClient() {}

    /** 客户端初始化期登记设置页。/ Registers the settings page at client setup.
     *  @param event 客户端 setup 事件 / the client setup event */
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            String blockId = Aviation.CYCLIC_ROTOR.getId().toString();
            LOGGER.info("[aviation] registering rotor panel for block id {}", blockId);
            BlockSettingsPanels.register(blockId, new RotorPanel());
        });
    }

    private static void send(net.minecraft.core.BlockPos pos, RotorActionPacket.Action action,
                             int index, float a, float b) {
        LOGGER.info("[aviation] send {} idx={} a={} b={} at {}", action, index, a, b, pos);
        PacketDistributor.sendToServer(new RotorActionPacket(pos, action, index, a, b));
    }

    /** 「旋翼核心」页：数量滑块、全体组装/收起、逐底座的组装toggle/半径/角度/删除。
     *  The rotor page: the count slider, assemble/retract all, and per-base toggle / radius /
     *  angle / delete.
     */
    private static final class RotorPanel implements BlockSettingsPanel {

        @Override
        public String title() {
            return Component.translatable("gui.csc_aviation.rotor.title").getString();
        }

        @Override
        public void build(BlockSettingsContext context, BlockSettingsUi ui) {
            if (!(context.blockEntity() instanceof CyclicRotorBlockEntity hub)) {
                LOGGER.warn("[aviation] panel build without a rotor hub: pos={} be={}",
                    context.pos(), context.blockEntity());
                ui.button(Component.translatable("gui.csc_aviation.rotor.unavailable").getString(), () -> { });
                return;
            }
            LOGGER.info("[aviation] panel build: pos={} bases={}", context.pos(), hub.bases().count());
            var pos = context.pos();
            ui.slider(Component.translatable("gui.csc_aviation.rotor.count").getString(),
                1f, RotorBaseManager.MAX_BASES, 1f, hub.baseCount(),
                v -> send(pos, RotorActionPacket.Action.SET_COUNT, 0, (float) Math.round(v), 0f));
            ui.button(Component.translatable("gui.csc_aviation.rotor.assemble_all").getString(),
                () -> send(pos, RotorActionPacket.Action.ASSEMBLE, -1, 0f, 0f));
            ui.button(Component.translatable("gui.csc_aviation.rotor.retract_all").getString(),
                () -> send(pos, RotorActionPacket.Action.RETRACT, -1, 0f, 0f));
            ui.separator();

            var bases = hub.bases().bases();
            for (int i = 0; i < bases.size(); i++) {
                BladeBase base = bases.get(i);
                final int index = i;
                String state = Component.translatable(base.assembled
                    ? "gui.csc_aviation.rotor.assembled"
                    : "gui.csc_aviation.rotor.retracted").getString();
                String structure = base.hasStructure()
                    ? " · " + Component.translatable("gui.csc_aviation.rotor.has_structure").getString()
                    : "";
                ui.button(Component.translatable("gui.csc_aviation.rotor.blade", i + 1).getString()
                        + " · " + state + structure,
                    () -> send(pos, base.assembled ? RotorActionPacket.Action.RETRACT
                        : RotorActionPacket.Action.ASSEMBLE, index, 0f, 0f));
                ui.slider(Component.translatable("gui.csc_aviation.rotor.radius", i + 1).getString(),
                    1f, 8f, 0.5f, (float) base.radius,
                    v -> send(pos, RotorActionPacket.Action.MOVE, index, (float) v,
                        (float) base.mountAngle));
                float degrees = (float) Math.toDegrees(base.mountAngle);
                ui.slider(Component.translatable("gui.csc_aviation.rotor.angle", i + 1).getString(),
                    -180f, 180f, 5f, degrees,
                    v -> send(pos, RotorActionPacket.Action.MOVE, index, (float) base.radius,
                        (float) Math.toRadians(v)));
                ui.button(Component.translatable("gui.csc_aviation.rotor.delete", i + 1).getString(),
                    () -> send(pos, RotorActionPacket.Action.DELETE, index, 0f, 0f));
                ui.separator();
            }
        }
    }
}
