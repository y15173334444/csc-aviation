package io.github.y15173334444.csc_aviation;

import io.github.y15173334444.create_schematic_compute.api.ApiVersion;
import io.github.y15173334444.create_schematic_compute.api.CreativeTabSections;
import io.github.y15173334444.create_schematic_compute.api.CustomNodes;
import io.github.y15173334444.csc_aviation.block.BearingPlateBlock;
import io.github.y15173334444.csc_aviation.block.BearingPlateBlockEntity;
import io.github.y15173334444.csc_aviation.block.BladePlateBlock;
import io.github.y15173334444.csc_aviation.block.CoaxialRotorBlock;
import io.github.y15173334444.csc_aviation.block.CoaxialRotorTopBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlock;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlock;
import io.github.y15173334444.csc_aviation.block.PhysicsBearingBlockEntity;
import io.github.y15173334444.csc_aviation.node.BearingNodes;
import io.github.y15173334444.csc_aviation.node.CyclicPitchNodes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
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
 * CSC: Aviation 为蓝图计算机提供周期变距旋翼和物理轴承。
 * <p>CSC: Aviation adds cyclic-pitch rotors and physical bearings to Create: Schematic Compute.</p>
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

    /** 动力端与独立的物理薄片共用一个物品。 / A single item owns the drive and its physical plate. */
    public static final DeferredBlock<PhysicsBearingBlock> PHYSICS_BEARING = BLOCKS.registerBlock(
        "physics_bearing", PhysicsBearingBlock::new, CyclicRotorBlock.defaultProperties().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<BearingPlateBlock> BEARING_PLATE = BLOCKS.registerBlock(
        "bearing_plate", BearingPlateBlock::new, CyclicRotorBlock.defaultProperties().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<BlockItem> PHYSICS_BEARING_ITEM =
        ITEMS.registerSimpleBlockItem("physics_bearing", PHYSICS_BEARING);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PhysicsBearingBlockEntity>> PHYSICS_BEARING_BE =
        BLOCK_ENTITIES.register("physics_bearing", () -> BlockEntityType.Builder
            .of(PhysicsBearingBlockEntity::new, PHYSICS_BEARING.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BearingPlateBlockEntity>> BEARING_PLATE_BE =
        BLOCK_ENTITIES.register("bearing_plate", () -> BlockEntityType.Builder
            .of(BearingPlateBlockEntity::new, BEARING_PLATE.get()).build(null));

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
        // 实验版 CSC 可能共用同一版本号。登记前检查分类与参数迁移接口，缺失时给出升级提示。
        // Experimental CSC builds can share a version. Check the category and parameter migration APIs up front.
        try {
            CustomNodes.class.getMethod("registerCategory", String.class, String.class, String[].class);
            CustomNodes.class.getMethod("registerLegacyParameters", String.class, String[].class);
        } catch (NoSuchMethodException missing) {
            throw new IllegalStateException(
                "航空附属需要节点分类与旧参数迁移接口，请更新蓝图计算机。"
                    + " / CSC Aviation requires CustomNodes.registerCategory and registerLegacyParameters. Update Create: Schematic Compute.",
                missing);
        }

        // 同一 1.3.0 版本下也有不带教程的构建。两端都检查主模组包，专服不加载客户端类。
        // Some 1.3.0 builds lack tutorials. Check the host on both sides without loading client classes.
        if (CustomNodes.class.getResource("client/CustomNodeTutorials.class") == null
                || CustomNodes.class.getResource("client/NodeTutorial$Panel.class") == null) {
            throw new IllegalStateException(
                "航空附属需要节点编辑区教程接口，请更新蓝图计算机。"
                    + " / CSC Aviation requires CustomNodeTutorials.register and NodeTutorial.Panel. Update Create: Schematic Compute.");
        }

        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        // 此时物品尚未绑定，只传注册名。旧实验版缺少分区接口时明确提示升级。
        // Items are not bound yet. Pass IDs and report an actionable error for older experimental CSC builds.
        try {
            CreativeTabSections.register(ResourceLocation.fromNamespaceAndPath(MOD_ID, "aviation"), 100,
                ResourceLocation.fromNamespaceAndPath(MOD_ID, "banner"),
                CYCLIC_ROTOR_ITEM.getId(), COAXIAL_ROTOR_ITEM.getId(), PHYSICS_BEARING_ITEM.getId());
        } catch (NoClassDefFoundError | NoSuchMethodError missing) {
            throw new IllegalStateException(
                "航空附属需要创造物品栏分区接口，请更新蓝图计算机。"
                    + " / CSC Aviation requires CreativeTabSections.register. Update Create: Schematic Compute.",
                missing);
        }
        modEventBus.addListener(Aviation::registerPayloads);
        modEventBus.addListener(FMLCommonSetupEvent.class, event ->
            event.enqueueWork(CoaxialRotorBlock::registerMovementChecks));

        // 注册周期变距和物理轴承节点的界面与求值行为。
        // Register the controls and evaluation logic for both node types.
        CustomNodes.register(CyclicPitchNodes.schema(), CyclicPitchNodes.behavior());
        CustomNodes.register(BearingNodes.schema(), BearingNodes.behavior());
        CustomNodes.registerCategory(MOD_ID + ":aviation", "category.csc_aviation.aviation",
            CyclicPitchNodes.NODE_ID, BearingNodes.NODE_ID);

        // 旧图中已删除的文本框占用一个数值槽。后续差动参数按原键迁移，不能直接左移。
        // The removed text field occupied a numeric slot. Recover the two yaw controls by their old keys.
        CustomNodes.registerLegacyParameters(CyclicPitchNodes.NODE_ID,
            "x", "y", "s", "a", "rpm", "throttle", "rpmMode", "reverse", "pos");
        CustomNodes.registerLegacyParameters(CyclicPitchNodes.NODE_ID,
            "x", "y", "s", "a", "rpm", "throttle", "rpmMode", "reverse", "pos", "yawRpm", "yawPitch");
    }

    /** 注册旋翼侧栏操作包。 / Register the rotor sidebar packet (C→S).
     *  @param event 注册事件 / the registration event */
    private static void registerPayloads(
            net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("5").playToServer(
            io.github.y15173334444.csc_aviation.network.RotorActionPacket.TYPE,
            io.github.y15173334444.csc_aviation.network.RotorActionPacket.CODEC,
            io.github.y15173334444.csc_aviation.network.RotorActionPacket::handle);
    }
}
