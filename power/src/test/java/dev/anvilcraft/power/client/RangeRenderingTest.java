package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangeRenderingTest {
    @Test
    void movingTextureCoordinatesDoNotMoveTheGeometry() {
        var turn = new Quaterniond().rotationY(Math.PI / 2);
        var box = new OrientedBox(Vec3.ZERO, new Vec3(5, 1, 2), turn);
        var ball = new Sphere(Vec3.ZERO, 3);
        for (PowerRange range : new PowerRange[]{box, ball}) {
            Sample first = draw(range, 0);
            Sample next = draw(range, 10);
            assertEquals(first.position(), next.position());
            assertEquals(0.25f, first.u() - next.u(), 1e-5);
            assertEquals(first, draw(range, 40));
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
    void deficitChangesOnlyTheStripesOfTheAffectedGrid() {
        var renderer = new PowerRangeRenderer();
        Map<Long, List<PowerRange>> groups = Map.of(
            31L, List.of(OrientedBox.cube(new Vec3(-8, 0, 0), 2), new Sphere(new Vec3(-6, 0, 0), 1.5)),
            32L, List.of(new Sphere(new Vec3(8, 0, 0), 2)));
        var normal = renderer.extract(groups, 10, 0);
        var deficit = renderer.extract(groups, Set.of(31L), 10, 0);
        var restored = renderer.extract(groups, 10, 0);
        // 先提取三帧再绘制，后续的状态切换不能覆盖前一帧的颜色。
        assertLayers(normal, false);
        assertLayers(deficit, true);
        assertLayers(restored, false);
    }

    private void assertLayers(PowerRangeRenderer.Frame frame, boolean deficit) {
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
                var f = fill.vertexBuffer();
                var s = stripe.vertexBuffer();
                assertEquals(fill.drawState().vertexCount(), stripe.drawState().vertexCount());
                for (int i = 0; i < fill.drawState().vertexCount(); i++) {
                    int a = i * fillFormat.getVertexSize();
                    int b = i * stripeFormat.getVertexSize();
                    for (int axis = 0; axis < 12; axis += 4) assertEquals(f.getFloat(a + axis), s.getFloat(b + axis));
                    double u = (f.getFloat(a) + f.getFloat(a + 4) + f.getFloat(a + 8)) * 0.65 - 0.25;
                    assertEquals(u, s.getFloat(b + stripeFormat.getElement("UV0").offset()), 1e-5);
                    long grid = f.getFloat(a) < 0 ? 31 : 32;
                    int rgb = PowerRangeRenderer.color(grid);
                    int fillColor = a + fillFormat.getElement("Color").offset();
                    int stripeColor = b + stripeFormat.getElement("Color").offset();
                    assertEquals(rgb, readRgb(f, fillColor));
                    assertEquals(deficit && grid == 31 ? 0xFF2020 : rgb, readRgb(s, stripeColor));
                    int fillAlpha = f.get(fillColor + 3) & 255;
                    int stripeAlpha = s.get(stripeColor + 3) & 255;
                    assertTrue(0 < fillAlpha && fillAlpha < stripeAlpha && stripeAlpha < 255);
                }
                var l = border.vertexBuffer();
                for (int i = 0; i < border.drawState().vertexCount(); i++) {
                    int start = i * lineFormat.getVertexSize();
                    long grid = l.getFloat(start) < 0 ? 31 : 32;
                    int color = start + lineFormat.getElement("Color").offset();
                    assertEquals(PowerRangeRenderer.color(grid), readRgb(l, color));
                    assertEquals(0xD0, l.get(color + 3) & 255);
                }
            }
        }
    }

    private static int readRgb(java.nio.ByteBuffer bytes, int index) {
        return (bytes.get(index) & 255) << 16 | (bytes.get(index + 1) & 255) << 8 | bytes.get(index + 2) & 255;
    }

    private Sample draw(PowerRange range, long time) {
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
                return new Sample(vertex, bytes.getFloat(DefaultVertexFormat.ENTITY.getElement("UV0").offset()));
            }
        }
    }

    @Test
    void stripeMaskLeavesTheFillUntintedBetweenBands() throws IOException {
        try (var resource = getClass().getResourceAsStream("/assets/anvilpower/textures/misc/range_stripe.png")) {
            assertNotNull(resource);
            var texture = ImageIO.read(resource);
            assertEquals(0, texture.getRGB(0, 0) >>> 24);
            assertEquals(0xFFFFFFFF, texture.getRGB(texture.getWidth() / 2, 0));
        }
    }

    private record Sample(Vec3 position, float u) {
    }
}
