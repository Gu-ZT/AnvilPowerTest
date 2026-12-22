package dev.anvilcraft.powertest;

import dev.anvilcraft.power.GridState;
import dev.anvilcraft.power.Power;
import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.power.PowerNetworkListener;
import dev.anvilcraft.power.PowerPort;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/// 用固定种子拆除 512 个分散端口，再按较大的批次拆除其余设备；不把建网时间混入卸载样本。
final class UnloadBench {
    private static final int SIZE = 2048;
    private static final int RUNS = 32;
    private static final int SMALL = 32;
    private static final int LARGE = 256;

    private UnloadBench() {}

    static void run(PrintWriter out, int layers) {
        int width = 64 / layers;
        var sites = new ArrayList<Sphere>();
        for (int i = 0; i < SIZE; i++) {
            sites.add(new Sphere(new Vec3(8 * (i % width), 8 * (i / (width * 32)), 8 * (i / width % 32)), 32));
        }
        var small = new long[RUNS * 512 / SMALL];
        var large = new long[RUNS * (SIZE - 512) / LARGE];
        var total = new long[RUNS];
        for (int run = -8; run < RUNS; run++) {
            var random = new Random(42L + run);
            var network = new PowerNetwork();
            var ports = new ArrayList<PowerPort>(SIZE);
            var order = new ArrayList<>(sites);
            Collections.shuffle(order, random);
            int[] removed = {0};
            var display = PowerNetworkListener.display((port, before, after) -> {
                if (after.equals(GridState.DISCONNECTED)) {
                    removed[0]++;
                }
            });
            network.batch(batch -> order.forEach(range -> ports.add(batch.connect(range, Power.IDLE, display))));
            Collections.shuffle(ports, random);
            for (int start = 0; start < SIZE;) {
                int count = LARGE;
                if (start < 512) {
                    count = SMALL;
                }
                var group = ports.subList(start, start + count);
                long before = System.nanoTime();
                network.batch(batch -> group.forEach(batch::disconnect));
                long elapsed = System.nanoTime() - before;
                if (run >= 0) {
                    total[run] += elapsed;
                    if (count == SMALL) {
                        small[(run * 512 + start) / SMALL] = elapsed;
                    } else {
                        large[(run * (SIZE - 512) + start - 512) / LARGE] = elapsed;
                    }
                }
                start += count;
                if (removed[0] != start || (start < SIZE && ports.get(start).state().size() != SIZE - start)) {
                    throw new IllegalStateException("Incorrect remaining grid or missed removal notification");
                }
            }
        }
        CoreBench.write(out, "unload_32", SIZE, layers, 8, 0, small, SMALL);
        CoreBench.write(out, "unload_256", SIZE, layers, 8, 0, large, LARGE);
        CoreBench.write(out, "unload_all", SIZE, layers, 8, 0, total, SIZE);
    }
}
