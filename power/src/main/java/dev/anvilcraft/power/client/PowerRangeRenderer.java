package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.OrientedBox;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// 在客户端提取阶段按电网构建范围外壳和中继连线。复用同一实例可保留上一帧的局部裁剪结果。
/// 提交阶段通过 [PowerRangeFrame] 绘制，不再访问世界或实体。
public final class PowerRangeRenderer {
    private static final int HUE_STEPS = 65_536;
    private static final int STRIPE_PERIOD = 40;
    private final Map<Long, GridRenderCache> cache = new HashMap<>();

    /// 创建一个具有独立几何缓存的范围渲染器。
    public PowerRangeRenderer() {}

    /// 只按电网编号的哈希选择色相，负载、旋转和时间不会改变底色。
    ///
    /// @param gridId 服务端电网编号
    /// @return 不含透明度的 `0xRRGGBB` 颜色
    public static int color(long gridId) {
        int hash = Mth.murmurHash3Mixer(Long.hashCode(gridId));
        float hue = Math.floorMod(hash, HUE_STEPS) / (float) HUE_STEPS;
        return ARGB.transparent(Mth.hsvToRgb(hue, 0.76f, 1f));
    }

    /// 提取正常供电的范围外壳，不生成中继连线。
    ///
    /// @param groups 按电网编号分组的可见范围
    /// @param gameTime 世界游戏刻
    /// @param partialTick 当前游戏刻的插值进度
    /// @return 可在提交阶段绘制的帧
    public PowerRangeFrame extract(Map<Long, List<PowerRange>> groups, long gameTime, float partialTick) {
        return this.extract(groups, Set.of(), gameTime, partialTick);
    }

    /// 提取带缺电提示的范围外壳，不生成中继连线。缺电只使运动条纹变红。
    ///
    /// @param groups 按电网编号分组的可见范围
    /// @param deficits 发电功率小于用电需求的电网编号集合
    /// @param gameTime 世界游戏刻
    /// @param partialTick 当前游戏刻的插值进度
    /// @return 可在提交阶段绘制的帧
    public PowerRangeFrame extract(Map<Long, List<PowerRange>> groups, Set<Long> deficits, long gameTime, float partialTick) {
        return this.extract(groups, Map.of(), deficits, gameTime, partialTick);
    }

    /// 按电网提取并集外壳和中继连线。同一帧共用世界坐标条纹相位，每 `40` 游戏刻循环一次。
    /// 缺电变化不触发外壳重新裁剪，也不改变此前提取的帧。
    ///
    /// @param groups 按电网编号分组的可见范围，忽略编号 `0`，可用空列表只显示连线
    /// @param relays 按电网编号分组的全部已跟踪连线中继，不应按相机视锥剔除端点
    /// @param deficits 发电功率小于用电需求的电网编号集合
    /// @param gameTime 世界游戏刻
    /// @param partialTick 当前游戏刻的插值进度
    /// @return 包含几何、颜色和条纹相位的帧
    public PowerRangeFrame extract(
        Map<Long, List<PowerRange>> groups,
        Map<Long, List<PowerRange>> relays,
        Set<Long> deficits,
        long gameTime,
        float partialTick
    ) {
        return this.extract(groups, Map.of(), relays, deficits, gameTime, partialTick);
    }

    /// 分别裁剪供电与传电并集。服务端判定为单层的电网只需提供供电范围。
    ///
    /// @param supplies 带运动条纹的供电范围
    /// @param transmissions 需要独立显示的传电范围，包含兼具供电能力的传电端口
    /// @param relays 各网的连线中继传电范围
    /// @param deficits 缺电电网编号
    /// @param gameTime 世界游戏刻
    /// @param partialTick 插值进度
    /// @return 带独立外壳和共用连线的网格帧
    public PowerRangeFrame extract(
        Map<Long, List<PowerRange>> supplies, Map<Long, List<PowerRange>> transmissions,
        Map<Long, List<PowerRange>> relays, Set<Long> deficits, long gameTime, float partialTick
    ) {
        List<GridRenderState> grids = new ArrayList<>();
        for (long id : this.active(supplies, transmissions)) {
            List<PowerRange> ranges = supplies.getOrDefault(id, List.of());
            List<PowerRange> wires = transmissions.getOrDefault(id, List.of());
            if (id == 0 || (ranges.isEmpty() && wires.isEmpty() && !relays.containsKey(id))) {
                continue;
            }
            GridRenderCache grid = this.cache.computeIfAbsent(id, GridRenderCache::new);
            grid.tracked.reset();
            GridRenderState supply = grid.extract(ranges, relays.getOrDefault(id, List.of()), deficits.contains(id));
            grids.add(supply);
            if (!wires.isEmpty() && !wires.equals(ranges)) {
                grids.add(grid.transmission(wires, supply.mesh()));
            }
        }
        return new PowerRangeFrame(grids, phase(gameTime, partialTick));
    }

