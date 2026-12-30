package dev.anvilcraft.power;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;
import java.util.Set;

/// 中心分层索引。工作区只在世界线程内使用；交还控制权给监听器前已经完成邻接更新。
final class RangeIndex {
    static final int MAX_CHANGES = 8;
    private final Map<Double, RangeLayer> layers = new LinkedHashMap<>();
    private final List<PowerPort> hits = new ArrayList<>();

    static double side(PowerRange range) {
        double size;
        if (range instanceof Sphere sphere) {
            size = 2 * sphere.radius();
        } else if (range instanceof OrientedBox) {
            AABB box = range.bounds();
            size = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
        } else {
            // 扩展形状的接线中心不一定恰好是外包盒中心，按最远一侧选择索引层。
            AABB box = range.bounds();
            Vec3 center = range.center();
            double x = Math.max(center.x - box.minX, box.maxX - center.x);
            double y = Math.max(center.y - box.minY, box.maxY - center.y);
            double z = Math.max(center.z - box.minZ, box.maxZ - center.z);
            size = 2 * Math.max(x, Math.max(y, z));
        }
        double power = Math.scalb(1.0, Math.max(2, Math.getExponent(size)));
        return power >= size ? power : power * 2;
    }

    void add(PowerPort port) {
        double side = side(port.range());
        this.layers.computeIfAbsent(side, RangeLayer::new).add(RangeCell.of(port.range().center(), side), port);
    }

    void move(PowerPort port, PowerRange previous) {
        double side = side(previous);
        RangeCell cell = RangeCell.of(previous.center(), side);
        if (side == side(port.range()) && cell.equals(RangeCell.of(port.range().center(), side))) {
            this.layers.get(side).update(cell, port);
        } else {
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

    private void collect(AABB bounds, @Nullable PowerPort source, @Nullable Sphere previous) {
        for (RangeLayer layer : this.layers.values()) {
            layer.collect(bounds, source, previous, this.hits);
        }
    }

    // 只有索引已空、所有最终端口都在本批中时，才能一次确定每个端口的度。
    // 返回 true 表示同时证明了全网连通；false 仍需按分量搜索，不代表网络已断开。
    boolean insertBatch(SequencedSet<PowerPort> ports, Set<PowerGrid> affected) {
        if (this.layers.isEmpty() && ports.size() >= 64) {
            return this.build(ports);
        }
        // 纯追加时，插入瞬间的邻居只可能是旧端口或同批前驱。每步都有前驱且只接触一个旧分量，
        // 则无需遍历整个旧图。必须立即判断，不能用后续接入的端口给脱离旧网的环作证。
        boolean anchored = affected.isEmpty() && !ports.isEmpty();
        for (PowerPort port : ports) {
            if (port.reindex) {
                this.insert(port, affected);
                if (port.neighbors.isEmpty()) {
                    anchored = false;
                }
                port.reindex = false;
            }
        }
        return anchored && affected.size() == 1;
    }

    private boolean build(SequencedSet<PowerPort> ports) {
        PowerPort first = ports.getFirst();
        double side = side(first.range());
        RangeLayer uniform = null;
        Map<RangeCell, List<RangeBucket>> nearby = new HashMap<>();
        if (sameSphereLayer(ports, side)) {
            uniform = new RangeLayer(side);
            this.layers.put(side, uniform);
            uniform.prepareCells(ports);
        }
        boolean connected = true;
        for (PowerPort port : ports) {
            if (uniform == null) {
                this.collect(port.range().bounds(), port, null);
                this.add(port);
            } else {
                uniform.insertSphere(port, nearby, this.hits);
            }
            // 除首个端口外，每个新端口都与某个前驱相交，便可归纳证明整批连通。
            if (port != first && this.hits.isEmpty()) {
                connected = false;
            }
            port.neighbors.stage(this.hits);
            this.hits.clear();
        }
        for (PowerPort port : ports) {
            port.neighbors.complete(port);
            port.reindex = false;
        }
        return connected;
    }

    private static boolean sameSphereLayer(Set<PowerPort> ports, double side) {
        if (!Double.isFinite(side)) {
            return false;
        }
        for (PowerPort port : ports) {
            if (!(port.range() instanceof Sphere) || side(port.range()) != side) {
                return false;
            }
        }
        return true;
    }

    // 新增和批量重建时，端口已不在索引且旧边已移除；每对端点只访问一次，不做差分和删边证明。
    void insert(PowerPort port, @Nullable Set<PowerGrid> affected) {
        this.collect(port.range().bounds(), port, null);
        port.neighbors.reserve(this.hits.size());
        PowerGrid previous = PowerGrid.DETACHED;
        for (int i = 0; i < this.hits.size(); i++) {
            PowerPort other = this.hits.get(i);
            AdjacentPorts.link(port, other);
            if (affected != null && other.grid() != previous && other.grid() != PowerGrid.DETACHED) {
                previous = other.grid();
                affected.add(previous);
            }
        }
        this.hits.clear();
        this.add(port);
    }

    EdgeChange refresh(PowerPort port, PowerRange previous) {
        // 密集球小步移动时，绝大部分相交关系不变。查询必须覆盖旧位置，不能漏掉已经离开搜索窗的边。
        if (previous instanceof Sphere from && port.range() instanceof Sphere to && port.neighbors.size() >= 32
            && from.radius() == to.radius() && from.center().distanceToSqr(to.center()) <= 1) {
            this.collect(from.bounds().minmax(to.bounds()), port, from);
            // 在稠密接触面上也可能一次改变大量边。此时改用线性差分，避免逐边搜索槽位。
            if (this.hits.size() <= MAX_CHANGES) {
                EdgeChange change = port.applyChanges(this.hits);
                this.hits.clear();
                return change;
            }
            this.hits.clear();
        }
        this.collect(port.range().bounds(), port, null);
        EdgeChange change = port.replaceNeighbors(this.hits);
        this.hits.clear();
        return change;
    }

    // 只选一个传电端点，非传电设备不能把相互独立的电网连起来。
    @Nullable PowerPort anchor(PowerRange body) {
        this.collect(body.bounds(), null, null);
        PowerPort selected = null;
        for (PowerPort port : this.hits) {
            if ((selected == null || port.id() < selected.id()) && port.range().intersects(body)) {
                selected = port;
            }
        }
        this.hits.clear();
        return selected;
    }

    Set<GridState> at(Vec3 point) {
        this.collect(new AABB(point, point), null, null);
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
