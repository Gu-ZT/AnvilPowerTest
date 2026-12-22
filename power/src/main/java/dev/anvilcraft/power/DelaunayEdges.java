package dev.anvilcraft.power;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/// 顶点按字典序编号，打包两个索引作为无向边的唯一键，避免给每个相邻单元重复分配线段。
final class DelaunayEdges {
    private final List<Vec3> centers;
    private final int skip;
    private final LongLinkedOpenHashSet keys;

    DelaunayEdges(List<Vec3> centers, int skip) {
        this.centers = centers;
        this.skip = skip;
        this.keys = new LongLinkedOpenHashSet(centers.size() * 4);
    }

    void add(int a, int b) {
        if (a >= this.skip) {
            this.keys.add((long) a << 32 | b);
        }
    }

    List<LineSegment> lines() {
        var result = new ArrayList<LineSegment>(this.keys.size());
        var it = this.keys.iterator();
        while (it.hasNext()) {
            long key = it.nextLong();
            result.add(new LineSegment(this.centers.get((int) (key >>> 32) - this.skip), this.centers.get((int) key - this.skip)));
        }
        return List.copyOf(result);
    }
}
