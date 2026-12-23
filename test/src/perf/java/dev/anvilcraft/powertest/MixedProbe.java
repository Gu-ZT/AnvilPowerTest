package dev.anvilcraft.powertest;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;

/// A real load and disabled generators exercise deficit stripes and non-axis-aligned box uploads.
final class MixedProbe {
    static final boolean ENABLED = VisibilityProbe.ENABLED || "mixed".equals(System.getProperty("power.suite"));
    private static final List<DeviceBlockEntity> BOXES = new ArrayList<>();

    private MixedProbe() {}

    static int boxes(int count) {
        return ENABLED ? Math.min(64, count / 8) : 0;
    }

    static void setup(ServerLevel level, List<BlockPos> places, int count) {
        for (var old : BOXES) {
            if (level.getBlockEntity(old.getBlockPos()) == old) {
                level.removeBlock(old.getBlockPos(), false);
            }
        }
        BOXES.clear();
        if (!ENABLED || count == 0) {
            return;
        }
        int step = places.size() / boxes(count);
        for (int i = 0; i < boxes(count); i++) {
            BlockPos pos = places.get(i * step);
            if (i == 0 && count == 2048) {
                // A box at the outer scallop is only partially inside the surrounding spheres.
                level.removeBlock(pos, false);
                pos = pos.west(30);
            }
            var device = put(level, pos, AnvilPowerTest.GENERATOR.get());
            device.adjustGenerator(true);
            for (int j = 0; j < i % 4; j++) {
                device.adjustGenerator(false);
            }
            BOXES.add(device);
        }
        put(level, BlockPos.ZERO, AnvilPowerTest.LAMP.get());
    }

    private static DeviceBlockEntity put(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (!(level.getBlockEntity(pos) instanceof DeviceBlockEntity device)) {
            throw new IllegalStateException("Missing device at " + pos);
        }
        device.attach();
        return device;
    }

    static void rotate() {
        for (var box : BOXES) {
            box.adjustGenerator(false);
            if (box.grid().balance() != -6) {
                throw new IllegalStateException("Expected an overloaded grid");
            }
        }
    }
}
