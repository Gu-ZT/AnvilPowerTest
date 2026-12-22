package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.anvilcraft.power.PowerRange;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** 在提取阶段按电网生成外壳。提交阶段只读快照，不访问世界、实体或上一帧的可变状态。 */
public final class PowerRangeRenderer {
    private static final Identifier STRIPE = Identifier.fromNamespaceAndPath("anvilpower", "textures/misc/range_stripe.png");
    private static final int DEFICIT_RGB = 0xFF2020;
    private static final int FILL_ALPHA = 0x20000000;
    private static final int STRIPE_ALPHA = 0x58000000;
    private final Map<Long, CachedShell> cache = new HashMap<>();

    /** 只散列电网身份，负载变化、过载、旋转和时间都不会造成闪色。 */
    public static int color(long gridId) {
        int hash = Mth.murmurHash3Mixer(Long.hashCode(gridId));
        return Mth.hsvToRgb((hash & 0xFFFF) / 65536f, 0.76f, 1f) & 0xFFFFFF;
    }

    public Frame extract(Map<Long, List<PowerRange>> groups, long gameTime, float partialTick) {
        return extract(groups, Set.of(), gameTime, partialTick);
    }

    /** 缺电只影响本帧的条纹颜色，不改变已提取的帧，也不触发外壳重新裁剪。 */
    public Frame extract(Map<Long, List<PowerRange>> groups, Set<Long> deficits, long gameTime, float partialTick) {
        cache.keySet().retainAll(groups.keySet());
        List<Shell> shells = new ArrayList<>();
        groups.forEach((id, ranges) -> {
            if (id == 0 || ranges.isEmpty()) return;
            CachedShell cached = cache.get(id);
            if (cached == null || !cached.ranges.equals(ranges)) {
                cached = new CachedShell(List.copyOf(ranges), MeshUnion.build(ranges), color(id));
                cache.put(id, cached);
            }
            shells.add(new Shell(cached.mesh, cached.rgb, deficits.contains(id) ? DEFICIT_RGB : cached.rgb));
        });
        return new Frame(shells, (gameTime % 40 + partialTick) / 40.0);
    }

    private record CachedShell(List<PowerRange> ranges, RangeMesh mesh, int rgb) {}
    private record Shell(RangeMesh mesh, int rgb, int stripeRgb) {}

    public static final class Frame {
        private final List<Shell> shells;
        private final double phase;

        private Frame(List<Shell> shells, double phase) {
            this.shells = shells;
            this.phase = phase;
        }

        public void submit(PoseStack poses, SubmitNodeCollector collector, Vec3 camera) {
            if (shells.isEmpty()) return;
            collector.submitCustomGeometry(poses, RenderTypes.debugQuads(),
                (pose, buffer) -> drawFill(pose, buffer, camera));
            collector.submitCustomGeometry(poses, RenderTypes.entityTranslucentEmissive(STRIPE),
                (pose, buffer) -> drawStripes(pose, buffer, camera));
            collector.submitCustomGeometry(poses, RenderTypes.linesTranslucentNoDepthWrite(),
                (pose, buffer) -> drawLines(pose, buffer, camera));
        }

        void drawFill(PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera) {
            for (Shell shell : shells) {
                int color = FILL_ALPHA | shell.rgb;
                emitQuads(shell.mesh, p -> vertex(buffer, pose, p, camera, color));
            }
        }

        void drawStripes(PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera) {
            // 只减去相机附近的整数个周期，远离原点仍有浮点精度，移动相机不会拖动条纹。
            double offset = Math.floor(project(camera)) + phase;
            for (Shell shell : shells) {
                int color = STRIPE_ALPHA | shell.stripeRgb;
                emitQuads(shell.mesh, p -> vertex(buffer, pose, p, camera, color)
                    .setUv((float) (project(p) - offset), 0.5f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setUv2(240, 240).setNormal(0, 1, 0));
            }
        }

        void drawLines(PoseStack.Pose pose, VertexConsumer buffer, Vec3 camera) {
            for (Shell shell : shells) {
                for (RangeMesh.Edge edge : shell.mesh.edges()) {
                    Vec3 direction = edge.direction();
                    lineVertex(buffer, pose, edge.start(), camera, direction, shell.rgb);
                    lineVertex(buffer, pose, edge.end(), camera, direction, shell.rgb);
                }
            }
        }
    }

    private static double project(Vec3 p) {
        return (p.x + p.y + p.z) * 0.65;
    }

    private static void emitQuads(RangeMesh mesh, Consumer<Vec3> vertex) {
        for (List<Vec3> polygon : mesh.faces()) {
            // 两个相邻扇形三角形合为一张四边形，奇数剩余的三角形重复末顶点。
            for (int i = 1; i + 1 < polygon.size(); i += 2) {
                vertex.accept(polygon.getFirst());
                vertex.accept(polygon.get(i));
                vertex.accept(polygon.get(i + 1));
                vertex.accept(polygon.get(Math.min(i + 2, polygon.size() - 1)));
            }
        }
    }

    private static VertexConsumer vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, Vec3 camera, int color) {
        return buffer.addVertex(pose, (float) (p.x - camera.x), (float) (p.y - camera.y), (float) (p.z - camera.z))
            .setColor(color);
    }

    private static void lineVertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 p, Vec3 camera, Vec3 dir, int rgb) {
        vertex(buffer, pose, p, camera, 0xD0000000 | rgb)
            .setNormal(pose, (float) dir.x, (float) dir.y, (float) dir.z).setLineWidth(1.8f);
    }
}
