# 运动中继存档重放：近景帧时间和远网可见性

## 复现与改动

同一存档内有 353 个范围源，其中一帧有 102 个球心落在同一条平行于 X 轴的直线上。相机靠近这些运动中继时，帧时间随运动周期反复升高。这里有两个不同的问题：

- **近景开销。** 原本球心移动超过 16 格才重建邻居缓存。半径 2.5 格的球在振幅 4 格的运动中可以反复更换邻居，却始终不触发重建。按树的固定顺序取前 32 个邻居还容易只拿到同一行、同一侧的球。此时求并集仍能得到外壳，但会把过大的矩形送去逐像素求交。
- **远处外壳。** 在一次未发布、保留连线的普通透明管线对照中，将深度写入设为 `true` 后，移去 4 个远端范围会让提交数量减少 4，但地平线检测区的有效像素差异为 **0**，测试失败。关闭深度写入后同类对照为 **4,943** 像素。`2abb4e4` 已经不写深度，它在本机位也能显示远网；不能把这次实验当作该提交有相同缺陷的证据。保留场景深度测试和只读深度，未采用按距离丢弃外壳或限制连线总数的方案。

[SurfaceOrder](../../../power/src/main/java/dev/anvilcraft/power/client/SurfaceOrder.java) 现在按球半径的四分之一与 16 格中较小者判断缓存是否有效。半径或球、盒类型变化也会失效。优先搜索球心所在侧，只有球占用邻球名额。常规批次保留半径一半的搜索圈与 32 个候选，邻居不足 4 个时仍扩大一圈；半径一半内已满 32 个的批次改用一倍半径、最多 96 个候选。**这个上限只限制收紧包围盒的辅助平面，不是绘制预算。** 最终遮挡判定仍使用完整的空间树或覆盖全部局部候选的表。

## 同机位实测

Minecraft 26.4.1，NeoForge 26.4.1.3-beta，JDK 25，RTX 5060 / Vulkan，1920×1009，Fancy，视距 16，模拟距离 12，默认视锥，VSync 关闭。逐次启动，不并行开游戏。每轮从原存档重新复制，集成服务端执行 `tp @s -7.515 -60 83.897 177.6 22.7`，客户端与服务端均验证位置和朝向。预热至少 200 刻，正常运动、连线和外壳全部开启，采样 320 刻（两个运动周期）。断点、冻结和截图均在采样结束后。

| 运行 | 帧间隔数 | FPS | P50 ms | P95 ms | P99 ms | 最长 ms | 全部外壳 / 远端 | 差异像素 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 原邻居缓存，普通透明 | 653 | 40.9 | 23.50 | 42.85 | 48.22 | 50.81 | 352 / 4 | 5743 |
| 优化后，普通透明 A | 3281 | 205.2 | 4.62 | 7.55 | 10.92 | 19.87 | 352 / 4 | 5055 |
| 优化后，OIT | 1634 | 102.2 | 9.37 | 14.25 | 19.08 | 30.37 | 353 / 4 | 4642 |
| 优化后，普通透明 + g1-fixed | 3264 | 204.2 | 4.60 | 8.06 | 11.12 | 16.99 | 352 / 4 | 5034 |
| 优化后，普通透明 B | 3255 | 203.6 | 4.59 | 7.86 | 10.44 | 26.17 | 352 / 4 | 5349 |

基线在相同驱动中使用 `2abb4e4` 的 `SurfaceOrder`。两轮默认普通透明独立启动，OIT 单独测三通道；`g1-fixed` 额外启用仓库已有的固定堆和线程参数，不是默认配置。FPS 用整段时长和帧数计算，分位数取相邻 `RenderFrameEvent.Post` 的间隔，不把 [每秒日志](samples.csv) 里的 `getFrameTimeNs()` 当整帧时间，也不把单次 JDB 快照当平均值。不同启动的实体相位、网号、系统负载均可能不同。

