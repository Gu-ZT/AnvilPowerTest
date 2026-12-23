package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import dev.anvilcraft.power.extension.SideRelay;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangeRenderingTest {
    @Test
    void movingTextureCoordinatesDoNotMoveTheGeometry() {
        var turn = new Quaterniond().rotationY(Math.PI / 2);
        var box = new OrientedBox(Vec3.ZERO, new Vec3(5, 1, 2), turn);
        var ball = new Sphere(Vec3.ZERO, 3);
        for (PowerRange range : new PowerRange[]{box, ball}) {
            VertexSample first = this.draw(range, 0);
            VertexSample next = this.draw(range, 10);
            assertEquals(first.position(), next.position());
            assertEquals(0.25f, first.stripeU() - next.stripeU(), 1e-5);
            assertEquals(first, this.draw(range, 40));
            if (range == box) {
                assertEquals(5, Math.abs(first.position().z), 1e-5);
                assertEquals(2, Math.abs(first.position().x), 1e-5);
            } else {
                assertEquals(ball.radius(), first.position().length(), 1e-5);
            }
        }
    }

    @Test
    void joinedShapesUseOneGridColorAndOneWorldSpaceStripeFieldAtLargeCoordinates() {
        var camera = new Vec3(28_000_000.625, 70.5, -1_000_000.125);
        var box = new OrientedBox(camera.add(3, 2, 5), new Vec3(4.5, 1.5, 1.5), new Quaterniond().rotationY(0.37));
        var ball = new Sphere(box.center().add(3, 1, -2), 2.5);
        var renderer = new PowerRangeRenderer();
        var frame = renderer.extract(Map.of(31L, List.of(box, ball)), 9, 0.25f);
        int rgb = PowerRangeRenderer.color(31);
        assertNotEquals(rgb, PowerRangeRenderer.color(32));
        // 模拟另一个提取帧发生拆网，不能修改已提交帧的颜色或几何。
        renderer.extract(Map.of(31L, List.of(box), 32L, List.of(ball)), 15, 0);
        var pose = new PoseStack().last();
        var format = DefaultVertexFormat.ENTITY;
        var lineFormat = DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH;
        try (var faces = new ByteBufferBuilder(65536); var lines = new ByteBufferBuilder(16384)) {
            var quads = new BufferBuilder(faces, PrimitiveTopology.QUADS, format);
            var edges = new BufferBuilder(lines, PrimitiveTopology.LINES, lineFormat);
            frame.drawStripes(pose, quads, camera);
            frame.drawLines(pose, edges, camera);
            try (var surface = quads.buildOrThrow(); var border = edges.buildOrThrow()) {
                var bytes = surface.vertexBuffer();
                assertTrue(surface.drawState().vertexCount() > 24);
                double origin = Math.floor((camera.x + camera.y + camera.z) * 0.65);
                for (int i = 0; i < surface.drawState().vertexCount(); i++) {
                    int base = i * format.getVertexSize();
                    Vec3 p = camera.add(bytes.getFloat(base), bytes.getFloat(base + 4), bytes.getFloat(base + 8));
                    double u = (p.x + p.y + p.z) * 0.65 - origin - 9.25 / 40;
                    assertEquals(u, bytes.getFloat(base + format.getElement("UV0").offset()), 1e-5);
                    assertEquals(rgb, readRgb(bytes, base + format.getElement("Color").offset()));
                }
                for (int i = 0; i < border.drawState().vertexCount(); i++) {
                    int base = i * lineFormat.getVertexSize();
                    assertEquals(rgb, readRgb(border.vertexBuffer(), base + lineFormat.getElement("Color").offset()));
                }
            }
        }
    }

    @Test
    void relayLinesAreIndependentOfVisibleShellsAndTrackMotionAndGridSplits() {
        var renderer = new PowerRangeRenderer();
        var anchor = new Sphere(Vec3.ZERO, 3);
        var moving = new Sphere(new Vec3(3.25, 0, 0), 2.5);
        var closer = moving.at(new Vec3(2.75, 0, 0));
        var apart = moving.at(new Vec3(5.5, 0, 0));
        Map<Long, List<PowerRange>> visible = Map.of(31L, List.of(anchor));
        var before = renderer.extract(visible, Map.of(31L, List.of(anchor, moving)), Set.of(31L), 0, 0);
        var after = renderer.extract(visible, Map.of(31L, List.of(anchor, closer)), Set.of(), 1, 0);
        var tangent = renderer.extract(visible, Map.of(31L, List.of(anchor, apart)), Set.of(), 2, 0);
        Map<Long, List<PowerRange>> split = Map.of(31L, List.of(anchor), 32L, List.of(moving));
        final PowerRangeFrame separate = renderer.extract(split, split, Set.of(), 3, 0);
        assertEquals(List.of(anchor.center(), moving.center()), this.linkVertices(before));
        assertEquals(List.of(anchor.center(), closer.center()), this.linkVertices(after));
        assertTrue(this.linkVertices(tangent).isEmpty());
        assertTrue(this.linkVertices(separate).isEmpty());
    }

    @Test
    void projectedEndpointsKeepTheirOwnFrameAcrossMovementAndReset() {
        var renderer = new PowerRangeRenderer();
        var first = new RelayPoint(1, new Sphere(new Vec3(1, 1, 1), 3));
        var second = new RelayPoint(2, new Sphere(new Vec3(4, 5, 1), 3));
        var closer = new RelayPoint(2, new Sphere(new Vec3(2, 2, 2), 3));
        var far = new RelayPoint(3, new Sphere(new Vec3(15, 0, 0), 3));
        Map<Long, List<PowerRange>> shell = Map.of(31L, List.of());
        var before = renderer.extractAnalytic(shell, Map.of(31L, List.of(first, second, far)), Set.of(), 1, 0);
        var after = renderer.extractAnalytic(shell, Map.of(31L, List.of(first, closer, far)), Set.of(31L), 2, 0);
        renderer.clear();
        assertEquals(1, before.linkCount());
        assertEquals(1, after.linkCount());
        assertEquals(List.of(first.range().center(), second.range().center()), this.linkVertices(before));
        assertEquals(List.of(first.range().center(), closer.range().center()), this.linkVertices(after));
    }

    private List<Vec3> linkVertices(PowerRangeFrame frame) {
        var camera = new Vec3(2.5, -1, 3);
        var vertices = new ArrayList<Vec3>();
        var format = DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH;
        try (var lines = new ByteBufferBuilder(16384)) {
            var edges = new BufferBuilder(lines, PrimitiveTopology.LINES, format);
            frame.drawLines(new PoseStack().last(), edges, camera);
            try (var mesh = edges.buildOrThrow()) {
                var bytes = mesh.vertexBuffer();
                // LINES 会将每个端点写入两次。
                for (int i = 0; i < mesh.drawState().vertexCount(); i += 2) {
                    int pos = i * format.getVertexSize();
                    if (bytes.getFloat(pos + format.getElement("LineWidth").offset()) <= 1.8f) {
                        continue;
                    }
                    assertEquals(PowerRangeRenderer.color(31), readRgb(bytes, pos + format.getElement("Color").offset()));
                    vertices.add(camera.add(bytes.getFloat(pos), bytes.getFloat(pos + 4), bytes.getFloat(pos + 8)));
                }
            }
        }
        return vertices;
    }

    @Test
    void deficitChangesOnlyTheStripesOfTheAffectedGrid() {
        var renderer = new PowerRangeRenderer();
        Map<Long, List<PowerRange>> groups = Map.of(
            31L, List.of(OrientedBox.cube(new Vec3(-8, 0, 0), 2), new Sphere(new Vec3(-6, 0, 0), 1.5)),
            32L, List.of(new Sphere(new Vec3(8, 0, 0), 2)));
        var normal = renderer.extract(groups, 10, 0);
        var deficit = renderer.extract(groups, Set.of(31L), 10, 0);
        var restored = renderer.extract(groups, 10, 0);
        // 先提取三帧再绘制，后续的状态切换不能覆盖前一帧的颜色。
        this.assertLayers(normal, false);
        this.assertLayers(deficit, true);
        this.assertLayers(restored, false);
    }

    @Test
    void mixedFrameKeepsCustomUnionAndAnalyticGridSeparate() {
        final var relay = new SideRelay(new Vec3(-8, 0, 0));
        final var ball = new Sphere(new Vec3(-5, 0, 0), 1.5);
        var analytic = new Sphere(new Vec3(8, 0, 0), 2);
        RangeMesh.register(SideRelay.class, range -> RangeMesh.of(range.body()));
        assertThrows(IllegalArgumentException.class, () -> RangeMesh.register(SideRelay.class, range -> RangeMesh.EMPTY));
        var renderer = new PowerRangeRenderer();
        Map<Long, List<PowerRange>> groups = new LinkedHashMap<>();
        groups.put(32L, List.of(analytic));
        groups.put(31L, List.of(relay, ball));
        final var cpu = renderer.extract(groups, Set.of(31L), 10, 0);
        // 首组只有解析面和连线记录，后续组仍需提交底色、条纹与裁剪后的边框。
        var frame = renderer.extractAnalytic(groups, Map.of(32L, List.of(new RelayPoint(1, analytic))), Set.of(31L), 10, 0);
        var points = List.of(new RelayPoint(2, relay), new RelayPoint(3, ball));
        final var links = renderer.extractAnalytic(groups, Map.of(31L, points), Set.of(), 11, 0);
        renderer.clear();
        assertTrue(frame.hasFaces());
        assertEquals(1, frame.surfaces.size());
        assertEquals(List.of(analytic), frame.surfaces.getFirst().ranges());
        assertEquals(List.of(relay.center(), ball.center()), this.linkVertices(links));
        this.assertLayers(cpu, true);
        this.assertLayers(frame, true);
        assertEquals(new MeshUnion().build(List.of(relay.body(), ball)), new MeshUnion().build(List.of(relay, ball)));
    }

    private void assertLayers(PowerRangeFrame frame, boolean deficit) {
        var pose = new PoseStack().last();
        var fillFormat = DefaultVertexFormat.POSITION_COLOR;
        var stripeFormat = DefaultVertexFormat.ENTITY;
        var lineFormat = DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH;
        try (var fills = new ByteBufferBuilder(65536); var stripes = new ByteBufferBuilder(65536);
             var lines = new ByteBufferBuilder(16384)) {
            var base = new BufferBuilder(fills, PrimitiveTopology.QUADS, fillFormat);
            var bands = new BufferBuilder(stripes, PrimitiveTopology.QUADS, stripeFormat);
            var edges = new BufferBuilder(lines, PrimitiveTopology.LINES, lineFormat);
            frame.drawFill(pose, base, Vec3.ZERO);
            frame.drawStripes(pose, bands, Vec3.ZERO);
            frame.drawLines(pose, edges, Vec3.ZERO);
            try (var fill = base.buildOrThrow(); var stripe = bands.buildOrThrow(); var border = edges.buildOrThrow()) {
                var fillBytes = fill.vertexBuffer();
                var stripeBytes = stripe.vertexBuffer();
                assertEquals(fill.drawState().vertexCount(), stripe.drawState().vertexCount());
                for (int i = 0; i < fill.drawState().vertexCount(); i++) {
                    int fillStart = i * fillFormat.getVertexSize();
                    int stripeStart = i * stripeFormat.getVertexSize();
                    for (int axis = 0; axis < 12; axis += 4) {
                        assertEquals(fillBytes.getFloat(fillStart + axis), stripeBytes.getFloat(stripeStart + axis));
                    }
                    double sum = fillBytes.getFloat(fillStart) + fillBytes.getFloat(fillStart + 4) + fillBytes.getFloat(fillStart + 8);
                    double u = sum * 0.65 - 0.25;
                    assertEquals(u, stripeBytes.getFloat(stripeStart + stripeFormat.getElement("UV0").offset()), 1e-5);
                    long grid = fillBytes.getFloat(fillStart) < 0 ? 31 : 32;
                    int rgb = PowerRangeRenderer.color(grid);
                    int fillColor = fillStart + fillFormat.getElement("Color").offset();
                    int stripeColor = stripeStart + stripeFormat.getElement("Color").offset();
                    assertEquals(rgb, readRgb(fillBytes, fillColor));
                    int expectedStripe = rgb;
                    if (deficit && grid == 31) {
                        expectedStripe = 0xFF2020;
                    }
                    assertEquals(expectedStripe, readRgb(stripeBytes, stripeColor));
                    int fillAlpha = Byte.toUnsignedInt(fillBytes.get(fillColor + 3));
                    int stripeAlpha = Byte.toUnsignedInt(stripeBytes.get(stripeColor + 3));
                    assertTrue(0 < fillAlpha && fillAlpha < stripeAlpha && stripeAlpha < 255);
                }
                var lineBytes = border.vertexBuffer();
                for (int i = 0; i < border.drawState().vertexCount(); i++) {
                    int start = i * lineFormat.getVertexSize();
                    long grid = lineBytes.getFloat(start) < 0 ? 31 : 32;
                    int color = start + lineFormat.getElement("Color").offset();
                    assertEquals(PowerRangeRenderer.color(grid), readRgb(lineBytes, color));
                    assertEquals(0xD0, Byte.toUnsignedInt(lineBytes.get(color + 3)));
                }
            }
        }
    }

    private static int readRgb(ByteBuffer bytes, int index) {
        int red = Byte.toUnsignedInt(bytes.get(index));
        int green = Byte.toUnsignedInt(bytes.get(index + 1));
        int blue = Byte.toUnsignedInt(bytes.get(index + 2));
        return ARGB.color(0, red, green, blue);
    }

    private VertexSample draw(PowerRange range, long time) {
        PoseStack poses = new PoseStack();
        try (var faces = new ByteBufferBuilder(65536); var lines = new ByteBufferBuilder(16384)) {
            var quads = new BufferBuilder(faces, PrimitiveTopology.QUADS, DefaultVertexFormat.ENTITY);
            var edges = new BufferBuilder(lines, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
            var frame = new PowerRangeRenderer().extract(Map.of(1L, List.of(range)), time, 0.5f);
            frame.drawStripes(poses.last(), quads, Vec3.ZERO);
            frame.drawLines(poses.last(), edges, Vec3.ZERO);
            assertTrue(poses.isEmpty());
            try (var surface = quads.buildOrThrow(); var border = edges.buildOrThrow()) {
                assertTrue(border.drawState().vertexCount() > 0);
                var bytes = surface.vertexBuffer();
                var vertex = new Vec3(bytes.getFloat(0), bytes.getFloat(4), bytes.getFloat(8));
                return new VertexSample(vertex, bytes.getFloat(DefaultVertexFormat.ENTITY.getElement("UV0").offset()));
            }
        }
    }

    @Test
    void stripeMaskLeavesTheFillUntintedBetweenBands() throws IOException {
        try (var resource = this.getClass().getResourceAsStream("/assets/anvilpower/textures/misc/range_stripe.png")) {
            assertNotNull(resource);
            var texture = ImageIO.read(resource);
            assertEquals(0, ARGB.alpha(texture.getRGB(0, 0)));
            assertEquals(0xFFFFFFFF, texture.getRGB(texture.getWidth() / 2, 0));
        }
    }
}
