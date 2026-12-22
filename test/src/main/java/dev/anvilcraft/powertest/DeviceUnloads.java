package dev.anvilcraft.powertest;

import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.power.PowerPort;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// 只包围引擎一次同步排空卸载队列的调用。既不延迟到下一刻，也不改变正常拆除或移动的结算边界。
public final class DeviceUnloads {
    private static final ThreadLocal<DeviceUnloads> ACTIVE = new ThreadLocal<>();
    private final Map<PowerNetwork, List<PowerPort>> ports = new LinkedHashMap<>();

    private DeviceUnloads() {}

    public static void drain(Runnable unload) {
        if (ACTIVE.get() != null) {
            unload.run();
            return;
        }
        var scope = new DeviceUnloads();
        ACTIVE.set(scope);
        try {
            unload.run();
        } finally {
            ACTIVE.remove();
            scope.ports.forEach((network, removed) -> AnvilPowerTest.wiring.accept(removed.size(), () -> {
                if (removed.size() == 1) {
                    removed.getFirst().close();
                } else {
                    network.batch(batch -> removed.forEach(batch::disconnect));
                }
            }));
        }
    }

    static void close(@Nullable Level level, PowerPort port, boolean unloading) {
        var scope = ACTIVE.get();
        if (unloading && scope != null && level instanceof ServerLevel server) {
            PowerNetwork network = server.getData(AnvilPowerTest.NETWORK);
            scope.ports.computeIfAbsent(network, ignored -> new ArrayList<>()).add(port);
        } else {
            AnvilPowerTest.wiring.accept(1, port::close);
        }
    }
}
