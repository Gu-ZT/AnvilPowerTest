package dev.anvilcraft.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/// 通用电网多方块机身、供电盒与中继传电范围构造工具。
public final class PowerPylonGeometry {
    /// 默认配电桩水平供电边长（方块）。
    public static final int DEFAULT_PYLON_SUPPLY_SPAN = 12;
    /// 默认供电盒竖向半高（方块）。
    public static final double DEFAULT_SUPPLY_HALF_HEIGHT = 6d;

    private static final Quaternionf IDENTITY = new Quaternionf();

    private PowerPylonGeometry() {
    }

    /// 构造单格设备的标准轴对齐立方体碰撞体积（边长 `1`）。
    ///
    /// @param pos 方块坐标
    /// @return 居中于该方块的立方体范围
    public static OrientedBox singleBlockBody(BlockPos pos) {
        return OrientedBox.cube(Vec3.atCenterOf(pos), 0.5d);
    }

    /// 按占地尺寸与水平朝向构造多方块设备的轴对齐碰撞盒。
    ///
    /// 基准朝向为 `NORTH`（`-Z`），主控原点位于局部坐标 `[0, 0, 0]`，`+X` 向东、`+Y` 向上、`+Z` 向南。
    ///
    /// @param origin 主控方块世界坐标
    /// @param sizeX 默认朝向下的 X 轴跨度，必须为正数
    /// @param sizeY Y 轴高度跨度，必须为正数
    /// @param sizeZ 默认朝向下的 Z 轴跨度，必须为正数
    /// @param facing 设备水平朝向
    /// @return 旋转对齐后的机身碰撞盒
    public static OrientedBox multiblockBody(BlockPos origin, int sizeX, int sizeY, int sizeZ, Direction facing) {
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            throw new IllegalArgumentException("设备尺寸必须为正整数");
        }
        int minX;
        int maxX;
        int minZ;
        int maxZ;
        switch (facing) {
            case EAST -> {
                minX = -(sizeZ - 1);
                maxX = 0;
                minZ = 0;
                maxZ = sizeX - 1;
            }
            case SOUTH -> {
                minX = -(sizeX - 1);
                maxX = 0;
                minZ = -(sizeZ - 1);
                maxZ = 0;
            }
            case WEST -> {
                minX = 0;
                maxX = sizeZ - 1;
                minZ = -(sizeX - 1);
                maxZ = 0;
            }
            case NORTH, UP, DOWN -> {
                minX = 0;
                maxX = sizeX - 1;
                minZ = 0;
                maxZ = sizeZ - 1;
            }
            default -> {
                minX = 0;
                maxX = sizeX - 1;
                minZ = 0;
                maxZ = sizeZ - 1;
            }
        }
        double centerX = origin.getX() + (minX + maxX + 1) * 0.5d;
        double centerY = origin.getY() + sizeY * 0.5d;
        double centerZ = origin.getZ() + (minZ + maxZ + 1) * 0.5d;
        double halfX = (maxX - minX + 1) * 0.5d;
        double halfY = sizeY * 0.5d;
        double halfZ = (maxZ - minZ + 1) * 0.5d;
        return new OrientedBox(new Vec3(centerX, centerY, centerZ), new Vec3(halfX, halfY, halfZ), IDENTITY);
    }

    /// 返回指定轴对齐碰撞盒的顶面中心世界坐标。
    ///
    /// @param body 设备碰撞盒
    /// @return 顶面中心坐标
    public static Vec3 topCenterOf(OrientedBox body) {
        Vec3 center = body.center();
        return new Vec3(center.x, center.y + body.halfSize().y, center.z);
    }

    /// 以设备机身水平中心为基准构造对称覆盖盒。
    ///
    /// @param body 设备机身碰撞盒
    /// @param originY 基准底部高度
    /// @param halfSpanX X 轴半边长，必须为正数
    /// @param halfHeightY Y 轴半高，必须为正数
    /// @param halfSpanZ Z 轴半边长，必须为正数
    /// @return 对称覆盖盒
    public static OrientedBox centeredBox(
        OrientedBox body,
        double originY,
        double halfSpanX,
        double halfHeightY,
        double halfSpanZ
    ) {
        if (halfSpanX <= 0d || halfHeightY <= 0d || halfSpanZ <= 0d) {
            throw new IllegalArgumentException("范围半边长必须为正数");
        }
        Vec3 center = new Vec3(body.center().x, originY + halfHeightY, body.center().z);
        return new OrientedBox(center, new Vec3(halfSpanX, halfHeightY, halfSpanZ), IDENTITY);
    }

    /// 构造默认 `2×4×2` 配电桩对应的 `12×12` 水平无线供电盒。
    ///
    /// @param origin 主控方块坐标
    /// @param facing 水平朝向
    /// @return 供电覆盖盒
    public static OrientedBox pylonSupplyBox(BlockPos origin, Direction facing) {
        return pylonSupplyBox(origin, facing, 2, 4, 2, DEFAULT_PYLON_SUPPLY_SPAN, DEFAULT_SUPPLY_HALF_HEIGHT);
    }

    /// 构造指定机身尺寸与供电跨度的配电桩无线供电盒。
    ///
    /// @param origin 主控方块坐标
    /// @param facing 水平朝向
    /// @param footprintX 机身 X 轴占地跨度
    /// @param bodyHeight 机身高度
    /// @param footprintZ 机身 Z 轴占地跨度
    /// @param supplySpan 水平供电边长，必须为正数
    /// @param supplyHalfHeight 竖向供电半高，必须为正数
    /// @return 供电覆盖盒
    public static OrientedBox pylonSupplyBox(
        BlockPos origin,
        Direction facing,
        int footprintX,
        int bodyHeight,
        int footprintZ,
        double supplySpan,
        double supplyHalfHeight
    ) {
        OrientedBox body = multiblockBody(origin, footprintX, bodyHeight, footprintZ, facing);
        double halfSpan = supplySpan * 0.5d;
        return centeredBox(body, origin.getY(), halfSpan, supplyHalfHeight, halfSpan);
    }

    /// 构造配电桩的三体积配置（机身碰撞盒、传电球与局部供电盒）。
    ///
    /// @param origin 主控方块坐标
    /// @param facing 水平朝向
    /// @param transmissionRadius 传电球半径
    /// @param supplySpan 水平供电边长
    /// @param supplyHalfHeight 竖向供电半高
    /// @return 配电桩范围配置
    public static PowerRanges pylonRanges(
        BlockPos origin,
        Direction facing,
        double transmissionRadius,
        double supplySpan,
        double supplyHalfHeight
    ) {
        OrientedBox body = multiblockBody(origin, 2, 4, 2, facing);
        Sphere transmission = new Sphere(body.center(), transmissionRadius);
        double halfSpan = supplySpan * 0.5d;
        OrientedBox supply = centeredBox(body, origin.getY(), halfSpan, supplyHalfHeight, halfSpan);
        return new PowerRanges(body, transmission, supply);
    }

    /// 构造纯传电中继节点（不直接供电）的三体积配置。
    ///
    /// @param origin 主控方块坐标
    /// @param facing 水平朝向
    /// @param footprintX 机身 X 轴跨度
    /// @param bodyHeight 机身高度
    /// @param footprintZ 机身 Z 轴跨度
    /// @param transmissionRadius 传电球半径
    /// @return 中继节点范围配置
    public static PowerRanges relayRanges(
        BlockPos origin,
        Direction facing,
        int footprintX,
        int bodyHeight,
        int footprintZ,
        double transmissionRadius
    ) {
        OrientedBox body = multiblockBody(origin, footprintX, bodyHeight, footprintZ, facing);
        Sphere transmission = new Sphere(body.center(), transmissionRadius);
        return new PowerRanges(body, transmission, null);
    }

    /// 构造大型核心汇流节点的三体积配置，同时具备传电球与大范围供电盒。
    ///
    /// @param origin 主控方块坐标
    /// @param facing 水平朝向
    /// @param footprintX 机身 X 轴跨度
    /// @param bodyHeight 机身高度
    /// @param footprintZ 机身 Z 轴跨度
    /// @param transmissionRadius 传电球半径
    /// @param supplyHalfSpan 供电盒水平半边长
    /// @param supplyHalfHeight 供电盒竖向半高
    /// @return 核心汇流节点范围配置
    public static PowerRanges hubRanges(
        BlockPos origin,
        Direction facing,
        int footprintX,
        int bodyHeight,
        int footprintZ,
        double transmissionRadius,
        double supplyHalfSpan,
        double supplyHalfHeight
    ) {
        OrientedBox body = multiblockBody(origin, footprintX, bodyHeight, footprintZ, facing);
        Sphere transmission = new Sphere(body.center(), transmissionRadius);
        OrientedBox supply = centeredBox(body, origin.getY(), supplyHalfSpan, supplyHalfHeight, supplyHalfSpan);
        return new PowerRanges(body, transmission, supply);
    }
}
