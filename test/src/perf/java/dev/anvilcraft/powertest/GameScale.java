package dev.anvilcraft.powertest;

import dev.anvilcraft.power.GridState;
import dev.anvilcraft.powertest.client.PowerRangeRenderEvents;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/// Only loaded by runPerfClient. Server owns devices, render thread owns samples; active/request hand off phases.
@EventBusSubscriber(modid = AnvilPowerTest.ID, value = Dist.CLIENT)
public final class GameScale {
    private static final boolean BOBBING = "bobbing".equals(System.getProperty("power.suite"));
    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static long cpuStart;
    private static long tickStart;
    private static final List<PerfScene> SCENES = PerfScene.scenes();
    private static final List<PowerDrone> DRONES = new ArrayList<>();
    private static final Set<BlockPos> BLOCKS = new HashSet<>();
    private static volatile int active = -1;
    private static volatile int request = -1;
    private static volatile boolean quit;
    private static volatile long setupTime;
    private static volatile long hostTime;
    private static volatile long detachTime;
    private static volatile long attachTime;
    private static volatile PlacementTrial placement;
    private static volatile Continuity continuity;
    private static volatile String placementFields;
    private static long warmMax;
    private static long linksReady;
    private static long firstShown;
    private static int delay;
    private static boolean started;
    private static boolean ready;
    private static boolean reload;
    private static boolean reloading;
    private static PrintWriter stages;
    private static PrintWriter frames;
    private static PrintWriter ticks;
    private static int serverStage = -1;
    private static int settle;
    private static int moves;
    private static long moveTime;
    private static int frameStage = -1;
    private static int extracted = -1;
    private static volatile GridState expected = GridState.DISCONNECTED;
    private static long displayedGrid;
    private static int mismatches;
    private static int tracked;
    private static int visible;
    private static int links;
    private static int samples;
    private static long extractStart;
    private static long extractTime;
    private static long last;
    private static long start;
    private static long warmUntil;
    private static boolean captured;
    private static long initial;
    private static long firstFrame;

    private GameScale() {}

    private static PrintWriter log(String name, String header) throws IOException {
        var out = new PrintWriter(Files.newBufferedWriter(Path.of(name + ".csv")));
        out.println(header);
        out.flush();
        return out;
    }

