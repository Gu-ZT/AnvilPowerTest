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
import java.util.function.BooleanSupplier;

/// 只包围引擎一次同步的区块降级或卸载调用。既不延迟到下一刻，也不改变正常拆除或移动的结算边界。
public final class DeviceUnloads {
    private static final ThreadLocal<DeviceUnloads> ACTIVE = new ThreadLocal<>();
    private final Map<PowerNetwork, List<PowerPort>> ports = new LinkedHashMap<>();

    private DeviceUnloads() {}

    /// 在单次区块卸载调用期间收集待断开的电网端口，并在调用结束后按电网批量提交。
    ///
    /// @param unload 区块卸载操作
    public static void drain(Runnable unload) {
        drainChanges(() -> {
            unload.run();
            return true;
        });
    }

    /// 在单次区块卸载调用期间收集待断开的电网端口，返回卸载回调结果并按电网批量提交。
    ///
    /// @param unload 返回是否有变更的区块卸载操作
    /// @return 卸载回调的返回值
    public static boolean drainChanges(BooleanSupplier unload) {
        if (ACTIVE.get() != null) {
            return unload.getAsBoolean();
        }
        var scope = new DeviceUnloads();
        ACTIVE.set(scope);
        try {
            return unload.getAsBoolean();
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
