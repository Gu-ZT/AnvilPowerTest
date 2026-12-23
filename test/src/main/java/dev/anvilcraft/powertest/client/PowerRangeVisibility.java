package dev.anvilcraft.powertest.client;

import dev.anvilcraft.power.PowerRange;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.RenderShape;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;

import java.util.Locale;

/// 默认只用原版视锥；实验遮挡只读当前帧附近方块，不跨帧保留任何遮挡结论。
final class PowerRangeVisibility {
    private static final String OFF = "off";
    private static final String FRUSTUM = "frustum";
    private static final String LINKS = "links";
    private static final String OCCLUSION = "occlusion";
    private final OpaqueLayer layer = new OpaqueLayer();
    private String mode = FRUSTUM;
    private int candidates;
    private int visible;
    private int frustumRejected;
    private int occlusionTests;
    private int occlusionRejected;

    PowerRangeVisibility() {
        this.setMode(System.getProperty("power.culling", System.getProperty("anvilpowertest.culling", FRUSTUM)));
    }

    void setMode(String configured) {
        String value = configured.toLowerCase(Locale.ROOT);
        this.mode = switch (value) {
            case OFF, LINKS, OCCLUSION -> value;
            default -> FRUSTUM;
        };
    }

    boolean cullLinks() {
        return LINKS.equals(this.mode);
    }

    boolean keepLinkGroups() {
        return this.cullLinks() || this.layer.ready();
    }

    void beginFrame(ExtractLevelRenderStateEvent event) {
        this.candidates = 0;
        this.visible = 0;
        this.frustumRejected = 0;
        this.occlusionTests = 0;
        this.occlusionRejected = 0;
        this.layer.reset();
        if (OCCLUSION.equals(this.mode)) {
            var level = event.getLevel();
            var renderer = Minecraft.getInstance().levelRenderer;
            long fade = Util.toMillis(event.getOptionsRenderState().chunkSectionFadeInTime);
            this.layer.prepare(event.getRenderState().cameraRenderState.pos, event.getCamera().forwardVector(), pos -> {
                var state = level.getBlockState(pos);
                return state.isSolidRender() && state.getRenderShape() == RenderShape.MODEL && state.isCollisionShapeFullBlock(level, pos)
                    && renderer.isSectionCompiledAndVisible(pos, fade);
            });
        }
    }

    boolean isVisible(Frustum frustum, PowerRange range) {
        this.candidates++;
        if (!OFF.equals(this.mode) && !frustum.isVisible(range.bounds())) {
            this.frustumRejected++;
            return false;
        }
        if (this.layer.ready()) {
            this.occlusionTests++;
            if (this.layer.hides(range.bounds())) {
                this.occlusionRejected++;
                return false;
            }
        }
        this.visible++;
        return true;
    }

    PowerRangeVisibilityStats stats() {
        return new PowerRangeVisibilityStats(
            this.mode,
            this.candidates,
            this.visible,
            this.frustumRejected,
            this.occlusionTests,
            this.occlusionRejected
        );
    }
}
