package dev.anvilcraft.powertest.mixin;

import dev.anvilcraft.powertest.AnvilPowerTest;
import dev.anvilcraft.powertest.DeviceBlockEntity;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/// 远距离传送或缩小视距后，旧区块可能已在缓存窗口之外，drop 不再调用方块实体的卸载回调。
@Mixin(ClientChunkCache.class)
abstract class ClientChunkCacheMixin {
    @Shadow
    @Final
    private ClientLevel level;

    @Inject(method = {"updateViewCenter", "updateViewRadius"}, at = @At("TAIL"))
    private void anvilpower$pruneRanges(CallbackInfo callback) {
        var sources = this.level.getExistingDataOrNull(AnvilPowerTest.SOURCES);
        if (sources != null) {
            sources.removeIf(source -> source instanceof DeviceBlockEntity device && !device.inClientCache());
        }
    }
}
