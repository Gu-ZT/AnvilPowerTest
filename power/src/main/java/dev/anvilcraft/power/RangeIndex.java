package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// 中心分层索引。工作区只在世界线程内使用；交还控制权给监听器前已经完成邻接更新。
final class RangeIndex {
    private final Map<Double, RangeLayer> layers = new LinkedHashMap<>();
    private final List<PowerPort> hits = new ArrayList<>();

    private static double side(PowerRange range) {
        double size;
        if (range instanceof Sphere sphere) {
            size = 2 * sphere.radius();
        } else {
            AABB box = range.bounds();
            size = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
        }
        double power = Math.scalb(1.0, Math.max(2, Math.getExponent(size)));
        return power >= size ? power : power * 2;
    }

    void add(PowerPort port) {
        double side = side(port.range());
        this.layers.computeIfAbsent(side, RangeLayer::new).add(RangeCell.of(port.position(), side), port);
    }

    void move(PowerPort port, PowerRange previous) {
        double side = side(previous);
        if (side != side(port.range()) || !RangeCell.of(previous.center(), side).equals(RangeCell.of(port.position(), side))) {
            this.remove(previous, port);
            this.add(port);
        }
    }

    void remove(PowerRange previous, PowerPort port) {
        double side = side(previous);
        if (this.layers.get(side).remove(RangeCell.of(previous.center(), side), port)) {
            this.layers.remove(side);
        }
    }

    private void collect(AABB bounds, @Nullable PowerPort source) {
        for (RangeLayer layer : this.layers.values()) {
            layer.collect(bounds, source, this.hits);
        }
    }

    // 新增和批量重建时，端口已不在索引且旧边已移除；每对端点只访问一次，不做差分和删边证明。
    void insert(PowerPort port) {
        this.collect(port.range().bounds(), port);
        for (int i = 0; i < this.hits.size(); i++) {
            AdjacentPorts.link(port, this.hits.get(i));
        }
        this.hits.clear();
        this.add(port);
    }

    boolean refresh(PowerPort port) {
        this.collect(port.range().bounds(), port);
        boolean connected = port.replaceNeighbors(this.hits);
        this.hits.clear();
        return connected;
    }

    Set<GridState> at(Vec3 point) {
        this.collect(new AABB(point, point), null);
        Set<GridState> result = new HashSet<>();
        for (PowerPort port : this.hits) {
            if (port.range().contains(point)) {
                result.add(port.state());
            }
        }
        this.hits.clear();
        return Set.copyOf(result);
    }
}
