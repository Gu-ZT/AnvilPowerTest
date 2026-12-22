package dev.anvilcraft.power.client;

import dev.anvilcraft.power.LineSegment;
import net.minecraft.world.phys.Vec3;

import java.util.AbstractList;
import java.util.Objects;
import java.util.RandomAccess;

/// 本帧独占的只读端点对。通用列表访问时才构造线段，顶点提交直接取两个坐标。
final class ProjectedLinks extends AbstractList<LineSegment> implements RandomAccess {
    private final Vec3[] vertices;
    private final int count;

    ProjectedLinks(Vec3[] vertices, int count) {
        this.vertices = vertices;
        this.count = count;
    }

    Vec3 start(int index) {
        return this.vertices[2 * index];
    }

    Vec3 end(int index) {
        return this.vertices[2 * index + 1];
    }

    /// 获取当前帧内通过范围相交检查的线段。
    ///
    /// @param index 从零开始的线段下标
    /// @return 与端点方向一致的线段
    @Override
    public LineSegment get(int index) {
        Objects.checkIndex(index, this.count);
        return new LineSegment(this.start(index), this.end(index));
    }

    /// 获取当前帧的有效连线数，不包含不相交的候选边。
    ///
    /// @return 可提交的线段数
    @Override
    public int size() {
        return this.count;
    }
}
