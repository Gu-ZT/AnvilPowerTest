package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

/// 将 AnvilCraft 的增量 Delaunay 剖分从投影三角形扩展到空间四面体。
/// 生成的中继连线只用于显示，不参与电网的连通和功率判定。
public final class DelaunayTriangulator {
    private static final Comparator<Vec3> COORDINATE_ORDER = Comparator.comparingDouble(Vec3::x)
        .thenComparingDouble(Vec3::y)
        .thenComparingDouble(Vec3::z);
    private static final int SUPER_VERTICES = 4;

    private DelaunayTriangulator() {}

    /// 对同网的中继中心进行剖分，再剔除两端范围不重叠的边。重合中心只插入一次，共线时只连相邻点。
    ///
    /// 按 `X → Y → Z` 的字典序插入，共圆或共球时优先连接较小和较大的角，避免网格对角线随输入顺序翻转。
    ///
    /// @param relays 同一电网内所有参与连线的中继范围，不按相机视锥过滤
    /// @return 去重后的只读线段列表，每条线从字典序较小的中心指向较大的中心
    public static List<LineSegment> triangulate(Collection<? extends PowerRange> relays) {
        if (relays.size() < 2) {
            return List.of();
        }
        var sites = new TreeMap<Vec3, List<PowerRange>>(COORDINATE_ORDER);
        for (PowerRange range : relays) {
            // Double.compare 会区分正负零，统一为 +0.0，避免生成零长度线。
            Vec3 center = range.center().add(0.0);
            sites.computeIfAbsent(center, ignored -> new ArrayList<>()).add(range);
        }
        if (sites.size() < 2) {
            return List.of();
        }
        List<Vec3> centers = new ArrayList<>(sites.keySet());
        List<LineSegment> candidates = solve(centers);
        return candidates.stream()
            .filter(edge -> overlaps(sites.get(edge.start()), sites.get(edge.end())))
            .toList();
    }

    private static boolean overlaps(List<PowerRange> starts, List<PowerRange> ends) {
        // 同一中心的范围可能不同，其中任意一对重叠即可显示这条边。
        for (PowerRange start : starts) {
            for (PowerRange end : ends) {
                if (start.intersects(end)) {
                    return true;
                }
            }
        }
        return false;
    }

    /// 只计算几何候选边，不进行供电范围过滤。可在工作线程使用，返回的端点不依赖任何世界对象。
    ///
    /// @param positions 未按视锥裁剪的同网中心快照，重复中心只插入一次
    /// @return 以字典序定向的去重候选边，显示前仍需按当前范围判断是否相交
    public static List<LineSegment> candidates(Collection<Vec3> positions) {
        var unique = new TreeSet<>(COORDINATE_ORDER);
        for (Vec3 pos : positions) {
            unique.add(pos.add(0.0));
        }
        return solve(new ArrayList<>(unique));
    }

    private static List<LineSegment> solve(List<Vec3> points) {
        if (points.size() < 2) {
            return List.of();
        }
        Vec3 origin = points.getFirst();
        Vec3 axis = points.getLast().subtract(origin);
        Vec3 normal = Vec3.ZERO;
        double extent = 0;
        for (Vec3 point : points) {
            Vec3 delta = point.subtract(origin);
            Vec3 cross = axis.cross(delta);
            extent = Math.max(extent, delta.lengthSqr());
            if (cross.lengthSqr() > normal.lengthSqr()) {
                normal = cross;
            }
        }
        if (normal.lengthSqr() <= 1e-24 * axis.lengthSqr() * extent) {
            return List.copyOf(chain(points));
        }
        normal = normal.scale(1 / normal.length());
        double epsilon = 1e-12 * Math.sqrt(extent);
        for (Vec3 point : points) {
            if (Math.abs(point.subtract(origin).dot(normal)) > epsilon) {
                return subdivide(points);
            }
        }
        return new DelaunayPlane(points, normal).triangulate();
    }

    private static List<LineSegment> chain(List<Vec3> points) {
        List<LineSegment> edges = new ArrayList<>(points.size() - 1);
        for (int i = 1; i < points.size(); i++) {
            edges.add(new LineSegment(points.get(i - 1), points.get(i)));
        }
        return edges;
    }

    private static List<LineSegment> subdivide(List<Vec3> centers) {
        List<Vec3> points = createLocalPoints(centers);
        var edges = new DelaunayEdges(centers, SUPER_VERTICES);
        new DelaunaySpace(points).subdivide(edges);
        return edges.lines();
    }

    private static List<Vec3> createLocalPoints(List<Vec3> centers) {
        // 先平移至局部坐标，避免在世界边界附近对大坐标的平方做减法。
        Vec3 origin = centers.getFirst();
        double extentSquared = 0;
        for (Vec3 center : centers) {
            extentSquared = Math.max(extentSquared, center.distanceToSqr(origin));
        }
        double size = 64 * Math.sqrt(extentSquared);
        List<Vec3> points = new ArrayList<>(centers.size() + SUPER_VERTICES);
        points.add(new Vec3(-size, -size, -size));
        points.add(new Vec3(-size, size, size));
        points.add(new Vec3(size, -size, size));
        points.add(new Vec3(size, size, -size));
        for (Vec3 center : centers) {
            points.add(center.subtract(origin));
        }
        return points;
    }
}
