package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.anvilcraft.power.PowerLinkSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;

class ExplicitLinkRendererTest {
    @Test
    void drawLinksEmitsSingleStraightSegmentPerLinkWithGridColorAndExactTopAnchors() {
        final Vec3 camera = new Vec3(10d, 64d, -5d);
        final Vec3 startA = new Vec3(14.5d, 83d, -1.5d);
        final Vec3 endA = new Vec3(26.5d, 71d, -1.5d);
        final Vec3 startB = new Vec3(26.5d, 71d, -1.5d);
        final Vec3 endB = new Vec3(26.5d, 81d, 10.5d);
        final int unpoweredRgb = 0x7A828C;

        List<PowerLinkSnapshot> links = List.of(
            new PowerLinkSnapshot(new BlockPos(10, 64, -6), new BlockPos(26, 64, -2), startA, endA, 42L, true),
            new PowerLinkSnapshot(new BlockPos(26, 64, -2), new BlockPos(26, 64, 10), startB, endB, 0L, false)
        );

        var pose = new PoseStack().last();
        var format = DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH;
        try (var allocator = new ByteBufferBuilder(4096)) {
            var builder = new BufferBuilder(allocator, PrimitiveTopology.LINES, format);
            ExplicitLinkRenderer.drawLinks(pose, builder, camera, links, unpoweredRgb);
            try (var mesh = builder.buildOrThrow()) {
                // LINES 拓扑会将每个端点写入两次，2 条单段直线共产生 8 个顶点。
                Assertions.assertEquals(8, mesh.drawState().vertexCount());
                ByteBuffer bytes = mesh.vertexBuffer();
                int stride = format.getVertexSize();
                final int colorOffset = format.getElement("Color").offset();
                final int widthOffset = format.getElement("LineWidth").offset();

                assertPosition(bytes, 0, startA.subtract(camera));
                assertPosition(bytes, stride * 2, endA.subtract(camera));
                assertPosition(bytes, stride * 4, startB.subtract(camera));
                assertPosition(bytes, stride * 6, endB.subtract(camera));

                Assertions.assertEquals(ExplicitLinkRenderer.LINK_WIDTH, bytes.getFloat(widthOffset), 1e-4f);
                int expectedEnergizedRgb = PowerRangeRenderer.color(42L);
                Assertions.assertEquals(expectedEnergizedRgb, readRgb(bytes, colorOffset));
                Assertions.assertEquals(ExplicitLinkRenderer.LINK_ALPHA, readAlpha(bytes, colorOffset));
                Assertions.assertEquals(unpoweredRgb, readRgb(bytes, stride * 4 + colorOffset));
                Assertions.assertEquals(ExplicitLinkRenderer.LINK_ALPHA, readAlpha(bytes, stride * 4 + colorOffset));
            }
        }
    }

    private static void assertPosition(ByteBuffer bytes, int base, Vec3 expected) {
        Assertions.assertEquals(expected.x, bytes.getFloat(base), 1e-4d);
        Assertions.assertEquals(expected.y, bytes.getFloat(base + 4), 1e-4d);
        Assertions.assertEquals(expected.z, bytes.getFloat(base + 8), 1e-4d);
    }

    private static int readRgb(ByteBuffer bytes, int offset) {
        int r = bytes.get(offset) & 0xFF;
        int g = bytes.get(offset + 1) & 0xFF;
        int b = bytes.get(offset + 2) & 0xFF;
        return ARGB.color(0, r, g, b);
    }

    private static int readAlpha(ByteBuffer bytes, int offset) {
        return bytes.get(offset + 3) & 0xFF;
    }
}
