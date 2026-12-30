package dev.anvilcraft.powertest.client;

import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.client.PowerRangeFrame;
import dev.anvilcraft.power.client.PowerRangeRenderer;
import dev.anvilcraft.power.client.RangePipeline;
import dev.anvilcraft.power.client.RelayPoint;
import dev.anvilcraft.powertest.AnvilPowerTest;
import dev.anvilcraft.powertest.GridView;
import dev.anvilcraft.powertest.RangeSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.oit.OitStage;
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
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// 将当前世界的范围源按电网分组，在提取和提交事件之间传递独立的帧快照。
@EventBusSubscriber(modid = AnvilPowerTest.ID, value = Dist.CLIENT)
public final class PowerRangeRenderEvents {
    private static final int LINK_CULL_THRESHOLD = 512;
    /// 是否显示电网范围外壳。
    public static boolean showRanges = true;
    /// 是否显示连线中继连线。
    public static boolean showLinks = true;
    private static final boolean ANALYTIC = !Boolean.getBoolean("anvilpower.cpuRenderer");
    private static final RangePipeline PIPELINE = new RangePipeline();
    private static final PowerRangeRenderer RENDERER = new PowerRangeRenderer();
    private static final PowerRangeVisibility VISIBILITY = new PowerRangeVisibility();
    /// 当前帧进入裁剪前的候选连线总数。
    public static int candidateLinks;
    /// 当前帧实际提交绘制的连线数。
    public static int emittedLinks;
    /// 当前连线拓扑结果的帧龄。
    public static long linkAge;
    /// 当前帧实际绘制的范围外壳数量。
    public static int drawnRanges;
    private static final EnumSet<OitStage> STAGES = EnumSet.noneOf(OitStage.class);
    /// 当前帧执行的改进透明度（OIT）通道次数。
    public static int oitPasses;
    /// 当前启用的可见性剔除模式名称。
    public static String cullingMode = "frustum";
    /// 当前帧参与可见性判定的候选范围总数。
    public static int cullingCandidates;
    /// 当前帧通过可见性判定的范围数量。
    public static int cullingVisible;
    /// 当前帧被视锥剔除排除的范围数量。
    public static int cullingFrustumRejected;
    /// 当前帧执行遮挡剔除测试的范围数量。
    public static int cullingOcclusionTests;
    /// 当前帧被遮挡剔除排除的范围数量。
    public static int cullingOcclusionRejected;
    private static final ContextKey<PowerRangeFrame> RANGES = new ContextKey<>(
        Identifier.fromNamespaceAndPath(AnvilPowerTest.ID, "ranges"));

    private PowerRangeRenderEvents() {}

    /// 在下一帧提取前切换实验模式，不重建中继拓扑。
    ///
    /// @param mode 可见性剔除模式名称
    public static void setCullingMode(String mode) {
        VISIBILITY.setMode(mode);
    }

