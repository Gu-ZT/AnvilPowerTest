package dev.anvilcraft.powertest;

import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.power.PowerPort;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DevicePlacementTest {
    @Test
    void everySliceIsVisibleBeforeTheNextAction() {
        var queue = new DevicePlacement();
        var network = new PowerNetwork();
        List<PowerPort> ports = new ArrayList<>();
        List<GridState> events = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            var range = new Sphere(new Vec3(i, 0, 0), 1);
            queue.accept(() -> ports.add(network.connect(range, new Power(0, 1), (port, before, after) -> events.add(after))));
        }
        assertThrows(IllegalArgumentException.class, () -> queue.advance(network, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> queue.advance(network, 1, 0));
        queue.advance(network, 2, Long.MAX_VALUE);
        assertFalse(queue.finished());
        assertEquals(2, events.size());
        assertEquals(new GridState(1, 2, 0, 2), ports.getFirst().state());
        ports.getFirst().setPower(new Power(3, 0));
        assertTrue(ports.getLast().state().working());
        queue.advance(network, 8, 1);
        assertEquals(new GridState(1, 3, 3, 2), ports.getFirst().state());
        queue.advance(network, 10, Long.MAX_VALUE);
        assertTrue(queue.finished());
        assertEquals(new GridState(1, 5, 3, 4), ports.getLast().state());
        assertEquals(12, events.size());
    }
}
