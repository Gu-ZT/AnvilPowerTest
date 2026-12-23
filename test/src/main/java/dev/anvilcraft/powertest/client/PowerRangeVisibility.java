package dev.anvilcraft.powertest.client;

import dev.anvilcraft.power.PowerRange;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/// 为电网范围提供可切换、可观测的客户端可见性筛选。
///
/// 默认只使用原版视锥测试。遮挡模式仅在每个范围的九个采样点都被同一个完整、不透明方块挡住时才剔除，
/// 并限制每帧的新射线数量；缓存失效时保守地保留范围，不因过期结果隐藏几何。
final class PowerRangeVisibility {
    private static final String OFF = "off";
    private static final String FRUSTUM = "frustum";
    private static final String OCCLUSION = "occlusion";
    private static final int OCCLUSION_BUDGET = 48;
    private static final long CACHE_LIFETIME = 3;
    private static final double CAMERA_MOVE_SQR = 0.25;

    private final String mode;
    private final Map<Long, PowerRangeOcclusionSample> cache = new HashMap<>();
    private Vec3 lastCamera;
    private long frame;
    private int candidates;
    private int visible;
    private int frustumRejected;
    private int occlusionTests;
    private int occlusionRejected;

    PowerRangeVisibility() {
        String configured = System.getProperty("power.culling",
            System.getProperty("anvilpowertest.culling", FRUSTUM));
        this.mode = normalize(configured);
    }

    void beginFrame(Vec3 camera) {
        if (this.lastCamera != null && this.lastCamera.distanceToSqr(camera) > CAMERA_MOVE_SQR) {
            this.cache.clear();
        }
        this.lastCamera = camera;
        this.frame++;
        this.candidates = 0;
        this.visible = 0;
        this.frustumRejected = 0;
        this.occlusionTests = 0;
        this.occlusionRejected = 0;
    }

    boolean isVisible(Level level, Frustum frustum, long sourceId, PowerRange range) {
        this.candidates++;
        if (OFF.equals(this.mode)) {
            this.visible++;
            return true;
        }
        if (!frustum.isVisible(range.bounds())) {
            this.frustumRejected++;
            return false;
        }
        if (!OCCLUSION.equals(this.mode)) {
            this.visible++;
            return true;
        }
        PowerRangeOcclusionSample sample = this.cache.get(sourceId);
        if (sample != null && sample.matches(range.bounds(), this.frame, CACHE_LIFETIME)) {
            if (sample.occluded()) {
                this.occlusionRejected++;
                return false;
            }
            this.visible++;
            return true;
        }
        if (this.occlusionTests >= OCCLUSION_BUDGET) {
            this.visible++;
            return true;
        }
        this.occlusionTests++;
        boolean occluded = this.isOccluded(level, range.bounds());
        this.cache.put(sourceId, new PowerRangeOcclusionSample(range.bounds(), occluded, this.frame));
        if (occluded) {
            this.occlusionRejected++;
            return false;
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

    void clear() {
        this.cache.clear();
        this.lastCamera = null;
    }

    private boolean isOccluded(Level level, AABB bounds) {
        if (this.lastCamera == null || bounds.inflate(0.01).contains(this.lastCamera)) {
            return false;
        }
        Vec3 center = new Vec3(
            (bounds.minX + bounds.maxX) * 0.5,
            (bounds.minY + bounds.maxY) * 0.5,
            (bounds.minZ + bounds.maxZ) * 0.5
        );
        BlockPos occluder = this.occluder(level, center);
        if (occluder == null) {
            return false;
        }
        for (int x = 0; x <= 1; x++) {
            for (int y = 0; y <= 1; y++) {
                for (int z = 0; z <= 1; z++) {
                    Vec3 corner = new Vec3(
                        x == 0 ? bounds.minX : bounds.maxX,
                        y == 0 ? bounds.minY : bounds.maxY,
                        z == 0 ? bounds.minZ : bounds.maxZ
                    );
                    BlockPos next = this.occluder(level, corner);
                    if (!occluder.equals(next)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private BlockPos occluder(Level level, Vec3 target) {
        BlockHitResult hit = level.clip(new ClipContext(
            this.lastCamera,
            target,
            ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,
            CollisionContext.empty()
        ));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos position = hit.getBlockPos();
        BlockState state = level.getBlockState(position);
        if (!state.isSolidRender() || !state.isCollisionShapeFullBlock(level, position)) {
            return null;
        }
        return position;
    }

    private static String normalize(String configured) {
        if (configured == null) {
            return FRUSTUM;
        }
        String value = configured.toLowerCase(Locale.ROOT);
        if (OFF.equals(value) || FRUSTUM.equals(value) || OCCLUSION.equals(value)) {
            return value;
        }
        return FRUSTUM;
    }
}
