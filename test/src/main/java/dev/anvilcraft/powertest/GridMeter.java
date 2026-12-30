package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.rpc.RPC;
import dev.anvilcraft.lib.v2.rpc.RemoteCallable;
import dev.anvilcraft.lib.v2.rpc.RpcTarget;
import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.PowerPort;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/// 交互由原版服务端执行；只把结算后的读数发给操作玩家。
public final class GridMeter {
    private GridMeter() {}

    static void send(Player player, PowerPort port) {
        if (player instanceof ServerPlayer serverPlayer) {
            GridState grid = port.state();
            RPC.call(RpcTarget.player(serverPlayer), GridMeter::display,
                grid.id(), grid.size(), grid.generation(), grid.demand(), port.connected(), port.covered());
        }
    }

    /// 在客户端状态栏显示电网功率、设备入网状态和供电覆盖情况。
    ///
    /// @param id 电网编号
    /// @param size 电网内元件总数
    /// @param generation 电网总发电量
    /// @param demand 受供电范围覆盖的负载总需求
    /// @param connected 设备是否已入网
    /// @param covered 设备的碰撞体积是否与本网供电范围重叠
    @RemoteCallable(validator = ClientboundRpcValidator.class)
    public static void display(long id, int size, long generation, long demand, boolean connected, boolean covered) {
        String status = covered ? "covered" : "uncovered";
        if (!connected) {
            status = "disconnected";
        }
        Minecraft.getInstance().gui.hud.setOverlayMessage(Component.translatable(
            "message.anvilpowertest.grid", id, size, generation, demand, generation - demand,
            Component.translatable("message.anvilpowertest." + status)), false);
    }
}
