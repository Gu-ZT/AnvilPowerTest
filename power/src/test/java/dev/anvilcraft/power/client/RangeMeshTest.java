package dev.anvilcraft.power.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RangeMeshTest {
    @Test
    void wireframeLiesOnTheSameSurfaceAsTheStripes() {
        for (RangeMesh mesh : new RangeMesh[]{RangeMesh.BOX, RangeMesh.SPHERE}) {
            var vertices = new HashSet<>(mesh.faces());
            assertEquals(0, mesh.faces().size() % 4);
            for (var edge : mesh.edges()) {
                assertTrue(vertices.contains(edge.start()));
                assertTrue(vertices.contains(edge.end()));
                assertEquals(1, edge.direction().length(), 1e-6);
            }
        }
        for (Vec3 vertex : RangeMesh.SPHERE.faces()) {
            assertEquals(1, vertex.length(), 1e-6);
        }
        assertEquals(12, RangeMesh.BOX.edges().size());
        assertEquals(6, RangeMesh.BOX.faces().size() / 4);
    }
}
