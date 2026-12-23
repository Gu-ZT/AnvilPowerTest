package dev.anvilcraft.power.client;

import dev.anvilcraft.power.DelaunayTriangulator;
import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.PowerRange;

import java.util.List;

/// 同一电网的可见外壳和被跟踪的中继端点分别缓存，视锥变化不触发重新剖分。
final class GridRenderCache {
    private static final int DEFICIT_RGB = 0xFF2020;
    final RelayLinks tracked = new RelayLinks();
    private final MeshUnion union = new MeshUnion();
    private final int rgb;
    private SurfaceOrder order = new SurfaceOrder(List.of());
    private List<PowerRange> lastRelays = List.of();
    private List<LineSegment> links = List.of();

    GridRenderCache(long gridId) {
        this.rgb = PowerRangeRenderer.color(gridId);
    }

    SurfaceBatch surfaces(List<PowerRange> ranges, boolean deficit) {
        if (!this.order.matches(ranges)) {
            this.order = new SurfaceOrder(ranges);
        }
        return new SurfaceBatch(this.order, List.copyOf(ranges), this.rgb, deficit);
    }

    GridRenderState lines(List<RelayPoint> points) {
        return new GridRenderState(RangeMesh.EMPTY, this.tracked.project(points), this.rgb, this.rgb);
    }

    GridRenderState extract(List<PowerRange> ranges, List<PowerRange> relays, boolean deficit) {
        if (!this.lastRelays.equals(relays)) {
            this.links = DelaunayTriangulator.triangulate(relays);
            this.lastRelays = List.copyOf(relays);
        }
        return this.mesh(ranges, this.links, deficit);
    }

    GridRenderState mesh(List<PowerRange> ranges, List<LineSegment> lines, boolean deficit) {
        int stripeRgb = deficit ? DEFICIT_RGB : this.rgb;
        return new GridRenderState(this.union.build(ranges), lines, this.rgb, stripeRgb);
    }
}
