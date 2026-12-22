package dev.anvilcraft.powertest;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Optional;
import java.util.Set;

/// 只处理主动请求的同维度旁观巡检；不替换原版传送，不跨服务器或玩家保留请求。
@EventBusSubscriber(modid = AnvilPowerTest.ID)
public record SurveyCommand(ResourceKey<Level> dimension, SurveyDestination target, int started) {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("power_survey")
            .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
            .then(Commands.argument("position", Vec3Argument.vec3()).executes(context -> {
                var source = context.getSource();
                var player = source.getPlayerOrException();
                var pos = Vec3Argument.getVec3(context, "position");
                if (!player.isSpectator() || source.getLevel() != player.level()) {
                    source.sendFailure(Component.translatable("message.anvilpowertest.survey.spectator"));
                    return 0;
                }
                if (!Level.isInSpawnableBounds(BlockPos.containing(pos))) {
                    source.sendFailure(Component.translatable("commands.teleport.invalidPosition"));
                    return 0;
                }
                var request = new SurveyCommand(player.level().dimension(), new SurveyDestination(pos), source.getServer().getTickCount());
                player.setData(AnvilPowerTest.SURVEY_REQUEST, Optional.of(request));
                source.sendSuccess(() -> Component.translatable("message.anvilpowertest.survey.loading"), false);
                return 1;
            })));
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var request = player.getExistingDataOrNull(AnvilPowerTest.SURVEY_REQUEST);
            if (request != null) {
                request.ifPresent(value -> value.advance(player));
            }
        }
    }

    private void advance(ServerPlayer player) {
        var level = player.level();
        if (player.isSpectator() && level.dimension().equals(this.dimension)
            && CommandPermissionLevels.LEVEL_GAMEMASTERS.check(player.permissions())
            && level.getServer().getTickCount() - this.started < 100) {
            if (!this.target.prepare(level)) {
                return;
            }
            player.removeData(AnvilPowerTest.SURVEY_REQUEST);
            var pos = this.target.position();
            if (player.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), player.getYRot(), player.getXRot(), true)) {
                return;
            }
        } else {
            player.removeData(AnvilPowerTest.SURVEY_REQUEST);
        }
        player.sendSystemMessage(Component.translatable("message.anvilpowertest.survey.cancelled"));
    }
}
