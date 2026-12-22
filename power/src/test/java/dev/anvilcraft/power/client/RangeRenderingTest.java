package dev.anvilcraft.power.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    private Sample draw(PowerRange range, long time) {
        PoseStack poses = new PoseStack();
        try (var faces = new ByteBufferBuilder(65536); var lines = new ByteBufferBuilder(16384)) {
            var quads = new BufferBuilder(faces, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            var edges = new BufferBuilder(lines, VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
            RangeMesh.drawCentered(poses, range, 0x50FF80, time, 0.5f, quads, () -> edges);
            assertTrue(poses.clear());
            try (var surface = quads.buildOrThrow(); var border = edges.buildOrThrow()) {
                assertTrue(border.drawState().vertexCount() > 0);
                var bytes = surface.vertexBuffer();
                var vertex = new Vec3(bytes.getFloat(0), bytes.getFloat(4), bytes.getFloat(8));
                return new Sample(vertex, bytes.getFloat(surface.drawState().format().getOffset(VertexFormatElement.UV0)));
            }
        }
    }

    @Test
    void stripeHasDistinctTranslucentBands() throws IOException {
        try (var resource = getClass().getResourceAsStream("/assets/anvilpower/textures/misc/range_stripe.png")) {
            assertNotNull(resource);
            var texture = ImageIO.read(resource);
            int background = texture.getRGB(0, 0) >>> 24;
            int stripe = texture.getRGB(texture.getWidth() / 2, 0) >>> 24;
            assertTrue(0 < background && background < stripe && stripe < 255);
        }
    }

    private record Sample(Vec3 position, float u) {
    }
}
