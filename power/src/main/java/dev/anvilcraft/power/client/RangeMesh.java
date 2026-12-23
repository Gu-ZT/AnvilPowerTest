package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/// 世界坐标下的凸体表面和显式线段。注册的外壳应闭合且包含范围中心，裁剪平面据此确定内外。
///
/// @param faces 面片列表，每片按环序列出凸多边形的顶点，前三个点不得共线
/// @param edges 需要显示的边框线，可省略用于细分曲面的内部边
public record RangeMesh(List<List<Vec3>> faces, List<LineSegment> edges) {
    static final RangeMesh EMPTY = new RangeMesh(List.of(), List.of());
    static final RangeMesh BOX = unitBox();
    static final RangeMesh SPHERE = sphere(32, 16);
    private static final Map<Class<?>, Function<PowerRange, RangeMesh>> BUILDERS = new ConcurrentHashMap<>();

    static {
        register(OrientedBox.class, RangeMesh::box);
        register(Sphere.class, sphere -> SPHERE.transform(point -> sphere.center().add(point.scale(sphere.radius()))));
    }

    /// 冻结所有顶点序列与线段，后续修改传入的列表不会改变已提取的帧。
    ///
    /// @param faces 世界坐标下的面片
    /// @param edges 世界坐标下的边框
    public RangeMesh {
        faces = faces.stream().map(List::copyOf).toList();
        edges = List.copyOf(edges);
    }

    /// 在客户端初始化期间为一个具体范围类注册凸体网格。含扩展形状的电网统一裁剪外壳，
    /// 不把它与同网的球盒分开渲染。网格仅供显示，不参与服务端导通或中继连线判断。
    ///
    /// @param type 范围的实际类
    /// @param builder 根据不可变范围生成外壳的纯函数
    /// @param <T> 范围类型
    /// @throws IllegalArgumentException 该类已有生成器
    public static <T extends PowerRange> void register(Class<T> type, Function<T, RangeMesh> builder) {
        Objects.requireNonNull(builder);
        if (BUILDERS.putIfAbsent(type, range -> builder.apply(type.cast(range))) != null) {
            throw new IllegalArgumentException("重复的范围网格: " + type.getName());
        }
    }

    /// 生成单个范围的完整外壳。扩展生成器也可复用内置形状的网格。
    ///
    /// @param range 待绘制的范围
    /// @return 尚未裁去同网内部面的网格
    /// @throws IllegalStateException 该类未注册生成器
    public static RangeMesh of(PowerRange range) {
        var builder = BUILDERS.get(range.getClass());
        if (builder == null) {
            throw new IllegalStateException("未注册范围网格: " + range.getClass().getName());
        }
        return Objects.requireNonNull(builder.apply(range));
    }

    private static RangeMesh box(OrientedBox box) {
        Vec3 size = box.halfSize();
        Quaterniond rotation = box.rotation();
        return BOX.transform(point -> {
            Vector3d local = new Vector3d(point.x * size.x, point.y * size.y, point.z * size.z);
            Vector3d rotated = rotation.transform(local);
            return box.center().add(rotated.x, rotated.y, rotated.z);
        });
    }

    private RangeMesh transform(UnaryOperator<Vec3> transform) {
        // 相邻面共享顶点，避免每一帧重复旋转同一顶点。
        var vertices = new IdentityHashMap<Vec3, Vec3>();
        UnaryOperator<Vec3> map = point -> vertices.computeIfAbsent(point, transform);
        List<List<Vec3>> polygons = new ArrayList<>(this.faces.size());
        for (List<Vec3> face : this.faces) {
            List<Vec3> points = new ArrayList<>(face.size());
            for (Vec3 vertex : face) {
                points.add(map.apply(vertex));
            }
            polygons.add(points);
        }
        List<LineSegment> lines = new ArrayList<>(this.edges.size());
        for (LineSegment edge : this.edges) {
            lines.add(new LineSegment(map.apply(edge.start()), map.apply(edge.end())));
        }
        return new RangeMesh(polygons, lines);
    }

    private static RangeMesh unitBox() {
        Vec3 lowerNorthWest = new Vec3(-1, -1, -1);
        Vec3 lowerNorthEast = new Vec3(1, -1, -1);
        Vec3 upperNorthWest = new Vec3(-1, 1, -1);
        Vec3 upperNorthEast = new Vec3(1, 1, -1);
        Vec3 lowerSouthWest = new Vec3(-1, -1, 1);
        Vec3 lowerSouthEast = new Vec3(1, -1, 1);
        Vec3 upperSouthWest = new Vec3(-1, 1, 1);
        Vec3 upperSouthEast = new Vec3(1, 1, 1);
        List<List<Vec3>> faces = List.of(
            List.of(lowerNorthWest, upperNorthWest, upperSouthWest, lowerSouthWest),
            List.of(lowerNorthEast, upperNorthEast, upperSouthEast, lowerSouthEast),
            List.of(lowerNorthWest, lowerSouthWest, lowerSouthEast, lowerNorthEast),
            List.of(upperNorthWest, upperSouthWest, upperSouthEast, upperNorthEast),
            List.of(lowerNorthWest, lowerNorthEast, upperNorthEast, upperNorthWest),
            List.of(lowerSouthWest, lowerSouthEast, upperSouthEast, upperSouthWest)
        );
        List<LineSegment> edges = List.of(
            new LineSegment(lowerNorthWest, lowerNorthEast),
            new LineSegment(upperNorthWest, upperNorthEast),
            new LineSegment(lowerSouthWest, lowerSouthEast),
            new LineSegment(upperSouthWest, upperSouthEast),
            new LineSegment(lowerNorthWest, upperNorthWest),
            new LineSegment(lowerSouthWest, upperSouthWest),
            new LineSegment(lowerNorthEast, upperNorthEast),
            new LineSegment(lowerSouthEast, upperSouthEast),
            new LineSegment(lowerNorthWest, lowerSouthWest),
            new LineSegment(lowerNorthEast, lowerSouthEast),
            new LineSegment(upperNorthWest, upperSouthWest),
            new LineSegment(upperNorthEast, upperSouthEast)
        );
        return new RangeMesh(faces, edges);
    }

    private static RangeMesh sphere(int slices, int stacks) {
        Vec3[][] rings = new Vec3[stacks + 1][slices];
        for (int i = 0; i <= stacks; i++) {
            double latitude = Math.PI * i / stacks;
            double radius = i == stacks ? 0 : Math.sin(latitude);
            for (int j = 0; j < slices; j++) {
                double longitude = 2 * Math.PI * j / slices;
                rings[i][j] = new Vec3(radius * Math.cos(longitude), Math.cos(latitude), radius * Math.sin(longitude));
            }
        }
        List<List<Vec3>> faces = new ArrayList<>();
        List<LineSegment> edges = new ArrayList<>();
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                int next = (j + 1) % slices;
                Vec3 a = rings[i][j];
                Vec3 b = rings[i][next];
                Vec3 c = rings[i + 1][next];
                Vec3 d = rings[i + 1][j];
                // 两极的同一纬圈顶点重合，不能绘制退化四边形。
                if (i == 0) {
                    faces.add(List.of(a, c, d));
                } else if (i == stacks - 1) {
                    faces.add(List.of(a, b, c));
                } else {
                    faces.add(List.of(a, b, c, d));
                }
                if (i > 0 && i % (stacks / 4) == 0) {
                    edges.add(new LineSegment(a, b));
                }
                if (j % (slices / 8) == 0) {
                    edges.add(new LineSegment(a, d));
                }
            }
        }
        return new RangeMesh(faces, edges);
    }
}
