package dev.anvilcraft.power;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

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
        Collection<LineSegment> candidates = isCollinear(centers) ? chain(centers) : subdivide(centers);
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

    private static boolean isCollinear(List<Vec3> points) {
        Vec3 origin = points.getFirst();
        Vec3 axis = points.getLast().subtract(origin);
        for (int i = 1; i + 1 < points.size(); i++) {
            Vec3 offset = points.get(i).subtract(origin);
            if (axis.cross(offset).lengthSqr() > 1e-24 * axis.lengthSqr() * offset.lengthSqr()) {
                return false;
            }
        }
        return true;
    }

    private static List<LineSegment> chain(List<Vec3> points) {
        List<LineSegment> edges = new ArrayList<>(points.size() - 1);
        for (int i = 1; i < points.size(); i++) {
            edges.add(new LineSegment(points.get(i - 1), points.get(i)));
        }
        return edges;
    }

    private static Set<LineSegment> subdivide(List<Vec3> centers) {
        List<Vec3> points = createLocalPoints(centers);
        List<DelaunayTetrahedron> tetrahedra = new ArrayList<>();
        addTetrahedron(tetrahedra, points, 0, 1, 2, 3);
        Set<DelaunayFace> boundary = new LinkedHashSet<>();
        // 共球时新点接管空腔，规则格的最大角因此与最小角相连。
        for (int i = SUPER_VERTICES; i < points.size(); i++) {
            Vec3 next = points.get(i);
            boundary.clear();
            tetrahedra.removeIf(cell -> {
                if (!cell.containsInCircumsphere(next)) {
                    return false;
                }
                cell.toggleFaces(boundary);
                return true;
            });
            for (DelaunayFace face : boundary) {
                addTetrahedron(tetrahedra, points, face.a(), face.b(), face.c(), i);
            }
        }

        // 共面时每个四面体都含辅助点，不能丢掉整个四面体，只去掉带辅助端点的边。
        Set<LineSegment> edges = new LinkedHashSet<>();
        for (DelaunayTetrahedron cell : tetrahedra) {
            addEdge(edges, centers, cell.a(), cell.b());
            addEdge(edges, centers, cell.a(), cell.c());
            addEdge(edges, centers, cell.a(), cell.d());
            addEdge(edges, centers, cell.b(), cell.c());
            addEdge(edges, centers, cell.b(), cell.d());
            addEdge(edges, centers, cell.c(), cell.d());
        }
        return edges;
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

    private static void addEdge(Set<LineSegment> edges, List<Vec3> centers, int a, int b) {
        // 所有面的索引保持递增，因此 a 是较小者，且一条边只会有一个方向。
        if (a >= SUPER_VERTICES) {
            edges.add(new LineSegment(centers.get(a - SUPER_VERTICES), centers.get(b - SUPER_VERTICES)));
        }
    }

    private static void addTetrahedron(List<DelaunayTetrahedron> tetrahedra, List<Vec3> points, int a, int b, int c, int d) {
        Vec3 base = points.get(d);
        Vec3 u = points.get(a).subtract(base);
        Vec3 v = points.get(b).subtract(base);
        Vec3 w = points.get(c).subtract(base);
        Vec3 cross = v.cross(w);
        double determinant = u.dot(cross);
        if (Math.abs(determinant) <= 1e-13 * Math.sqrt(u.lengthSqr() * v.lengthSqr() * w.lengthSqr())) {
            return;
        }
        // diameter = 2 × (外接球心 - base)，用相对向量作球内测试，避免超四面体半径引起的消减。
        Vec3 diameter = cross.scale(u.lengthSqr())
            .add(w.cross(u).scale(v.lengthSqr()))
            .add(u.cross(v).scale(w.lengthSqr()))
            .scale(1 / determinant);
        tetrahedra.add(new DelaunayTetrahedron(a, b, c, d, base, diameter));
    }
}
