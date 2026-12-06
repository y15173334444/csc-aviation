package io.github.y15173334444.csc_aviation.rotor;

import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import io.github.y15173334444.csc_aviation.Aviation;
import io.github.y15173334444.csc_aviation.block.CyclicRotorBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 旋翼核心的物理子步派发（服务端）：登记所有已加载的核心，每个物理子步按维度过滤后
 * 调 {@link RotorBaseManager#tickPhysics}（推进旋翼角 + 逐底座运动学姿态）。
 *
 * <p>Physics-substep dispatch for rotor hubs (server side): every loaded hub registers
 * itself; each physics substep filters by dimension and calls
 * {@link RotorBaseManager#tickPhysics} (advance the rotor angle + drive each base's
 * kinematic pose).</p>
 */
@EventBusSubscriber(modid = Aviation.MOD_ID)
public final class RotorPhysics {

    /** 已加载的核心（弱引用：BE 被回收即消失）。/ the loaded hubs (weak: a collected BE
     *  drops out). */
    private static final Set<CyclicRotorBlockEntity> HUBS =
        Collections.newSetFromMap(new WeakHashMap<>());

    private RotorPhysics() {}

    /** 登记核心。/ Registers a hub.
     *  @param hub 核心 / the hub */
    public static void register(CyclicRotorBlockEntity hub) {
        HUBS.add(hub);
    }

    /** 注销核心。/ Unregisters a hub.
     *  @param hub 核心 / the hub */
    public static void unregister(CyclicRotorBlockEntity hub) {
        HUBS.remove(hub);
    }

    /** 每物理子步派发（服务端线程）。/ Per-substep dispatch (server thread).
     *  @param event Sable 物理前置事件 / Sable's pre-physics event */
    @SubscribeEvent
    public static void onPrePhysics(ForgeSablePrePhysicsTickEvent event) {
        ServerLevel level = event.getPhysicsSystem().getLevel();
        if (level == null || HUBS.isEmpty()) return;
        for (CyclicRotorBlockEntity hub : HUBS) {
            if (hub.isRemoved()) continue;
            if (hub.getLevel() != level) continue;
            hub.bases().tickPhysics(level, event.getTimeStep());
        }
    }
}
