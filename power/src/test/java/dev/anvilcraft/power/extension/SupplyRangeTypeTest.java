package dev.anvilcraft.power.extension;

import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.power.PowerNetworkListener;
import dev.anvilcraft.power.PowerRanges;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

class SupplyRangeTypeTest {
    @Test
    void onlyShapesCoexistingAfterCommitRequireIntersectionRules() {
        var network = new PowerNetwork();
        List<Long> changes = new ArrayList<>();
        PowerNetworkListener listener = (port, before, after) -> changes.add(port.id());
        var body = new Sphere(Vec3.ZERO, 1);
        var source = network.connect(new PowerRanges(body, body, null), new Power(4, 0), listener);
        final var load = network.connect(new PowerRanges(new SideRelay(Vec3.ZERO), null, null), new Power(0, 2), listener);
        var next = new PowerRanges(body, body, new Beacon(body));
        changes.clear();
        Assertions.assertThrows(IllegalStateException.class, () -> source.update(next, source.power()));
        Assertions.assertTrue(changes.isEmpty());
        Assertions.assertFalse(load.covered());
        network.batch(batch -> {
            batch.update(source, next, source.power());
            batch.update(load, new PowerRanges(body, null, null), load.power());
        });
        Assertions.assertTrue(load.powered());
        Assertions.assertEquals(2, source.state().demand());
    }
}
