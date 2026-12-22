# 电网性能测试

| 基准 | 内容 |
| --- | --- |
| [2026-12-22 · 第二阶段](2026-12-22-phase2/README.md) | 混合范围 OIT、紧凑空间桶和剖分复用；全效果六轮、首次连线、区块往返和独立库复测 |
| [2026-12-22 · 重构后](2026-12-22-refactor/README.md) | 2,048 / 512 全效果六轮，原 15 组复测，真实区块往返、存档对照、旋转混合场景和万端口测试 |
| [2026-12-22 · 基线 `9541ae3`](2026-12-22-baseline/README.md) | 半径 32；15 组真实客户端与集成服务器场景、万端口微基准、半径对照与 JFR 热点 |

## 如何复测

使用 JDK 25 和 Node.js，在仓库根目录依次执行。Windows 用 `./gradlew.bat`，其余平台改用 `./gradlew`。`perf` 是[独立源集](../../test/perf.gradle)，不打入发行包；游戏目录是 **`test/build/perf/run/`**。只有 `runPerfClient` 会自动新建测试世界、切换场景、截图并退出，不使用普通客户端存档。保持 1280 × 720，不要最小化，不同时运行其他游戏或压测。

```powershell
./gradlew.bat :test:runPerfClient
./gradlew.bat :test:perfReport
./gradlew.bat :test:perfCore
```

- `:test:runPerfClient` 默认 `acceptance`：空场后交替运行单层和双层各三轮，每轮采样 64 秒。启动、生成世界、预热和切换另计。快速检查可加 `'-Pperf.repeats=1' '-Pperf.seconds=8'`，不算正式验收。
- `:test:perfReport` 用 [report.cjs](../../test/src/perf/report.cjs) 读取 `run/{frames,ticks,stages}.csv`，写到 `test/build/perf/{game.csv,report.md}`。**在开始下一次游戏前先归档这些文件**，同名输出会覆盖。`valid` 检查窗口、跟踪、可见性、实际外壳提交数、透明度子通道数、线段是否存在和每刻移动次数；不代表逐像素图形正确。`steady` 是逐场景的四个稳态指标；`hot_switch` 只评估有实际整网拔插的场景，核对拔插、显示预热帧和预热刻是否均低于 100 ms；不包含整个场景的创建、另测的区块切换或异步首批连线等待。`first_links` 单列从首帧开始到首次有连线是否少于 100 ms，无连线场景留空。不要仅凭 `steady` 宣称没有卡顿。
- `:test:perfCore` 在独立 JVM 运行 [CoreBench](../../test/src/perf/java/dev/anvilcraft/powertest/CoreBench.java)，结果在 `test/build/perf/core.csv`。`runPerfClient` 和 `perfCore` 可以分别加 `'-Pperf.jfr=true'`，生成 `game.jfr` 或 `core.jfr`；录制时的耗时不要混入正式成绩。

### 其他场景

下面每行是一次独立启动。原始帧、世界、截图、JFR 只保存在构建目录里。

```powershell
./gradlew.bat :test:runPerfClient '-Pperf.suite=baseline'
./gradlew.bat :test:runPerfClient '-Pperf.suite=mixed' '-Pperf.seconds=10' '-Pperf.reload=true'
./gradlew.bat :test:runPerfClient '-Pperf.suite=mixed' '-Pperf.seconds=10' '-Pperf.reload=true' '-Pperf.oit=true'
./gradlew.bat :test:runPerfClient '-Pperf.suite=chunks' '-Pperf.layers=2'
./gradlew.bat :test:runPerfClient '-Pperf.suite=chunks' '-Pperf.layers=2' '-Pperf.control=true'
./gradlew.bat :test:runPerfClient '-Pperf.suite=custom' '-Pperf.width=16' '-Pperf.depth=16' '-Pperf.moving=32' '-Pperf.pitch=8' '-Pperf.display=full' '-Pperf.seconds=10'
```

- `baseline` 重放原始 15 组的规模、间距、时长与显示组合。`mixed` 使用关闭发电的旋转盒、一个额外的负载灯和运动球，`reload=true` 在前两个非空场景之间重新载入资源。`'-Pperf.oit=true'` 另开改进透明度；查看日志 `PERF DRAW` 核对实际通道。第二阶段起，每帧核对实际执行的不同 OIT 阶段数（开启为 3，普通为 0），外壳数取各阶段最小值。旧原始记录没有子通道信息，报告对应字段留空。
- `chunks` 仅用于生命周期诊断，读取 **`run/chunks.csv` 与日志 `PERF CHUNK` / `PERF SAVE`**，不要使用稳态 `perfReport`。`layers` 取 1 或 2。玩家离开 1,200 格再返回，`phase=0/1/2` 分别为原地、离开、返回。`control=true` 在相同测试宿主上跳过实际接线，不是正常游戏功能。`wire_ms` 是两次服务端 Post 事件之间接线/断线的总耗时，可能包括刻间任务；`tick_ms` 是游戏记录的本刻耗时，二者不能相减。`batches` 统计该区间实际调用次数，`max_batch_size` 指耗时最长一次涉及的端口数，`max_batch_ms` 与 `max_batch_end_uptime_ms` 是它的墙钟耗时和结束时的 JVM 运行时间。`wire_cpu_ms` 是各调用的线程 CPU 时间之和，受系统计时精度影响。
- `custom` 可配置 `width/depth/layers/pitch/moving/seconds`。`display=full|shell|links|off` 分别代表完整显示、仅外壳、仅连线、关闭电网显示。还可以传 `radius`、`amplitude`、`seed`。场景必须能放下足量受跟踪的运动实体，且能组成单网；超出视野或拆成多网时按无效测试处理。

比较时应同时注明总数、层数、间距、半径、移动数量、相机和显示模式。独立库的批次耗时不是游戏的 MSPT；渲染循环的 FPS 也不是显示器刷新率。