    @SubscribeEvent
    public static void client(ClientTickEvent.Post event) throws IOException {
        var mc = Minecraft.getInstance();
        if (!started) {
            if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || mc.gui.screen() == null || ++delay < 20) {
                return;
            }
            if (!Files.isSameFile(mc.gameDirectory.toPath(), Path.of(System.getProperty("power.run"))) || mc.level != null) {
                throw new IllegalStateException("Requires the isolated perf run directory");
            }
            started = true;
            if (PerfTrace.ENABLED) {
                PerfTrace.open();
            }
            if (FrameAudit.ENABLED || ChunkProbe.ENABLED || VisibilityProbe.ENABLED) {
                NeoForge.EVENT_BUS.register(FrameAudit.class);
            }
            if (ChunkProbe.ENABLED) {
                ChunkProbe.begin();
            }
            final boolean baseline = "baseline".equals(System.getProperty("power.suite"));
            mc.options.applyGraphicsPreset(GraphicsPreset.FANCY);
            mc.options.improvedTransparency().set(Boolean.getBoolean("power.oit"));
            System.out.println("PERF OIT " + mc.options.improvedTransparency().get());
            mc.options.renderDistance().set(baseline ? 16 : 22);
            mc.options.simulationDistance().set(baseline ? 12 : 20);
            PowerDrone.radius = Double.parseDouble(System.getProperty("power.radius", "32"));
            if (BOBBING || NearProbe.ENABLED) {
                mc.options.bobView().set(true);
                mc.options.renderDistance().set(8);
                mc.options.simulationDistance().set(6);
                PowerDrone.radius = 3;
            }
            DeviceBlockEntity.relayRadius = PowerDrone.radius;
            PowerDrone.amplitude = Double.parseDouble(System.getProperty("power.amplitude", "4"));
            PowerDrone.movement = (port, pos) -> {
                long before = System.nanoTime();
                port.moveTo(pos);
                moveTime += System.nanoTime() - before;
                moves++;
            };
            frames = log("frames", "stage,end_ns,frame_ns,extract_ns,tracked,visible,links,"
                + "width,height,iconified,edges,surfaces,age,oit_passes,view_mismatches"
                + ",culling_mode,culling_candidates,culling_visible,culling_frustum_rejected"
                + ",culling_occlusion_tests,culling_occlusion_rejected"
                + (VisibilityProbe.ENABLED ? VisibilityProbe.HEADER : "")
                + (FrameAudit.ENABLED ? ",window,audit,verify_ns,submit_ns" : ""));
            ticks = log("ticks", "stage,end_ns,tick_ns,moves,move_ns,server_tick,pre_ns");
            stages = log("stages", "stage,n,pitch,movers,display,layers,start_ns,end_ns,samples,"
                + "initial_ns,first_frame_ns,setup_ns,throttle,host_ns,detach_ns,attach_ns,warm_max_ns,links_ready_ns,boxes,oit"
                + PlacementTrial.HEADER);
            String world = "Perf-" + System.currentTimeMillis();
            var settings = new LevelSettings(world, GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(932L, false, false),
                WorldPresets::createTestWorldDimensions, mc.gui.screen());
            return;
        }
        if (quit) {
            mc.stop();
            return;
        }
        if (reload) {
            reload = false;
            mc.reloadResourcePacks().thenRunAsync(() -> {
                System.out.println("PERF RELOADED");
                request = 2;
                reloading = false;
            }, mc);
        }
        if (mc.level != null && mc.player != null && mc.gui.screen() == null && mc.gui.overlay() == null) {
            if (!ready) {
                ready = true;
                request = 0;
            }
            if (NearProbe.ENABLED) {
                mc.player.setYRot(NearProbe.YAW);
                mc.player.setXRot(NearProbe.PITCH);
                return;
            }
            mc.player.setYRot(0);
            mc.player.setXRot(VisibilityProbe.ENABLED ? VisibilityProbe.pitch(active) : 90);
        }
    }

    @SubscribeEvent
    public static void pre(ServerTickEvent.Pre event) {
        tickStart = System.nanoTime();
        cpuStart = CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : 0;
        moves = 0;
        moveTime = 0;
        if (MixedProbe.ENABLED && active > 0) {
            MixedProbe.rotate();
        }
    }

    @SubscribeEvent
    public static void server(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (quit || server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        final var level = server.overworld();
        if (PerfTrace.ENABLED) {
            PerfTrace.record(server, serverStage);
        }
        if (continuity != null) {
            continuity.post(server, tickStart);
        }
        if (placement != null) {
            placement.sample(server);
        }
        if (ChunkProbe.ENABLED && serverStage == 1) {
            if (ChunkProbe.tick(level, moves)) {
                PerfTrace.close();
                ticks.close();
                quit = true;
            } else if (!placement.pending.finished()) {
                advance(level);
            }
            return;
        }
        if (placement != null && !placement.pending.finished()) {
            advance(level);
            return;
        }
        if (request >= 0) {
            if (continuity != null) {
                continuity.next();
            } else if (request == 1 && "acceptance".equals(System.getProperty("power.suite", "acceptance"))) {
                continuity = new Continuity(server.getTickCount(), tickStart);
            }
            serverStage = request;
            request = -1;
            active = -1;
            ticks.flush();
            if (serverStage == SCENES.size()) {
                PerfTrace.close();
                ticks.close();
                if (continuity != null) {
                    Continuity completed = continuity;
                    continuity = null;
                    completed.save();
                }
                System.out.println("PERF COMPLETE");
                quit = true;
                return;
            }
            if (serverStage == 0) {
                server.getPlayerList().getPlayers().getFirst().setGameMode(GameType.SPECTATOR);
            }
            if (NearProbe.ENABLED) {
                NearProbe.position(server.getPlayerList().getPlayers().getFirst(), level, serverStage);
            } else if (serverStage == 0) {
                var player = server.getPlayerList().getPlayers().getFirst();
                int height = "baseline".equals(System.getProperty("power.suite")) ? 192 : 272;
                player.teleportTo(level, 0.5, BOBBING ? 108 : height, 0.5, Set.of(), 0, 90, true);
            }
            detachTime = 0;
            attachTime = 0;
            if (ChunkProbe.ENABLED) {
                ChunkProbe.resetFrames();
            }
            placement = new PlacementTrial();
            if (PlacementTrial.MODE.equals("staged") && serverStage > 0) {
                setup(level, SCENES.get(serverStage), placement.pending);
                advance(level);
            } else {
                placement.burst(level.getData(AnvilPowerTest.NETWORK), () -> setup(level, SCENES.get(serverStage), Runnable::run));
                placed();
            }
            return;
        }
        // 不论搭建方式，全部宿主就绪后的热拔插仍是整网一次提交。
        if (!MixedProbe.ENABLED && settle > 0 && serverStage > 0 && SCENES.get(serverStage).count() >= 2048) {
            if (settle == 25) {
                detachTime = switchAll(level, false);
            } else if (settle == 24) {
                attachTime = switchAll(level, true);
                System.out.println("PERF SWITCH " + serverStage + " host=" + hostTime / 1e6 + " commit=" + (setupTime - hostTime) / 1e6
                    + " detach=" + detachTime / 1e6 + " attach=" + attachTime / 1e6);
            }
        }
        if (settle > 0 && --settle == 0) {
            expected = GridState.DISCONNECTED;
            if (!BLOCKS.isEmpty() || !DRONES.isEmpty()) {
                Vec3 point = BLOCKS.isEmpty() ? DRONES.getFirst().getBoundingBox().getCenter() : Vec3.atCenterOf(BLOCKS.iterator().next());
                var grids = level.getData(AnvilPowerTest.NETWORK).at(point);
                if (grids.size() != 1) {
                    throw new IllegalStateException("Expected one connected grid");
                }
                expected = grids.iterator().next();
            }
            int n = expected.size();
            System.out.println("PERF READY " + serverStage + " size=" + n + " moves=" + moves);
            int load = MixedProbe.ENABLED && serverStage > 0 ? 1 : 0;
            if (n != SCENES.get(serverStage).count() + load) {
                throw new IllegalStateException("Unexpected network size " + n);
            }
            placementFields = placement.fields();
            placement = null;
            active = serverStage;
            return;
        }
        if (active >= 0) {
            long[] times = server.getTickTimesNanos();
            long duration = times[server.getTickCount() % times.length];
            ticks.println(serverStage + "," + System.nanoTime() + "," + duration + "," + moves + "," + moveTime
                + "," + server.getTickCount() + "," + tickStart);
            if (duration >= 100_000_000L) {
                long cpu = cpuStart == 0 ? 0 : CPU.getCurrentThreadCpuTime() - cpuStart;
                System.out.println("PERF SPIKE tick=" + server.getTickCount() + " total=" + duration / 1e6 + " move=" + moveTime / 1e6
                    + " cpu=" + cpu / 1e6 + " uptime=" + ManagementFactory.getRuntimeMXBean().getUptime());
            }
        }
    }

    private static long switchAll(ServerLevel level, boolean connect) {
        PerfTrace.label(connect ? "attach" : "detach");
        long before = System.nanoTime();
        level.getData(AnvilPowerTest.NETWORK).batch(batch -> {
            for (var pos : BLOCKS) {
                if (!(level.getBlockEntity(pos) instanceof DeviceBlockEntity device)) {
                    throw new IllegalStateException("Missing loaded block at " + pos);
                }
                if (connect) {
                    device.attach();
                } else {
                    device.detach();
                }
            }
            for (var drone : DRONES) {
                if (connect) {
                    drone.attach();
                } else {
                    drone.detach();
                }
            }
        });
        long elapsed = System.nanoTime() - before;
        Vec3 point = BLOCKS.isEmpty() ? DRONES.getFirst().getBoundingBox().getCenter() : Vec3.atCenterOf(BLOCKS.iterator().next());
        if (!connect && !level.getData(AnvilPowerTest.NETWORK).at(point).isEmpty()) {
            throw new IllegalStateException("Failed to disconnect grid");
        }
        return elapsed;
    }

    private static void advance(ServerLevel level) {
        placement.advance(level.getData(AnvilPowerTest.NETWORK));
        if (placement.pending.finished()) {
            placed();
        }
    }

    private static void placed() {
        setupTime = placement.work;
        hostTime = placement.host;
        settle = serverStage == 0 ? 180 : 40;
        System.out.println("PERF SETUP " + serverStage + " " + SCENES.get(serverStage) + " ms=" + setupTime / 1e6
            + " placement" + placement.fields());
    }

    private static void setup(ServerLevel level, PerfScene scene, Consumer<Runnable> operations) {
        if (VisibilityProbe.ENABLED) {
            VisibilityProbe.build(level, serverStage, operations);
        }
        List<BlockPos> places = new ArrayList<>();
        List<BlockPos> eligible = new ArrayList<>();
        for (int y = 0; y < scene.layers(); y++) {
            for (int z = 0; z < scene.depth(); z++) {
                for (int x = 0; x < scene.width(); x++) {
                    int dx = x * scene.pitch() - (scene.width() - 1) * scene.pitch() / 2;
                    int dz = z * scene.pitch() - (scene.depth() - 1) * scene.pitch() / 2;
                    var pos = new BlockPos(dx, BOBBING || NearProbe.ENABLED ? 96 : y * scene.pitch(), dz);
                    places.add(pos);
                    if (dx * dx + dz * dz < 115 * 115) {
                        eligible.add(pos);
                    }
                }
            }
        }
        Collections.shuffle(eligible, new Random(Long.getLong("power.seed", 42L)));
        Set<BlockPos> fixed = new HashSet<>(places);
        fixed.removeAll(eligible.subList(0, scene.moving()));
        if (BLOCKS.equals(fixed) && DRONES.size() == scene.moving()) {
            return;
        }
        // 分批模式下这里仅为生成建造指令的时间，宿主执行与提交由 PlacementTrial 分开累计。
        PerfTrace.BLOCKS.begin();
        DRONES.forEach(drone -> operations.accept(drone::discard));
        DRONES.clear();
        for (BlockPos pos : BLOCKS) {
            if (MixedProbe.ENABLED || !fixed.contains(pos)) {
                operations.accept(() -> level.removeBlock(pos, false));
            }
        }
        if (MixedProbe.ENABLED) {
            BLOCKS.clear();
            operations.accept(() -> level.removeBlock(BlockPos.ZERO, false));
        }
        BLOCKS.retainAll(fixed);
        for (BlockPos pos : places) {
            if (fixed.contains(pos) && BLOCKS.add(pos)) {
                operations.accept(() -> {
                    boolean generator = BOBBING && pos.getX() < 0;
                    var block = generator ? AnvilPowerTest.GENERATOR : AnvilPowerTest.LINK_RELAY;
                    level.setBlock(pos, block.getDefaultState(), Block.UPDATE_CLIENTS);
                    if (level.getBlockEntity(pos) instanceof DeviceBlockEntity device) {
                        device.attach();
                        if (generator) {
                            device.adjustGenerator(true);
                        }
                    }
                });
            }
        }
        if (MixedProbe.ENABLED) {
            operations.accept(() -> MixedProbe.setup(level, places.stream().filter(fixed::contains).toList(), scene.count()));
        }
        PerfTrace.BLOCKS.end();
        PerfTrace.DRONES.begin();
        final int origin = level.getServer().getTickCount();
        for (int i = 0; i < scene.moving(); i++) {
            Vec3 base = Vec3.atCenterOf(eligible.get(i));
            int phase = (37 * i) % 160;
            operations.accept(() -> spawn(level, base, phase + (level.getServer().getTickCount() - origin)));
        }
        PerfTrace.DRONES.end();
    }

    // 以同一个世界刻作为相位原点，先放下的运动元件不暂停，后放下的元件追上同一时间线。
    private static void spawn(ServerLevel level, Vec3 base, int phase) {
        var drone = new PowerDrone(AnvilPowerTest.LINK_RELAY_DRONE.get(), level);
        drone.seedPhase(phase);
        double offset = PowerDrone.amplitude * Math.sin(2 * Math.PI * Math.floorMod(phase, 160) / 160);
        drone.setPos(base.x + offset, base.y - drone.getBbHeight() / 2, base.z);
        if (!level.addFreshEntity(drone)) {
            throw new IllegalStateException("Failed to spawn drone");
        }
        DRONES.add(drone);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeExtract(ExtractLevelRenderStateEvent event) {
        extracted = active;
        if (BOBBING && extracted > 0) {
            // 固定原版 bobView 的输入，保留游戏实际的投影、深度及透明度管线。两个阶段不重新建场。
            var camera = event.getRenderState().cameraRenderState.entityRenderState;
            if (!camera.isPlayer || !event.getOptionsRenderState().bobView) {
                throw new IllegalStateException("View bobbing unavailable");
            }
            camera.bob = extracted == 1 ? 0 : 0.1f;
            camera.backwardsInterpolatedWalkDistance = 0.25f;
        }
        String mode = extracted < 0 ? "off" : SCENES.get(extracted).display();
        if (ChunkProbe.ENABLED && extracted < 0) {
            mode = "full";
        }
        PowerRangeRenderEvents.showLinks = mode.equals("full") || mode.equals("links");
        PowerRangeRenderEvents.showRanges = mode.equals("full") || mode.equals("shell");
        if (FrameAudit.ENABLED) {
            FrameAudit.start(last, start);
        }
        if (VisibilityProbe.ENABLED) {
            VisibilityProbe.begin(event, extracted, last, frameStage == extracted ? start : 0);
        }
        final float partialTick = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var sources = event.getLevel().getData(AnvilPowerTest.SOURCES);
        tracked = sources.size();
        final GridState grid = expected;
        displayedGrid = 0;
        mismatches = 0;
        visible = 0;
        links = 0;
        boolean checkViews = !FrameAudit.ENABLED || FrameAudit.checkViews();
        if (!mode.equals("off") && (!FrameAudit.ENABLED || FrameAudit.scan())) {
            for (RangeSource source : sources) {
                GridView view = source.view();
                if (ChunkProbe.ENABLED) {
                    if (displayedGrid == 0) {
                        displayedGrid = view.gridId();
                    }
                    if (view.gridId() != displayedGrid || view.deficit() || view.lit()
                        || (view.gridId() == 0 && !ChunkProbe.CONTROL)) {
                        displayedGrid = -1;
                    }
                } else if (checkViews && (view.gridId() != grid.id() || view.deficit() != (grid.balance() < 0) || view.lit())) {
                    // 稳态场景只有中继和关闭的发电机，缺电的混合场另有一个不显示范围的灯。
                    mismatches++;
                    if (VisibilityProbe.ENABLED && start > 0 && frameStage == extracted) {
                        VisibilityProbe.mismatch(source, grid.id());
                    }
                }
                if (view.gridId() != 0 && event.getFrustum().isVisible(source.displayRange(partialTick).bounds())) {
                    visible++;
                    if (source.isLinkRelay() && PowerRangeRenderEvents.showLinks) {
                        links++;
                    }
                }
            }
        }
        extractStart = System.nanoTime();
        if (FrameAudit.ENABLED) {
            FrameAudit.scanned(extractStart);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterExtract(ExtractLevelRenderStateEvent event) {
        extractTime = System.nanoTime() - extractStart;
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        long now = System.nanoTime();
        long interval = now - last;
        Continuity ongoing = continuity;
        if (ongoing != null && last > 0) {
            ongoing.frame(interval);
        }
        PlacementTrial building = placement;
        if (building != null && last > 0) {
            building.frame(interval);
        }
        if (ChunkProbe.ENABLED && last > 0) {
            ChunkProbe.frame(interval, tracked, displayedGrid, extractTime, FrameAudit.takeSubmit());
            extractTime = 0;
        }
        last = now;
        int id = extracted;
        if (id < 0 || id != active || quit || reloading || request >= 0) {
            return;
        }
        if (frameStage != id) {
            frameStage = id;
            initial = extractTime;
            firstFrame = interval;
            firstShown = now - interval;
            linksReady = PowerRangeRenderEvents.emittedLinks > 0 ? interval : 0;
            warmMax = interval;
            captured = false;
            warmUntil = now + 2_200_000_000L;
            start = 0;
            samples = 0;
            return;
        }
        if (interval >= 100_000_000L && start != 0) {
            System.out.println("PERF LONG FRAME stage=" + id + " total=" + interval / 1e6 + " extract=" + extractTime / 1e6
                + " uptime=" + ManagementFactory.getRuntimeMXBean().getUptime());
        }
        if (!captured && id > 0) {
            warmMax = Math.max(warmMax, interval);
        }
        if (linksReady == 0 && PowerRangeRenderEvents.emittedLinks > 0) {
            linksReady = now - firstShown;
        }
        if (!captured && id > 0 && now >= warmUntil - 1_200_000_000L) {
            captured = true;
            var game = Minecraft.getInstance();
            Screenshot.grab(game.gameDirectory, "perf-" + id + ".png", game.gameRenderer.mainRenderTarget(), 1, message -> {});
        }
        if (now < warmUntil) {
            return;
        }
        if (start == 0) {
            start = now;
            return;
        }
        var mc = Minecraft.getInstance();
        var w = mc.getWindow();
        frames.println(id + "," + now + "," + interval + "," + extractTime + "," + tracked + "," + visible + "," + links + ","
            + w.getWidth() + "," + w.getHeight() + "," + w.isIconified() + "," + PowerRangeRenderEvents.emittedLinks + ","
            + PowerRangeRenderEvents.drawnRanges + "," + PowerRangeRenderEvents.linkAge + "," + PowerRangeRenderEvents.oitPasses
            + "," + mismatches + "," + PowerRangeRenderEvents.cullingMode + ","
            + PowerRangeRenderEvents.cullingCandidates + "," + PowerRangeRenderEvents.cullingVisible + ","
            + PowerRangeRenderEvents.cullingFrustumRejected + "," + PowerRangeRenderEvents.cullingOcclusionTests + ","
            + PowerRangeRenderEvents.cullingOcclusionRejected
            + (VisibilityProbe.ENABLED ? VisibilityProbe.sample(id) : "")
            + (FrameAudit.ENABLED ? FrameAudit.sample() : ""));
        samples++;
        PerfScene scene = SCENES.get(id);
        if (now - start >= scene.seconds() * 1_000_000_000L) {
            if (VisibilityProbe.ENABLED && id == 0 && !VisibilityProbe.loaded(mc, now - start)) {
                return;
            }
            String line = id + "," + scene.count() + "," + scene.pitch() + "," + scene.moving() + "," + scene.display() + ","
                + scene.layers() + "," + start + "," + now + "," + samples + "," + initial + "," + firstFrame + "," + setupTime + ","
                + mc.getFramerateLimitTracker().getThrottleReason() + "," + hostTime + "," + detachTime + "," + attachTime + ","
                + warmMax + "," + linksReady + "," + MixedProbe.boxes(scene.count()) + ","
                + Boolean.getBoolean("power.oit") + placementFields;
            System.out.println("PERF DRAW " + id + " oit=" + mc.options.improvedTransparency().get()
                + " passes=" + PowerRangeRenderEvents.oitPasses + " preset=" + mc.options.graphicsPreset().get()
                + " vsync=" + mc.options.enableVsync().get());
            stages.println(line);
            stages.flush();
            frames.flush();
            System.out.println("PERF RESULT " + line);
            if (id + 1 == SCENES.size()) {
                stages.close();
                frames.close();
            }
            if (id == 1 && id + 1 < SCENES.size() && Boolean.getBoolean("power.reload")) {
                reloading = true;
                reload = true;
            } else {
                request = id + 1;
            }
        }
    }
}