两轮默认配置的 P99 帧时间相对基线下降了约 77%–78%。[每秒样本](samples.csv) 共 5 × 16 行，表中各轮依次对应 `before`、`after`、`final-oit`、`fixed` 和 `final`。这里的“全部外壳”是冻结后对照图的提交数量，不是剔除前的范围源总数。

**长帧没有全部归因。** 较早两轮普通透明调试窗口的最长帧是 85.24 和 85.37 ms，当时未同步记录安全点；加上日志后的默认复测未稳定复现，不能据此归因于 GC。另一次 OIT 诊断的 52.21 ms 帧只与 11.58 ms 的 G1 Remark 安全点重叠。固定堆有一轮因机位偏移被断言中止，表中采用独立通过的一轮。不要把单轮峰值当作任意负载下的上界。

另运行 `./gradlew.bat :test:perfCore '-Pperf.core=overlap'` 检查半径 32 的 2,048 个球、512 个运动元件。单层和双层各 500 对测量均通过外壳字节与连线端点一致性校验，串行 P99 分别为 1.75 和 3.06 ms。这项 [CPU 微基准](../2026-12-23-phase17/README.md) 不代表游戏帧率。

## 如何复测

需要本地 `test/run-26.4.1/saves/New World` 中的这张压力地图，仓库不分发存档。先退出使用该存档的客户端。测试只打开 `test/build/client-test/run/saves/replay`；下次启动会重新同步整个专用目录，要留存的截图和日志请提前复制出去。没有这张地图时可做 [合成近景测试](../2026-12-23-near/README.md)，结果不直接可比。

```powershell
./gradlew.bat :test:runClientTest --console=plain --debug-jvm
# 可选，分别追加 '-PclientTest.oit=true'、'-Pperf.latency=g1-fixed' 或 '-PclientTest.culling=off'
```

另一终端检查客户端的 JDWP 监听地址，按实际地址连接。以下是本机示例：

```powershell
Get-NetTCPConnection -LocalPort 5005 -State Listen
jdb -connect 'com.sun.jdi.SocketAttach:hostname=::1,port=5005'
```

```text
stop in dev.anvilcraft.powertest.client.ClientDebugCommandTest.verifyAndFinish
cont
```

命中后执行：

```text
where
print dev.anvilcraft.powertest.client.ClientTestTelemetry.fps
print dev.anvilcraft.powertest.client.ClientTestTelemetry.frameTimeNs
print dev.anvilcraft.powertest.client.ClientTestTelemetry.width
print dev.anvilcraft.powertest.client.ClientTestTelemetry.height
cont
```

[测试驱动](../../../test/src/clientTest/java/dev/anvilcraft/powertest/client/ClientDebugCommandTest.java) 每 20 刻检查可见与绘制数量相等，核对普通透明或 OIT 通道数。采样后执行 `tick freeze`，用游戏的 `Screenshot.grab` 在 `test/build/client-test/run/screenshots/` 写出三张图：

1. `remote-range-debug.png`：保留连线和外壳的正常画面。
2. `remote-range-shells.png`：仅关闭连线。冻结世界不代表已经提交的异步剖分已完成，因此不让连线影响两张对照图。
3. `remote-range-control.png`：保持连线关闭，再从副本客户端临时拿掉距站位至少 64 格的范围源，拍完恢复。实体和方块不变。

要求至少 4 个远端范围，绘制数应恰好减少对应数量；后两张图在横向 1/3–2/3、纵向 1/7–1/4 的地平线区域中，至少 500 个像素有一个 RGB 通道变化超过 24。该阈值只适用于这个机位和分辨率，验证远处外壳对画面有贡献，不证明每个球面像素完全等价，也不验证未加载区块。

通过时 `logs/latest.log` 只有一个 `ANVILPOWER_CLIENT_TEST_PASS remote-range-debug`，Gradle 输出 `BUILD SUCCESSFUL`。失败查看 `ANVILPOWER_CLIENT_TEST_FAIL`、所在步骤、`CLIENT_TEST_SLOW_FRAME` 和 `client-test-jvm.log`。`clientTest` 源集与普通游戏、压测及发布包分离。
