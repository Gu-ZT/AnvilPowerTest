package dev.anvilcraft.power;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiPredicate;

/// 按两个范围的实际类分派精确相交算法。注册一次即可双向使用，不依赖模组加载顺序或数字编号。
/// 通用初始化期间在两端注册；运行中的查询只读取已发布的完整表，不加锁也不分配配对键。
public final class RangeIntersections {
    private static volatile Map<Class<?>, Map<Class<?>, BiPredicate<PowerRange, PowerRange>>> rules = Map.of();

    static {
        register(Sphere.class, Sphere.class, Sphere::overlaps);
        register(OrientedBox.class, Sphere.class, OrientedBox::overlaps);
        register(OrientedBox.class, OrientedBox.class, OrientedBox::overlaps);
    }

    private RangeIntersections() {}

    /// 注册一对范围的严格体积相交测试。不要改写 [PowerRange#intersects]，也不要在测试中递归调用同一配对。
    /// 算法应是不会抛异常的纯函数；相切返回 `false`，同类配对须满足交换律。
    /// 每种新类型需要与自身、球、旋转盒以及同一网络中会共存的其他扩展类型配对。
    ///
    /// @param first 第一个范围的具体类，不按继承关系匹配
    /// @param second 第二个范围的具体类
    /// @param test 按注册顺序接收参数的精确判定，调用前已做外包盒筛选
    /// @param <A> 第一个范围类型
    /// @param <B> 第二个范围类型
    /// @throws IllegalArgumentException 正序或逆序配对已经注册
    public static synchronized <A extends PowerRange, B extends PowerRange> void register(
        Class<A> first, Class<B> second, BiPredicate<A, B> test
    ) {
        Objects.requireNonNull(test);
        var next = new HashMap<>(rules);
        var row = new HashMap<>(rules.getOrDefault(first, Map.of()));
        if (row.containsKey(second)) {
            throw new IllegalArgumentException("重复的范围配对: " + first.getName() + " / " + second.getName());
        }
        row.put(second, (a, b) -> test.test(first.cast(a), second.cast(b)));
        next.put(first, Map.copyOf(row));
        if (first != second) {
            var reverse = new HashMap<>(rules.getOrDefault(second, Map.of()));
            reverse.put(first, (b, a) -> test.test(first.cast(a), second.cast(b)));
            next.put(second, Map.copyOf(reverse));
        }
        rules = Map.copyOf(next);
    }

    static BiPredicate<PowerRange, PowerRange> require(Class<?> first, Class<?> second) {
        var test = rules.getOrDefault(first, Map.of()).get(second);
        if (test == null) {
            throw new IllegalStateException("未注册范围配对: " + first.getName() + " / " + second.getName());
        }
        return test;
    }
}
