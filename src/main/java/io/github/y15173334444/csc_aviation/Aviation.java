package io.github.y15173334444.csc_aviation;

import io.github.y15173334444.csc_aviation.block.BladePlateBlock;
import io.github.y15173334444.csc_aviation.block.CoaxialRotorBlock;
import io.github.y15173334444.csc_aviation.block.CoaxialRotorTopBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.node.CyclicPitchNodes;
import io.github.y15173334444.create_schematic_compute.api.ApiVersion;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * CSC: Aviation——Create: Schematic Compute 的航空附属模组：周期变距旋翼。
 * <p>CSC: Aviation — the aviation addon for Create: Schematic Compute: a cyclic-pitch
 * rotor.</p>
 */
@Mod(Aviation.MOD_ID)
public final class Aviation {

    /** 模组 id。/ the mod id. */
    public static final String MOD_ID = "csc_aviation";

    /** 方块注册表。/ the block registry. */
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    /** 物品注册表。/ the item registry. */
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    /** 方块实体注册表。/ the block entity registry. */
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD_ID);
    /** 创造栏注册表。/ the creative-tab registry. */
    public static final DeferredRegister<CreativeModeTab> TABS =
        DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    /** 旋翼核心方块。/ the rotor hub block. */
    public static final DeferredBlock<CyclicRotorBlock> CYCLIC_ROTOR =
        BLOCKS.registerBlock("cyclic_rotor", CyclicRotorBlock::new, CyclicRotorBlock.defaultProperties());

    /** 共轴旋翼的下层是唯一宿主。 / Only the lower coaxial hub owns a block entity. */
    public static final DeferredBlock<CoaxialRotorBlock> COAXIAL_ROTOR =
        BLOCKS.registerBlock("coaxial_rotor", CoaxialRotorBlock::new, CyclicRotorBlock.defaultProperties());
    /** 上层只随下层放置。 / The upper casing has no standalone item. */
    public static final DeferredBlock<CoaxialRotorTopBlock> COAXIAL_ROTOR_TOP =
        BLOCKS.registerBlock("coaxial_rotor_top", CoaxialRotorTopBlock::new,
            CyclicRotorBlock.defaultProperties().pushReaction(PushReaction.BLOCK));

    /** 薄片只能由核心结算。 / Only the linked hub can drop an item. */
    public static final DeferredBlock<BladePlateBlock> BLADE_BASE = BLOCKS.registerBlock("blade_base", BladePlateBlock::new,
        Block.Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL)
            .strength(3.5f).requiresCorrectToolForDrops().noOcclusion().pushReaction(PushReaction.BLOCK));

    /** 旋翼核心物品。/ the rotor hub item. */
    public static final DeferredItem<BlockItem> CYCLIC_ROTOR_ITEM =
        ITEMS.registerSimpleBlockItem("cyclic_rotor", CYCLIC_ROTOR);

    /** 共轴旋翼物品。 / The two-block coaxial rotor item. */
    public static final DeferredItem<BlockItem> COAXIAL_ROTOR_ITEM =
        ITEMS.registerSimpleBlockItem("coaxial_rotor", COAXIAL_ROTOR);

    /** 旋翼核心方块实体。/ the rotor hub block entity. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CyclicRotorBlockEntity>> CYCLIC_ROTOR_BE =
        BLOCK_ENTITIES.register("cyclic_rotor", () -> BlockEntityType.Builder
            .of(CyclicRotorBlockEntity::new, CYCLIC_ROTOR.get(), COAXIAL_ROTOR.get()).build(null));

    /** 创造栏。/ the creative tab. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB =
        TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup." + MOD_ID))
            .icon(() -> new ItemStack(CYCLIC_ROTOR_ITEM.get()))
            .displayItems((params, output) -> {
                output.accept(CYCLIC_ROTOR_ITEM.get());
                output.accept(COAXIAL_ROTOR_ITEM.get());
            })
            .build());

    /**
     * 模组构造。/ Mod construction.
     * @param modEventBus 模组事件总线 / the mod event bus
     */
    public Aviation(IEventBus modEventBus) {
        // API 版本门：兼容区间 [0.1.0, 0.2.0)——0.x 的 y 升级即破坏性变更，本附属只认
        // 0.1.x 面；与模组版本区间无关（D9：ApiVersion 单源、与模组版本解耦）。
        // The API version gate: the compatibility range is [0.1.0, 0.2.0) — under 0.x a
        // minor bump is breaking, so this addon accepts the 0.1.x face only; unrelated to
        // the mod-version range (D9: ApiVersion is the single source, decoupled from the
        // mod version).
        ApiVersion api = ApiVersion.CURRENT;
        if (api.compareTo(new ApiVersion(0, 1, 0)) < 0
            || api.compareTo(new ApiVersion(0, 2, 0)) >= 0) {
            throw new IllegalStateException(
                "CSC API [0.1.0, 0.2.0) is required, found " + api);
        }

        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        TABS.register(modEventBus);
        modEventBus.addListener(Aviation::registerPayloads);
        modEventBus.addListener(FMLCommonSetupEvent.class, event ->
            event.enqueueWork(CoaxialRotorBlock::registerMovementChecks));

        // ① 注册周期变距节点：schema（含滑块/二维面板）+ 求值行为。
        // ① Register the cyclic-pitch node: schema (sliders/pad included) + behavior.
        CustomNodes.register(CyclicPitchNodes.schema(), CyclicPitchNodes.behavior());

        // ② 名单制登记：蓝图机宿主（显式白名单）。自持图宿主键的登记在旋翼核心 BE 的
        //    构造期、HostGraphs.bind 声明该键之后（自声明键必须先声明后登记，否则归属
        //    两路放行会拒绝——实测启动崩溃即此顺序）。
        // ② Roster enrolment: the blueprint host (the explicit allowlist). The self-graph
        //    host key enrols in the hub BE's constructor, after HostGraphs.bind declares
        //    it (a self-declared key must be declared before admission, or the two-path
        //    ownership refuses it — the measured boot crash was exactly this order).
        CustomNodes.admitToHost(CyclicPitchNodes.NODE_ID, CustomNodes.HOST_BLUEPRINT);
    }

    /** 网络注册：侧栏旋翼设置页的操作包（C→S）。/ Payload registration: the sidebar rotor
     *  settings page's action packet (C→S).
     *  @param event 注册事件 / the registration event */
    private static void registerPayloads(
            net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("4").playToServer(
            io.github.y15173334444.csc_aviation.network.RotorActionPacket.TYPE,
            io.github.y15173334444.csc_aviation.network.RotorActionPacket.CODEC,
            io.github.y15173334444.csc_aviation.network.RotorActionPacket::handle);
    }
}