    /// 提取解析外壳与连线，使用 [RangePipeline] 绘制外壳，连线仍由 [PowerRangeFrame#submit] 提交。
    ///
    /// @param groups 按电网分组的可见范围；含扩展形状的组改由 [RangeMesh] 对全组做并集裁剪
    /// @param relays 各电网所有跟踪中的连线端点，按稳定顺序提交；大网异步剖分完成前不复用旧成员的连线
    /// @param deficits 缺电电网编号
    /// @param gameTime 世界游戏刻
    /// @param partialTick 插值进度
    /// @return 不持有世界或实体引用的本帧快照
    public PowerRangeFrame extractAnalytic(
        Map<Long, List<PowerRange>> groups, Map<Long, List<RelayPoint>> relays, Set<Long> deficits, long gameTime, float partialTick
    ) {
        return this.extractAnalytic(groups, Map.of(), relays, deficits, gameTime, partialTick);
    }

    /// 按网提取两套独立的解析外壳。每个电网只调度一次连线剖分，任一层含扩展形状时两层统一裁剪网格。
    ///
    /// @param supplies 可见供电范围
    /// @param transmissions 仅分层电网提交的可见传电范围
    /// @param relays 全部已跟踪的连线端点，使用传电范围
    /// @param deficits 缺电电网编号
    /// @param gameTime 世界游戏刻
    /// @param partialTick 插值进度
    /// @return 共享条纹相位的外壳和连线快照
    public PowerRangeFrame extractAnalytic(
        Map<Long, List<PowerRange>> supplies, Map<Long, List<PowerRange>> transmissions,
        Map<Long, List<RelayPoint>> relays, Set<Long> deficits, long gameTime, float partialTick
    ) {
        List<SurfaceBatch> surfaces = new ArrayList<>();
        List<GridRenderState> grids = new ArrayList<>();
        long age = 0;
        for (long id : this.active(supplies, transmissions)) {
            if (id == 0) {
                continue;
            }
            GridRenderCache grid = this.cache.computeIfAbsent(id, GridRenderCache::new);
            // 先投递后台任务，使首份剖分与渲染线程的空间树构建重叠。
            List<RelayPoint> points = relays.get(id);
            if (points != null) {
                grid.tracked.prepare(points, gameTime);
            } else {
                grid.tracked.reset();
            }
            List<PowerRange> ranges = supplies.getOrDefault(id, List.of());
            List<PowerRange> wires = transmissions.getOrDefault(id, List.of());
            boolean separate = !wires.isEmpty() && !wires.equals(ranges);
            if (!analytic(ranges) || !analytic(wires)) {
                // 不拆开同一并集，否则球盒与扩展面片相交的内部仍会被绘制。
                List<LineSegment> lines = points == null ? List.of() : grid.tracked.project(points);
                GridRenderState supply = grid.mesh(ranges, lines, deficits.contains(id));
                grids.add(supply);
                if (separate) {
                    grids.add(grid.transmission(wires, supply.mesh()));
                }
            } else {
                if (!ranges.isEmpty()) {
                    surfaces.add(grid.surfaces(ranges, deficits.contains(id)));
                }
                if (separate) {
                    surfaces.add(grid.transmission(wires, ranges.size()));
                }
                if (points != null) {
                    grids.add(grid.lines(points));
                }
            }
            if (points != null) {
                age = Math.max(age, grid.tracked.age(gameTime));
            }
        }
        return new PowerRangeFrame(grids, phase(gameTime, partialTick), surfaces, age);
    }

    private static boolean analytic(List<PowerRange> ranges) {
        for (PowerRange range : ranges) {
            if (!(range instanceof Sphere || range instanceof OrientedBox)) {
                return false;
            }
        }
        return true;
    }

    private static double phase(long gameTime, float partialTick) {
        return (gameTime % STRIPE_PERIOD + partialTick) / (double) STRIPE_PERIOD;
    }

    private Set<Long> active(Map<Long, List<PowerRange>> supplies, Map<Long, List<PowerRange>> transmissions) {
        Set<Long> ids = supplies.keySet();
        if (!transmissions.isEmpty()) {
            ids = new LinkedHashSet<>(ids);
            ids.addAll(transmissions.keySet());
        }
        this.prune(ids);
        return ids;
    }

    private void prune(Set<Long> groups) {
        this.cache.entrySet().removeIf(entry -> {
            if (groups.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().tracked.reset();
            return true;
        });
    }

    /// 卸载世界或停用显示时释放缓存并撤回尚未执行的异步剖分，已提取的帧仍可绘制。
    public void clear() {
        this.prune(Set.of());
    }
}
