package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.BitSet;
import java.util.List;

/// 帧内只读的几何和颜色。掩码只在首次剔除时分配，不复制端点或修改原始投影。
record GridRenderState(RangeMesh mesh, List<LineSegment> links, int rgb, int stripeRgb, boolean transmission, @Nullable BitSet hidden) {
    GridRenderState(RangeMesh mesh, List<LineSegment> links, int rgb, int stripeRgb) {
        this(mesh, links, rgb, stripeRgb, false, null);
    }

    int linkCount() {
        return this.hidden == null ? this.links.size() : this.links.size() - this.hidden.cardinality();
    }

    int nextLink(int index) {
        return this.hidden == null ? index : this.hidden.nextClearBit(index);
    }

    Vec3 start(int index) {
        return this.links instanceof ProjectedLinks flat ? flat.start(index) : this.links.get(index).start();
    }

    Vec3 end(int index) {
        return this.links instanceof ProjectedLinks flat ? flat.end(index) : this.links.get(index).end();
    }

    GridRenderState cullLinks(Frustum frustum, double margin) {
        BitSet rejected = null;
        for (int i = this.nextLink(0); i < this.links.size(); i = this.nextLink(i + 1)) {
            if (!frustum.isVisible(new AABB(this.start(i), this.end(i)).inflate(margin))) {
                if (rejected == null) {
                    rejected = new BitSet(this.links.size());
                    if (this.hidden != null) {
                        rejected.or(this.hidden);
                    }
                }
                rejected.set(i);
            }
        }
        if (rejected == null) {
            return this;
        }
        return new GridRenderState(this.mesh, this.links, this.rgb, this.stripeRgb, this.transmission, rejected);
    }
}
