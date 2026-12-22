package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import dev.anvilcraft.power.PowerRange;
import dev.anvilcraft.power.Sphere;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/// 一个电网的凸多面体外壳并集。只保留上一帧的裁剪结果，不参与电网连通判定。
final class MeshUnion {
    private List<PowerRange> previous = List.of();
    private List<ClippedMeshPart> parts = List.of();
    private RangeMesh mesh = new RangeMesh(List.of(), List.of());

    RangeMesh build(List<PowerRange> ranges) {
        if (this.previous.equals(ranges)) {
            return this.mesh;
        }
        if (ranges.size() == 1) {
            this.parts = List.of();
            this.mesh = RangeMesh.of(ranges.getFirst());
        } else {
            this.mesh = this.rebuild(ranges);
        }
        this.previous = List.copyOf(ranges);
        return this.mesh;
    }

    private RangeMesh rebuild(List<PowerRange> ranges) {
        // 盒面先切球体，即使切面恰好与球的整圈经纬线对齐，也能一次生成完整的交线。
        var ordered = new ArrayList<>(ranges);
        ordered.sort(Comparator.comparing(range -> range instanceof Sphere));
        List<RangeSolid> solids = new ArrayList<>(ordered.size());
        for (int i = 0; i < ordered.size(); i++) {
            solids.add(this.resolveSolid(i, ordered.get(i)));
        }
        List<ClippedMeshPart> next = new ArrayList<>(solids.size());
        List<List<Vec3>> faces = new ArrayList<>();
        List<LineSegment> edges = new ArrayList<>();
        for (RangeSolid solid : solids) {
            List<RangeSolid> neighbors = solids.stream()
                .filter(other -> other != solid && solid.bounds.intersects(other.bounds))
                .toList();
            ClippedMeshPart part = this.resolvePart(solid, neighbors);
            next.add(part);
            faces.addAll(part.visible().faces());
            edges.addAll(part.visible().edges());
        }
        this.parts = next;
        return new RangeMesh(faces, edges);
    }

    private RangeSolid resolveSolid(int index, PowerRange range) {
        if (index < this.parts.size()) {
            RangeSolid previous = this.parts.get(index).owner();
            if (previous.range.equals(range)) {
                return previous;
            }
        }
        return new RangeSolid(index, range);
    }

    private ClippedMeshPart resolvePart(RangeSolid solid, List<RangeSolid> neighbors) {
        // 顺序参与共面归属判定，因此只复用相同下标和邻居顺序的片段。
        if (solid.index < this.parts.size()) {
            ClippedMeshPart previous = this.parts.get(solid.index);
            if (previous.owner() == solid && previous.neighbors().equals(neighbors)) {
                return previous;
            }
        }
        RangeMesh visible = new MeshClipper(neighbors).clip(solid);
        return new ClippedMeshPart(solid, neighbors, visible);
    }
}
