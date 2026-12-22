package dev.anvilcraft.powertest.client;

import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.client.PowerRangeFrame;
import dev.anvilcraft.power.client.PowerRangeRenderer;
import dev.anvilcraft.power.client.RangePipeline;
import dev.anvilcraft.powertest.AnvilPowerTest;
import dev.anvilcraft.powertest.GridView;
import dev.anvilcraft.powertest.RangeSource;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// 将当前世界的范围源按电网分组，在提取和提交事件之间传递独立的帧快照。
@EventBusSubscriber(modid = AnvilPowerTest.ID, value = Dist.CLIENT)
public final class PowerRangeRenderEvents {
    public static boolean showRanges = true;
    public static boolean showLinks = true;
    private static final boolean ANALYTIC = !Boolean.getBoolean("anvilpower.cpuRenderer");
    private static final RangePipeline PIPELINE = new RangePipeline();
    private static PowerRangeRenderer renderer = new PowerRangeRenderer();
    private static final ContextKey<PowerRangeFrame> RANGES = new ContextKey<>(
        Identifier.fromNamespaceAndPath(AnvilPowerTest.ID, "ranges"));

    private PowerRangeRenderEvents() {}

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        if (!showRanges && !showLinks) {
            return;
        }
        var level = event.getLevel();
        float partialTick = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Map<Long, List<PowerRange>> groups = new LinkedHashMap<>();
        Map<Long, List<PowerRange>> relays = new LinkedHashMap<>();
        Set<Long> deficits = new HashSet<>();
        for (RangeSource source : level.getData(AnvilPowerTest.SOURCES)) {
            GridView view = source.view();
            long gridId = view.gridId();
            if (gridId == 0) {
                continue;
            }
            PowerRange range = source.displayRange(partialTick);
            // 先按电网收齐连线点，再做外壳视锥剔除，避免转动镜头时对角线跳变。
            if (showLinks && source.isLinkRelay()) {
                relays.computeIfAbsent(gridId, ignored -> new ArrayList<>()).add(range);
            }
            if (event.getFrustum().isVisible(range.bounds())) {
                List<PowerRange> visible = groups.computeIfAbsent(gridId, ignored -> new ArrayList<>());
                if (showRanges) {
                    visible.add(range);
                }
                if (view.deficit()) {
                    deficits.add(gridId);
                }
            }
        }
        PowerRangeFrame frame;
        if (ANALYTIC) {
            frame = renderer.extractAnalytic(groups, relays, deficits, level.getGameTime(), partialTick);
        } else {
            frame = renderer.extract(groups, relays, deficits, level.getGameTime(), partialTick);
        }
        event.getRenderState().setRenderData(RANGES, frame);
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        var state = event.getLevelRenderState();
        PowerRangeFrame frame = state.getRenderData(RANGES);
        if (frame != null) {
            PIPELINE.prepare(frame, state.cameraRenderState);
            frame.submit(event.getPoseStack(), event.getSubmitNodeCollector(), state.cameraRenderState.pos);
        }
    }

    @SubscribeEvent
    public static void pipelines(RegisterRenderPipelinesEvent event) {
        if (ANALYTIC) {
            RangePipeline.register(event);
        }
    }

    @SubscribeEvent
    public static void classic(RenderLevelStageEvent.AfterTranslucentFeatures event) {
        if (ANALYTIC) {
            PIPELINE.draw(event.getRenderPass(), null);
        }
    }

    @SubscribeEvent
    public static void improved(RenderLevelStageEvent.OitTranslucent event) {
        if (ANALYTIC) {
            PIPELINE.draw(event.getRenderPass(), event.getOitStage());
        }
    }

    @SubscribeEvent
    public static void finish(RenderLevelStageEvent.AfterLevel event) {
        PIPELINE.finish();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        PIPELINE.close();
        renderer = new PowerRangeRenderer();
    }

    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        PIPELINE.close();
    }
}