    /// 在渲染提取阶段收集可见范围源、构建本帧几何快照并记录剔除统计。
    ///
    /// @param event 世界渲染状态提取事件
    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        candidateLinks = 0;
        emittedLinks = 0;
        drawnRanges = 0;
        STAGES.clear();
        oitPasses = 0;
        linkAge = 0;
        cullingMode = VISIBILITY.stats().mode();
        cullingCandidates = 0;
        cullingVisible = 0;
        cullingFrustumRejected = 0;
        cullingOcclusionTests = 0;
        cullingOcclusionRejected = 0;
        if (!showRanges && !showLinks) {
            RENDERER.clear();
            return;
        }
        var level = event.getLevel();
        VISIBILITY.beginFrame(event);
        float partialTick = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Map<Long, List<PowerRange>> supplies = new LinkedHashMap<>();
        Map<Long, List<PowerRange>> transmissions = new LinkedHashMap<>();
        Map<Long, List<PowerRange>> relays = new LinkedHashMap<>();
        Map<Long, List<RelayPoint>> points = new LinkedHashMap<>();
        Set<Long> deficits = new HashSet<>();
        for (RangeSource source : level.getData(AnvilPowerTest.SOURCES)) {
            GridView view = source.view();
            long gridId = view.gridId();
            if (gridId == 0) {
                continue;
            }
            var ranges = source.displayRanges(partialTick);
            PowerRange range = ranges.transmission();
            PowerRange supply = ranges.supply();
            // 先按电网收齐连线点，再做外壳视锥剔除，避免转动镜头时对角线跳变。
            if (showLinks && source.isLinkRelay() && range != null) {
                if (ANALYTIC) {
                    points.computeIfAbsent(gridId, ignored -> new ArrayList<>()).add(new RelayPoint(source.sourceId(), range));
                } else {
                    relays.computeIfAbsent(gridId, ignored -> new ArrayList<>()).add(range);
                }
            }
            boolean visible = supply != null && VISIBILITY.isVisible(event.getFrustum(), supply);
            if (visible && showRanges) {
                supplies.computeIfAbsent(gridId, ignored -> new ArrayList<>()).add(supply);
            }
            if (view.splitRanges() && range != null) {
                boolean wireVisible = range == supply ? visible : VISIBILITY.isVisible(event.getFrustum(), range);
                if (wireVisible && showRanges) {
                    transmissions.computeIfAbsent(gridId, ignored -> new ArrayList<>()).add(range);
                }
                visible = visible || wireVisible;
            }
            if (visible && view.deficit()) {
                deficits.add(gridId);
            }
            if (visible && !showRanges) {
                supplies.putIfAbsent(gridId, List.of());
            }
        }
        // 已跟踪的端点独立于外壳。完全遮挡、仅连线、两端都在画外时都不能清空拓扑。
        if (showLinks && VISIBILITY.keepLinkGroups()) {
            var ids = ANALYTIC ? points.keySet() : relays.keySet();
            for (long id : ids) {
                supplies.putIfAbsent(id, List.of());
            }
        }
        PowerRangeFrame frame;
        if (ANALYTIC) {
            frame = RENDERER.extractAnalytic(supplies, transmissions, points, deficits, level.getGameTime(), partialTick);
        } else {
            frame = RENDERER.extract(supplies, transmissions, relays, deficits, level.getGameTime(), partialTick);
        }
        PowerRangeVisibilityStats stats = VISIBILITY.stats();
        candidateLinks = frame.linkCount();
        if (VISIBILITY.cullLinks() && candidateLinks > LINK_CULL_THRESHOLD) {
            var camera = event.getRenderState().cameraRenderState;
            int height = Minecraft.getInstance().getWindow().getHeight();
            // 以远平面每像素的最大世界空间跨度，为 3.5 像素的连线保留额外边距。
            double scale = Math.abs(camera.projectionMatrix.m11()) * height;
            if (scale > 0 && camera.depthFar > 0) {
                frame = frame.cullLinks(event.getFrustum(), 4.0 * camera.depthFar / scale);
            }
        }
        cullingMode = stats.mode();
        cullingCandidates = stats.candidates();
        cullingVisible = stats.visible();
        cullingFrustumRejected = stats.frustumRejected();
        cullingOcclusionTests = stats.occlusionTests();
        cullingOcclusionRejected = stats.occlusionRejected();
        event.getRenderState().setRenderData(RANGES, frame);
    }

    /// 准备解析渲染管线并提交自定义连线与边框几何。
    ///
    /// @param event 自定义几何提交事件
    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        var state = event.getLevelRenderState();
        PowerRangeFrame frame = state.getRenderData(RANGES);
        if (frame != null) {
            PIPELINE.prepare(frame, state.cameraRenderState);
            emittedLinks = frame.linkCount();
            linkAge = frame.linkAge();
            frame.submit(event.getPoseStack(), event.getSubmitNodeCollector(), state.cameraRenderState.pos);
        }
    }

    /// 注册解析外壳所需的自定义渲染管线。
    ///
    /// @param event 渲染管线注册事件
    @SubscribeEvent
    public static void pipelines(RegisterRenderPipelinesEvent event) {
        if (ANALYTIC) {
            RangePipeline.register(event);
        }
    }

    /// 在普通透明阶段绘制解析外壳。
    ///
    /// @param event 半透明特性后置渲染事件
    @SubscribeEvent
    public static void classic(RenderLevelStageEvent.AfterTranslucentFeatures event) {
        if (ANALYTIC) {
            drawnRanges = PIPELINE.draw(event.getRenderPass(), null);
        }
    }

    /// 在改进透明度（OIT）各子阶段绘制解析外壳并记录通道数。
    ///
    /// @param event OIT 半透明阶段渲染事件
    @SubscribeEvent
    public static void improved(RenderLevelStageEvent.OitTranslucent event) {
        if (ANALYTIC) {
            int drawn = PIPELINE.draw(event.getRenderPass(), event.getOitStage());
            drawnRanges = STAGES.isEmpty() ? drawn : Math.min(drawnRanges, drawn);
            STAGES.add(event.getOitStage());
            oitPasses = STAGES.size();
        }
    }

    /// 结束当前世界帧的解析管线状态。
    ///
    /// @param event 世界渲染结束事件
    @SubscribeEvent
    public static void finish(RenderLevelStageEvent.AfterLevel event) {
        PIPELINE.finish();
    }

    /// 玩家退出世界时释放管线资源并清空缓存。
    ///
    /// @param event 客户端登出事件
    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        PIPELINE.close();
        RENDERER.clear();
    }

    /// 游戏关闭时释放渲染缓存与管线资源。
    ///
    /// @param event 游戏关闭事件
    @SubscribeEvent
    public static void shutdown(GameShuttingDownEvent event) {
        RENDERER.clear();
        PIPELINE.close();
    }
}
