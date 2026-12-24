# 第十三阶段：区块往返等待过睡诊断

2026-12-23（测试机本地时间） · [第十二阶段](../2026-12-23-phase12/README.md) · [性能总览](../README.md) · [区块往返数据](travel.csv)

**第十三阶段没有宣称全部卡顿已解决。** 第十一阶段区块对照中出现过 114.37 ms 和 105.37 ms 的相邻 Post 间隔；新增 trace 显示其中一类主要由 `BlockableEventLoop.waitForTasks()` 的平台等待过睡叠加，另一类还包含真实的区块缓存 / 距离管理工作。本阶段增加了一个只存在于独立 `perf` 源集、默认关闭的 `preciseWait` 实验，按 1 ms 以内的小片段等待，并在最后 250 μs 自旋；只对集成服务器线程生效，普通客户端、普通服务器和正式压测默认都不启用。

## 改动

- [BlockableEventLoopTrace](../../../test/src/perf/java/dev/anvilcraft/powertest/trace/BlockableEventLoopTrace.java)只在 `power.trace=true` 的诊断压测中重定向 `waitForTasks()` 的 `LockSupport.parkNanos`。
- [PreciseWait](../../../test/src/perf/java/dev/anvilcraft/powertest/PreciseWait.java)在 `power.preciseWait=true` 时把原版一次 100 μs 的等待拆成最多 1 ms 的截止时间片，并保留中断返回语义；属性未启用时直接调用原版 `parkNanos`。
- [压测参数](../../../test/perf.gradle)把 `perf.preciseWait` 传给隔离客户端。它没有修改 `power` 库、元件 tick、功率结算、区块保存或普通游戏的默认线程调度。

## 复现

基线和实验均使用独立 C 盘测试世界、半径 32、间距 8、2,048 个元件、512 个运动元件、分批建场、`prepared` 传送、G1 fixed 堆和完整 trace。每次都是三段各 180 刻：原地、离开到远点、返回原点；对比只取离开 / 返回两段，原地段还包含诊断用手动保存，不能混入旅行结论。

```powershell
./gradlew.bat :test:runPerfClient "-Pperf.storage=$env:TEMP" '-Pperf.suite=chunks' '-Pperf.layers=1' '-Pperf.trace=true' '-Pperf.travel=prepared' '-Pperf.latency=g1-fixed' '-Pperf.placement=staged'
./gradlew.bat :test:runPerfClient "-Pperf.storage=$env:TEMP" '-Pperf.suite=chunks' '-Pperf.layers=1' '-Pperf.trace=true' '-Pperf.preciseWait=true' '-Pperf.travel=prepared' '-Pperf.latency=g1-fixed' '-Pperf.placement=staged'
```

`layers=2` 分别替换单层命令中的 `layers=1`。完整原始样本在本地 `build/saved-p13base1/`、`build/saved-p13base2/`、`build/saved-p13prec1/` 和 `build/saved-p13prec2/`，仓库只提交聚合后的 [travel.csv](travel.csv)。

## 离开 / 返回结果

| 模式 | 层数 | 区段 | 最大刻 | 最大帧 | 最大 Post | 最大等待区间 | 最大 park 累计 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| baseline | 1 | 离开 | 49.0770 | 55.1802 | 86.6128 | 51.4553 | 45.2720 |
| baseline | 1 | 返回 | 41.8383 | 26.8240 | 89.7477 | 44.2328 | 44.2051 |
| baseline | 2 | 离开 | 50.7330 | 74.3721 | 90.6182 | 46.7858 | 46.0159 |
| baseline | 2 | 返回 | 47.0773 | 40.0039 | 94.1320 | 45.4141 | 40.3217 |
| preciseWait | 1 | 离开 | 31.9723 | 73.6364 | 77.2663 | 50.0307 | 41.8431 |
| preciseWait | 1 | 返回 | 44.2538 | 43.5575 | 90.4824 | 43.8199 | 39.8312 |
| preciseWait | 2 | 离开 | 40.9412 | 68.2783 | 89.6759 | 50.4137 | 36.6457 |
| preciseWait | 2 | 返回 | 30.2298 | 41.6539 | 87.6555 | 72.4637 | 70.3985 |

表中的聚合数据由 [travel.csv](travel.csv) 生成；所有数值单位为 ms。每种模式和层数只有一次完整三段运行，且 Windows 调度、区块生成和磁盘状态会影响结果，不把一次 A/B 运行当成统计显著结论。
## 结论与未解决项

- 四次运行的离开 / 返回区段最大 Post 均低于 100 ms；本阶段两组 baseline 的最大值为 94.132 ms，两组 `preciseWait` 的最大值为 90.4824 ms。单层离开从 86.6128 ms 降至 77.2663 ms，双层返回从 94.132 ms 降至 87.6555 ms，但其余行的波动仍明显，不能据此断言稳定收益。
- `preciseWait` 可以降低一部分 `park` 累计等待，但不能消除真实的 `ServerLevel`、`ServerChunkCache` 和 `DistanceManager` 工作；它也不能处理手动保存。最新实验的两次原地手动保存仍达到 132.415 / 166.7851 ms，分别包含 119.4075 / 153.5499 ms 的 `saveEverything`，所以不能写成“全场景通过”。
- 该实验默认关闭，且只随 trace 配置加载。它是诊断和隔离压测工具，不是对 Minecraft 全局等待实现的无条件替换。把最后 250 μs 改成更长的自旋可能降低过睡，但会增加 CPU 占用，不在本阶段盲目扩大。
- 之前的 114.37 / 105.37 ms 不是由电网图提交或三角化连线证明为主因；目前仍有区块缓存、距离管理、实体保存以及 Windows 调度的混合影响。下一阶段优先验证服务端线程优先级是否能在不改存档和游戏逻辑的情况下减少这些调度尖峰；若不能稳定改善，应保留失败报告并停止侵入核心代码。

## 验证

- `:test:compilePerfJava`、`:test:prepareClientRun` 和 Checkstyle 通过。
- 四次隔离客户端均完成 540 个区块样本，电网在离开时完全卸载、返回时恢复 2,048 个端口和 512 个运动元件；服务器 / 客户端网号一致。
- 失败的 Mixin 注入尝试已修正为对 `BlockableEventLoop.waitForTasks()` 的独立目标，未将未验证实现提交到报告。
