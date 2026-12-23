package dev.anvilcraft.powertest.client;

import com.mojang.logging.LogUtils;
import dev.anvilcraft.powertest.AnvilPowerTest;
import dev.anvilcraft.powertest.RangeSource;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;

/// 用集成服务端命令在存档副本中重放近景。只随 `runClientTest` 加载。
@EventBusSubscriber(modid = AnvilPowerTest.ID, value = Dist.CLIENT)
public final class ClientDebugCommandTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Vec3 POSITION = new Vec3(-7.515, -60, 83.897);
    private static final float YAW = 177.6f;
    private static final float PITCH = 22.7f;
    private static final String COMMAND = "tp @s " + POSITION.x + " " + POSITION.y + " " + POSITION.z + " " + YAW + " " + PITCH;
    private static final int WARMUP = 200;
    private static final int SAMPLES = 320;
    private static final int DISTANCE = 64;
    private static final boolean OIT = Boolean.getBoolean("power.oit");
    private static String step = "boot";
    private static int ticks;
    private static volatile boolean teleported;
    private static volatile boolean saved;
    private static Path screenshot;
    private static Path reference;
    private static List<RangeSource> original;
    private static int distant;
    private static int allDrawn;

    private ClientDebugCommandTest() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (++ticks > 1200) {
                throw new IllegalStateException("step timed out");
            }
            runStep(mc);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("ANVILPOWER_CLIENT_TEST_FAIL step={} version={} level={} player={} yaw={} pitch={} visible={} drawn={}",
                step, SharedConstants.getCurrentVersion().name(), mc.level, mc.player == null ? null : mc.player.position(),
                mc.player == null ? null : mc.player.getYRot(), mc.player == null ? null : mc.player.getXRot(),
                PowerRangeRenderEvents.cullingVisible, PowerRangeRenderEvents.drawnRanges, e);
            throw new IllegalStateException("Replay failed at " + step, e);
        }
    }

    private static void runStep(Minecraft mc) throws IOException {
        switch (step) {
            case "boot" -> openWorld(mc);
            case "load" -> teleport(mc);
            case "teleport" -> {
                if (teleported && atTarget(mc.player)) {
                    LOGGER.info("CLIENT_TEST_TELEPORTED {} yaw={} pitch={}",
                        mc.player.position(), mc.player.getYRot(), mc.player.getXRot());
                    advance("warmup");
                } else if (ticks >= 100) {
                    throw new IllegalStateException("teleport did not reach requested pose");
                }
            }
            case "warmup" -> {
                if (ticks >= WARMUP && PowerRangeRenderEvents.emittedLinks > 0) {
                    LOGGER.info("CLIENT_TEST_SOURCES {}", mc.level.getData(AnvilPowerTest.SOURCES).size());
                    advance("sample");
                }
            }
            case "sample" -> sample(mc);
            case "freeze" -> {
                if (mc.level.tickRateManager().isFrozen() && ticks >= 20) {
                    capture(mc, "remote-range-debug.png");
                }
            }
            case "shells" -> {
                if (ticks >= 10 && PowerRangeRenderEvents.emittedLinks == 0) {
                    original = List.copyOf(mc.level.getData(AnvilPowerTest.SOURCES));
                    allDrawn = PowerRangeRenderEvents.drawnRanges;
                    capture(mc, "remote-range-shells.png");
                }
            }
            case "control" -> {
                if (ticks >= 10 && PowerRangeRenderEvents.drawnRanges == allDrawn - distant) {
                    capture(mc, "remote-range-control.png");
                } else if (ticks >= 100) {
                    throw new IllegalStateException("missing remote draws: expected " + distant + " of " + allDrawn);
                }
            }
            case "capture" -> awaitCapture(mc);
            case "done" -> {}
            default -> throw new IllegalStateException("unknown step " + step);
        }
    }

    private static void openWorld(Minecraft mc) throws IOException {
        if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        if (!Files.isSameFile(mc.gameDirectory.toPath(), Path.of(System.getProperty("power.replay"))) || mc.level != null) {
            throw new IllegalStateException("requires isolated replay directory");
        }
        mc.options.improvedTransparency().set(OIT);
        advance("load");
        mc.createWorldOpenFlows().openWorld("replay", () -> {
            throw new IllegalStateException("world open cancelled");
        });
    }

    private static void teleport(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null || mc.gui.screen() != null || mc.gui.overlay() != null) {
            return;
        }
        var uuid = mc.player.getUUID();
        advance("teleport");
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(uuid);
            if (player == null) {
                return;
            }
            LOGGER.info("CLIENT_TEST_COMMAND {}", COMMAND);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withEntity(player)
                .withLevel(player.level()).withPosition(player.position()), COMMAND);
            teleported = atTarget(player);
        });
    }

    private static void sample(Minecraft mc) {
        if (!atTarget(mc.player) || mc.getWindow().isIconified()) {
            throw new IllegalStateException("view moved or window minimized");
        }
        if (ticks % 20 == 0) {
            LOGGER.info("FPS_SAMPLE fps={} frameTimeNs={} size={}x{} visible={}/{} drawn={} links={}/{} oit={} culling={}",
                ClientTestTelemetry.fps, ClientTestTelemetry.frameTimeNs, ClientTestTelemetry.width, ClientTestTelemetry.height,
                PowerRangeRenderEvents.cullingVisible, PowerRangeRenderEvents.cullingCandidates, PowerRangeRenderEvents.drawnRanges,
                PowerRangeRenderEvents.emittedLinks, PowerRangeRenderEvents.candidateLinks, PowerRangeRenderEvents.oitPasses,
                PowerRangeRenderEvents.cullingMode);
            if (PowerRangeRenderEvents.cullingVisible == 0 || PowerRangeRenderEvents.drawnRanges != PowerRangeRenderEvents.cullingVisible
                || PowerRangeRenderEvents.oitPasses != (OIT ? 3 : 0)) {
                throw new IllegalStateException("incomplete range pass");
            }
        }
        if (ticks == SAMPLES) {
            LOGGER.info("CLIENT_TEST_RESULT {}", ClientTestTelemetry.summary());
            var server = mc.getSingleplayerServer();
            advance("freeze");
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "tick freeze"));
        }
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        if ("sample".equals(step)) {
            ClientTestTelemetry.frame(Minecraft.getInstance());
        }
    }

    private static void advance(String next) {
        LOGGER.info("CLIENT_TEST_STEP {} -> {} after {} ticks", step, next, ticks);
        step = next;
        ticks = 0;
    }

    private static boolean atTarget(Player player) {
        return player != null && player.position().distanceToSqr(POSITION) < 0.0001
            && Math.abs(Mth.wrapDegrees(player.getYRot() - YAW)) < 0.1 && Math.abs(player.getXRot() - PITCH) < 0.1;
    }

    private static void capture(Minecraft mc, String name) throws IOException {
        advance("capture");
        screenshot = mc.gameDirectory.toPath().resolve("screenshots").resolve(name).toAbsolutePath().normalize();
        Files.deleteIfExists(screenshot);
        saved = false;
        Screenshot.grab(mc.gameDirectory, name, mc.gameRenderer.mainRenderTarget(), 1, message -> {
            LOGGER.info("SCREENSHOT_SAVED {}", message.getString());
            saved = true;
        });
    }

    private static void awaitCapture(Minecraft mc) throws IOException {
        if (!saved || !Files.isRegularFile(screenshot) || Files.size(screenshot) == 0) {
            if (ticks >= 200) {
                throw new IOException("screenshot not ready: " + screenshot);
            }
            return;
        }
        LOGGER.info("SCREENSHOT_READY {}", screenshot);
        if (PowerRangeRenderEvents.showLinks) {
            // 先留存正常画面。异步剖分可能在冻结后才返回，两张像素对照图都关闭连线。
            PowerRangeRenderEvents.showLinks = false;
            advance("shells");
            return;
        }
        if (reference != null) {
            verifyAndFinish(mc);
            return;
        }
        reference = screenshot;
        // 冻结后仅移除副本客户端的远端范围源，保留世界、相机、方块与实体作为同画面对照。
        var sources = mc.level.getData(AnvilPowerTest.SOURCES);
        sources.removeIf(source -> source.displayRange(0).center().distanceToSqr(POSITION) >= DISTANCE * DISTANCE);
        distant = original.size() - sources.size();
        if (distant < 4) {
            throw new IllegalStateException("missing distant sources: " + distant);
        }
        advance("control");
    }

    private static void verifyAndFinish(Minecraft mc) throws IOException {
        var sources = mc.level.getData(AnvilPowerTest.SOURCES);
        sources.clear();
        sources.addAll(original);
        PowerRangeRenderEvents.showLinks = true;
        if (!atTarget(mc.player) || !mc.level.tickRateManager().isFrozen() || PowerRangeRenderEvents.emittedLinks != 0) {
            throw new IllegalStateException("control changed the pose, simulation or link count");
        }
        var all = ImageIO.read(reference.toFile());
        var near = ImageIO.read(screenshot.toFile());
        // 该机位的远网靠近地平线，排除 HUD 和近处运动中继。只计任一色道变化超过 24 的像素。
        int pixels = 0;
        for (int y = all.getHeight() / 7; y < all.getHeight() / 4; y++) {
            for (int x = all.getWidth() / 3; x < all.getWidth() * 2 / 3; x++) {
                int a = all.getRGB(x, y);
                int b = near.getRGB(x, y);
                if (Math.abs(ARGB.red(a) - ARGB.red(b)) > 24 || Math.abs(ARGB.green(a) - ARGB.green(b)) > 24
                    || Math.abs(ARGB.blue(a) - ARGB.blue(b)) > 24) {
                    pixels++;
                }
            }
        }
        if (pixels < 500) {
            throw new IllegalStateException("missing remote range pixels: " + pixels);
        }
        LOGGER.info("ANVILPOWER_CLIENT_TEST_PASS remote-range-debug drawn={} distant={} changedPixels={}", allDrawn, distant, pixels);
        advance("done");
        mc.disconnectFromWorld(Component.literal("Test complete"));
        mc.stop();
    }
}
