package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.rpc.RPC;
import dev.anvilcraft.lib.v2.rpc.RemoteCallable;
import dev.anvilcraft.lib.v2.rpc.RpcTarget;
import dev.anvilcraft.power.GridState;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/// 交互由原版服务端执行；只把结算后的读数发给操作玩家。
public final class GridMeter {
    private GridMeter() {}

    static void send(Player player, GridState grid) {
        if (player instanceof ServerPlayer serverPlayer) {
            RPC.call(RpcTarget.player(serverPlayer), GridMeter::display,
                grid.id(), grid.size(), grid.generation(), grid.demand());
        }
    }

    @RemoteCallable(validator = ClientboundRpcValidator.class)
    public static void display(long id, int size, long generation, long demand) {
        Minecraft.getInstance().gui.hud.setOverlayMessage(Component.translatable(
            "message.anvilpowertest.grid", id, size, generation, demand, generation - demand), false);
    }
}
