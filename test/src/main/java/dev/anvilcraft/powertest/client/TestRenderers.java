package dev.anvilcraft.powertest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.client.PowerRangeRenderer;
import dev.anvilcraft.powertest.AnvilPowerTest;
import dev.anvilcraft.powertest.PowerDrone;
import dev.anvilcraft.powertest.RangeSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@EventBusSubscriber(modid = AnvilPowerTest.ID, value = Dist.CLIENT)
public final class TestRenderers {
    private static final PowerRangeRenderer RENDERER = new PowerRangeRenderer();
    private static final ContextKey<PowerRangeRenderer.Frame> RANGES = new ContextKey<>(
        Identifier.fromNamespaceAndPath(AnvilPowerTest.ID, "ranges"));

    private TestRenderers() {}

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        var level = event.getLevel();
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Map<Long, List<PowerRange>> groups = new LinkedHashMap<>();
        Set<Long> deficits = new HashSet<>();
        for (RangeSource source : level.getData(AnvilPowerTest.SOURCES)) {
            var view = source.view();
            long grid = view.gridId();
            if (grid == 0) continue;
            var range = source.displayRange(partial);
            if (event.getFrustum().isVisible(range.bounds())) {
                groups.computeIfAbsent(grid, ignored -> new ArrayList<>()).add(range);
                if (view.deficit()) deficits.add(grid);
            }
        }
        event.getRenderState().setRenderData(RANGES, RENDERER.extract(groups, deficits, level.getGameTime(), partial));
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        var state = event.getLevelRenderState();
        var frame = state.getRenderData(RANGES);
        if (frame != null) frame.submit(event.getPoseStack(), event.getSubmitNodeCollector(), state.cameraRenderState.pos);
    }

    public static final class DroneState extends EntityRenderState {
        final BlockModelRenderState core = new BlockModelRenderState();
    }

    public static final class DroneRenderer extends EntityRenderer<PowerDrone, DroneState> {
        private static final BlockDisplayContext DISPLAY = BlockDisplayContext.create();
        private final BlockModelResolver models;

        public DroneRenderer(EntityRendererProvider.Context context) {
            super(context);
            models = context.getBlockModelResolver();
        }

        @Override
        public DroneState createRenderState() {
            return new DroneState();
        }

        @Override
        public void extractRenderState(PowerDrone drone, DroneState state, float partialTick) {
            super.extractRenderState(drone, state, partialTick);
            var block = drone.isRelay() ? AnvilPowerTest.RELAY : AnvilPowerTest.GENERATOR;
            models.update(state.core, block.getDefaultState().setValue(BlockStateProperties.LIT, drone.view().lit()), DISPLAY);
        }

        @Override
        public void submit(DroneState state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
            super.submit(state, poses, collector, camera);
            poses.pushPose();
            poses.scale(0.6f, 0.6f, 0.6f);
            poses.translate(-0.5f, 0, -0.5f);
            state.core.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            poses.popPose();
        }
    }
}
