package dev.anvilcraft.powertest.trace;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.anvilcraft.powertest.PerfTrace;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/// 只在独立诊断运行中区分玩家保存的三次同步调用，不改动磁盘写入或事件通知。
@Mixin(PlayerList.class)
abstract class PlayerSaveTrace {
    @WrapOperation(
        method = "save",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/PlayerDataStorage;"
            + "save(Lnet/minecraft/world/entity/player/Player;)V")
    )
    private void anvilpower$playerFile(PlayerDataStorage storage, Player player, Operation<Void> original) {
        PerfTrace.PLAYER_DATA.time(() -> original.call(storage, player));
    }

    @WrapOperation(method = "save", at = @At(value = "INVOKE", target = "Lnet/minecraft/stats/ServerStatsCounter;save()V"))
    private void anvilpower$stats(ServerStatsCounter stats, Operation<Void> original) {
        PerfTrace.STATS.time(() -> original.call(stats));
    }

    @WrapOperation(method = "save", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/PlayerAdvancements;save()V"))
    private void anvilpower$advancements(PlayerAdvancements advancements, Operation<Void> original) {
        PerfTrace.ADVANCEMENTS.time(() -> original.call(advancements));
    }
}
