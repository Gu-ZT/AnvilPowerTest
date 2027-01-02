package dev.anvilcraft.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

class PowerExtensionTest {
    @Test
    void pylonGeometryRotatesBodyTopAnchorAndSupplyAcrossAllFourFacings() {
        BlockPos origin = new BlockPos(10, 64, 20);
        OrientedBox northBody = PowerPylonGeometry.multiblockBody(origin, 2, 7, 3, Direction.NORTH);
        Assertions.assertEquals(new Vec3(11d, 67.5d, 21.5d), northBody.center());
        Assertions.assertEquals(new Vec3(11d, 71d, 21.5d), PowerPylonGeometry.topCenterOf(northBody));

        OrientedBox eastBody = PowerPylonGeometry.multiblockBody(origin, 2, 7, 3, Direction.EAST);
        Assertions.assertEquals(new Vec3(9.5d, 67.5d, 21d), eastBody.center());
        Assertions.assertEquals(new Vec3(9.5d, 71d, 21d), PowerPylonGeometry.topCenterOf(eastBody));

        OrientedBox southBody = PowerPylonGeometry.multiblockBody(origin, 2, 7, 3, Direction.SOUTH);
        Assertions.assertEquals(new Vec3(10d, 67.5d, 19.5d), southBody.center());
        Assertions.assertEquals(new Vec3(10d, 71d, 19.5d), PowerPylonGeometry.topCenterOf(southBody));

        OrientedBox westBody = PowerPylonGeometry.multiblockBody(origin, 2, 7, 3, Direction.WEST);
        Assertions.assertEquals(new Vec3(11.5d, 67.5d, 20d), westBody.center());
        Assertions.assertEquals(new Vec3(11.5d, 71d, 20d), PowerPylonGeometry.topCenterOf(westBody));

        PowerRanges pylonRanges = PowerPylonGeometry.pylonRanges(origin, Direction.NORTH, 30d, 12d, 6d);
        IPowerNode defaultAnchorNode = new TestPowerNode(pylonRanges);
        Assertions.assertEquals(new Vec3(11d, 68d, 21d), defaultAnchorNode.cableAnchorPos());

        PowerRange supply = pylonRanges.supply();
        Assertions.assertNotNull(supply);
        Assertions.assertTrue(supply.intersects(PowerPylonGeometry.singleBlockBody(new BlockPos(16, 64, 26))));
        Assertions.assertFalse(supply.intersects(PowerPylonGeometry.singleBlockBody(new BlockPos(17, 64, 27))));
    }

    @Test
    void relayLinkStoreEnforcesCanonicalOrderRangeCapDegreeCapAndCleanup() {
        BlockPos a = new BlockPos(0, 64, 0);
        BlockPos b = new BlockPos(20, 64, 0);
        BlockPos c = new BlockPos(0, 64, 20);
        BlockPos far = new BlockPos(100, 64, 0);

        Assertions.assertEquals(new PowerRelayLink(a, b), new PowerRelayLink(b, a));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PowerRelayLink(a, a));

        PowerRelayLinkStore store = new PowerRelayLinkStore();
        Assertions.assertEquals(0L, store.revision());
        Assertions.assertEquals(
            PowerRelayLinkStore.LinkResult.SAME_NODE,
            store.connect(a, a, 30d, 30d, 4, 4)
        );
        Assertions.assertEquals(
            PowerRelayLinkStore.LinkResult.OUT_OF_RANGE,
            store.connect(a, far, 30d, 80d, 4, 4)
        );
        Assertions.assertEquals(
            PowerRelayLinkStore.LinkResult.CONNECTED,
            store.connect(a, b, 30d, 30d, 1, 4)
        );
        Assertions.assertEquals(1L, store.revision());
        Assertions.assertEquals(
            PowerRelayLinkStore.LinkResult.ALREADY_LINKED,
            store.connect(b, a, 30d, 30d, 4, 4)
        );
        Assertions.assertEquals(
            PowerRelayLinkStore.LinkResult.MAX_LINKS_REACHED,
            store.connect(a, c, 30d, 30d, 1, 4)
        );
        Assertions.assertEquals(Set.of(b), store.neighborsOf(a));

        List<PowerRelayLink> removed = store.removeNode(a);
        Assertions.assertEquals(1, removed.size());
        Assertions.assertEquals(0, store.linkCount(a));
        Assertions.assertEquals(0, store.linkCount(b));
        Assertions.assertEquals(2L, store.revision());
    }

    @Test
    void gridEnergyBankStepsChargeDischargeBrownoutRecoveryAndMerge() {
        GridEnergyBank bank = new GridEnergyBank();
        GridState surplus = new GridState(1L, 2, 300L, 100L, false);
        GridState deficit = new GridState(1L, 2, 100L, 350L, false);

        GridEnergyBank.BankSnapshot charged = bank.step(1L, surplus, 0L, 1_000L);
        Assertions.assertTrue(charged.powered());
        Assertions.assertFalse(charged.brownout());
        Assertions.assertEquals(200L, charged.storedTicks());

        GridEnergyBank.BankSnapshot drained = bank.step(1L, deficit, 0L, 1_000L);
        Assertions.assertFalse(drained.powered());
        Assertions.assertTrue(drained.brownout());
        Assertions.assertEquals(0L, drained.storedTicks());

        // 恢复阈值为 5%（50 功率刻）；充至 40 时仍保持欠压，充至 60 后解除欠压。
        GridState slowCharge = new GridState(1L, 2, 140L, 100L, false);
        GridEnergyBank.BankSnapshot stillBrownout = bank.step(1L, slowCharge, 0L, 1_000L);
        Assertions.assertTrue(stillBrownout.brownout());
        Assertions.assertEquals(40L, stillBrownout.storedTicks());

        GridEnergyBank.BankSnapshot recovered = bank.step(1L, slowCharge, 0L, 1_000L);
        Assertions.assertFalse(recovered.brownout());
        Assertions.assertTrue(recovered.powered());
        Assertions.assertEquals(80L, recovered.storedTicks());

        bank.setStored(2L, 500L, 300L);
        bank.mergeInto(2L, 1L);
        GridEnergyBank.BankSnapshot merged = bank.snapshot(1L, surplus, 0L);
        Assertions.assertEquals(1_500L, merged.capacityTicks());
        Assertions.assertEquals(380L, merged.storedTicks());
    }

    private static final class TestPowerNode implements IPowerNode {
        private final PowerRanges ranges;
        private @Nullable PowerPort port;

        private TestPowerNode(PowerRanges ranges) {
            this.ranges = ranges;
        }

        @Override
        public PowerNodeRole powerNodeRole() {
            return PowerNodeRole.PYLON;
        }

        @Override
        public PowerRanges powerRanges() {
            return this.ranges;
        }

        @Override
        public Power powerDeclaration() {
            return Power.IDLE;
        }

        @Override
        public @Nullable PowerPort powerPort() {
            return this.port;
        }

        @Override
        public void setPowerPort(@Nullable PowerPort port) {
            this.port = port;
        }
    }
}
