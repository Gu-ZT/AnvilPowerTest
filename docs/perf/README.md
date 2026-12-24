# 电网性能测试

| 基准 | 内容 |
| --- | --- |
| [运动中继存档重放](remote-range/README.md) | 353 个范围源，1920×1009 固定站位，普通透明与 OIT 远网像素差分、整帧分位数与 JDB 复测 |
| [2026-12-23 · 密集连线近景](2026-12-23-near/README.md) | 256 个中继的远近机位、连线与范围外壳分离对照，球冠投影优化及像素检查 |
| [2026-12-23 · 视角摇晃](2026-12-23-bobbing/README.md) | 实机复现和修复步态平移导致的外壳丢失，普通透明与 OIT 像素回归 |
| [2026-12-23 · 第十七阶段](2026-12-23-phase17/README.md) | 四轮成对异步投影实验、端点与上传字节一致性、固定堆实机剔除复测 |
| [2026-12-23 · 第十六阶段](2026-12-23-phase16/README.md) | 斜视整段剔除、石墙与洞口投影、拆墙恢复、并发负载及冷加载错色记录 |
| [2026-12-23 · 第十五阶段](2026-12-23-phase15/README.md) | 视锥剔除指标、保守遮挡实验与客户端多线程边界 |
| [2026-12-23 · 第十四阶段](2026-12-23-phase14/README.md) | 服务端线程优先级实验：结果不稳定，拒绝进入默认或压测配置 |
| [2026-12-23 · 第十三阶段](2026-12-23-phase13/README.md) | 区块往返的可选高分辨率任务等待，对比等待过睡与区块工作 |
| [2026-12-23 · 第十二阶段](2026-12-23-phase12/README.md) | 单人世界自动存档前的等待预算、连续 Pre / Post 双向检查及六轮复测 |
| [2026-12-23 · 第十一阶段](2026-12-23-phase11/README.md) | 连续窗口严格验收、固定堆 G1、恢复元数据临时文件同步写入标志 |
| [2026-12-23 · 第十阶段](2026-12-23-phase10/README.md) | 扁平端点快照、同帧收取异步结果、连线分配量及普通 / OIT 对照 |
| [2026-12-23 · 第九阶段](2026-12-23-phase9/README.md) | 合并批量断线证明，分批拆除微基准及 G1 区块往返 |
| [2026-12-23 · 第八阶段](2026-12-23-phase8/README.md) | 逐帧归并与安全点对齐、玩家保存分段，四次 G1 往返与两次 Shenandoah 对照 |
| [2026-12-23 · 第七阶段](2026-12-23-phase7/README.md) | 分批建场与纯追加批次、单批与总时长、六轮全效果最长停顿及 OIT |
| [2026-12-23 · 第六阶段](2026-12-23-phase6/README.md) | 世界元数据快照写入、跨盘对照、读写屏障和备份验证 |
| [2026-12-23 · 第五阶段](2026-12-23-phase5/README.md) | 传送取栈、巡检目标位置与卸载预算；单层和双层往返、等待与卡顿分别计时 |
| [2026-12-23 · 第四阶段](2026-12-23-phase4/README.md) | 帧内分段对照、跨帧外壳候选缓存与密集球网平移差分；正式六轮、OIT 和真实区块往返 |
| [2026-12-23 · 第三阶段](2026-12-23-phase3/README.md) | 批量建图、显示附件与客户端区块缓存，分段定位自动存档及远距离传送长刻 |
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
- `:test:perfReport` 用 [report.cjs](../../test/src/perf/report.cjs) 读取 `run/{frames,ticks,stages}.csv`，写到 `test/build/perf/{game.csv,report.md}`。**在开始下一次游戏前先归档这些文件**，同名输出会覆盖。`valid` 检查窗口、跟踪、可见性、实际外壳提交数、透明度子通道数、线段是否存在和每刻移动次数；第三阶段起还对显示源逐帧核对服务端网号、缺电和亮灭，`view_mismatches` 是不一致的源次数总计，关闭显示或旧版数据留空。以上不代表逐像素图形正确。`steady` 是逐场景的四个稳态指标；`hot_switch` 只评估有实际整网拔插的场景，核对拔插、显示预热帧和预热刻是否均低于 100 ms；不包含整个场景的创建、另测的区块切换或异步首批连线等待。`first_links` 单列从首帧开始到首次有连线是否少于 100 ms，无连线场景留空。不要仅凭 `steady` 宣称没有卡顿。
- `:test:perfCore` 在独立 JVM 运行 [CoreBench](../../test/src/perf/java/dev/anvilcraft/powertest/CoreBench.java)，结果在 `test/build/perf/core.csv`。加 `'-Pperf.core=unload'` 可单独运行[分批拆除对照](../../test/src/perf/java/dev/anvilcraft/powertest/UnloadBench.java)。使用 `'-Pperf.core=projection'` 测量[连线投影的帧内分配](../../test/src/perf/java/dev/anvilcraft/powertest/ProjectionBench.java)，需要 JDK 支持线程分配计数。`runPerfClient` 和 `perfCore` 可以分别加 `'-Pperf.jfr=true'`，生成 `game.jfr` 或 `core.jfr`；录制时的耗时不要混入正式成绩。

### 连续验收与复现

第十一阶段起可使用严格入口（默认 `acceptance` 方案）。下列两行用同一个已有的测试父目录，目录内会创建独立的 `anvil-power-perf/`。想用仓库所在盘则两行都去掉 `perf.storage`。快照仅用于可丢弃世界。

```powershell
./gradlew.bat :test:runPerfClient "-Pperf.storage=$env:TEMP" '-Pperf.latency=g1-fixed' '-Pperf.placement=staged' '-Pperf.snapshot=true' '-Pperf.reserve=true'
./gradlew.bat :test:perfVerify "-Pperf.storage=$env:TEMP"
```

- `reserve=true` 是第十二阶段的可选实验，去掉即为第十一阶段的调度。只在未发布到局域网的单人集成服务器、恰有一个玩家、未暂停、未冻结、非冲刺的正常 20 TPS 下，自动存档前一次等待最多缩短 44 ms，剩余预算不低于 1 ms。继续执行原版等待和任务泵，返回时恢复绝对截止时间。会改变相邻两刻的实际间距，等待期间任务能看到临时截止时间。它不加速写盘、不处理手动保存，也不适用于要求每刻等间距的玩法。默认关闭，与 `snapshot` 独立。
- `g1-fixed` 可选，保持压测上限 3,200 MiB，初始堆也为 3,200 MiB，G1 区域 4 MiB、停顿目标 15 ms、游戏后台线程上限 2。启动时预先触碰堆页，代价是增加启动开销与常驻内存压力。不适用于内存紧张的机器，不是硬实时保证。
- `:test:perfVerify` 等价于 `node test/src/perf/report.cjs <本次运行目录> strict`。先生成常规报告，再与同次 `continuity.csv` 交叉检查：必须有空场和单层、双层交替各三轮，每轮 2,048 / 512、间距 8、全显示普通透明且至少 64 秒。半径、种子和视距按上述默认命令运行，校验器不从时序文件推测这些参数。少帧、断刻、时钟错位、样本超出覆盖范围、原有指标失败，或连续窗口中帧、刻、相邻 Post、相邻 Pre 任一达到 100 ms 都会返回非零状态。用 `node --test test/src/perf/continuity.test.cjs` 运行校验器自测。
- `continuity.csv` 的每行以一次发起换场的服务端 Post 为起点，以下一次换场或结束的 Post 为终点，刻号区间为 `(from_tick, to_tick]`。从首个非空场景建造前持续到最后一次采样后，包含所有批次、热拔插、显示、截图、自动存档及刻间调度；不包含启动、初始空场和关服。帧按回调到达时所属阶段计数，跨阶段不重置上一帧时间。第十二阶段起在 `ticks.csv` 写入 `pre_ns`，并从首个边界刻的 Pre 起连续检查相邻 Pre。`long_frames`、`long_ticks`、`long_posts`、`long_pres` 可能描述同一次卡顿，不应相加。旧版两份文件均无 Pre 时仍按原三项检查，不能混用新旧时钟。

### 分批搭建与峰值检查

```powershell
./gradlew.bat :test:runPerfClient '-Pperf.placement=staged' '-Pperf.latency=g1' '-Pperf.snapshot=true'
./gradlew.bat :test:perfReport
```

`placement=burst`（默认）一次执行整个建造计划。`staged` 在世界线程每刻执行一批，至多 160 条宿主指令，已用 6 ms 就不再取下一条，不会打断当前指令、结算或通知。分批是宿主主动选择的建造语义，不是推迟电网接入。`chunks` 仍在建造期间持续绘制；正式六轮仍在全部放完、整网拔插和稳定后才打开显示。对照方法见[第七阶段](2026-12-23-phase7/README.md)。

- `setup_ms` 是累计工作，`host_ms` 含计划生成和实际世界操作，`commit_ms` 含图结算和通知。`slices`、`slice_max_ms` 和 `wall_ms` 分别是批数、最慢一批、从开始计划到最后一次提交返回的总时间。分段探针在 `staged` 下的 `blocks`、`drones` 仅计生成指令，`slice` 标记实际批次。
- `no_setup_stall` 要求最大单批和建场至开放显示的最大帧、游戏刻、相邻 Post 间隔（`setup_frame_ms`、`setup_tick_ms`、`setup_post_ms`）都小于 100 ms。`no_warm_stall` 在热切换检查的基础上还检查预热及跨入正式采样的 Post 间隔（`warm_post_ms`），显示预热帧仍只计截图前。`no_sample_stall` 对正式采样期间的帧、游戏刻及相邻 Post 间隔（`post_max_ms`）做同样检查。与 `steady`、`hot_switch`、`first_links` 分开判断。旧记录没有该计时则留空。

### 世界元数据快照（实验，默认关闭）

```powershell
./gradlew.bat :test:runPerfClient '-Pperf.suite=chunks' '-Pperf.travel=prepared' '-Pperf.latency=g1' '-Pperf.trace=true' '-Pperf.snapshot=true'
node test/src/perf/trace.cjs test/build/perf/run chunks
```

`perf.snapshot=true` 仅在集成服务器允许静默非强制保存后台写入压缩好的 `level.dat`。第十一阶段起后台临时文件和原版一样使用 `SYNC` 写入后再替换；返回早于写盘的风险仍然存在。压测时核对 `PERF SNAPSHOT verified=true`，`write` 从提交到完成替换，不含回读校验。同步对照去掉 `perf.snapshot`。可选 `'-Pperf.storage=C:\已有目录'`，会改用该目录下独立的 `anvil-power-perf/` 替代 `test/build/perf/`，执行报告脚本时也应改路径。不会迁移存档。`runClient` 可以显式开启快照但不会改运行目录；**仅用于可丢弃的测试世界**，请先阅读[保存边界](2026-12-23-phase6/README.md)。

### 客户端同场对照

```powershell
./gradlew.bat :test:runPerfClient '-Pperf.suite=audit'
node test/src/perf/audit.cjs test/build/perf/run
```

[audit](../../test/src/perf/java/dev/anvilcraft/powertest/FrameAudit.java) 在一次启动内依次跑空场、2,048 个中继的单层和双层布局。每个非空布局在**同一张电网**上按 `FVN / VNF / NFV / VFN / FNV / NVF` 轮换，每窗 3 秒，共 54 秒。每种模式都出现在每个组内位置两次。`seconds`、`repeats`、`display` 不覆盖这个方案。使用默认普通透明，不要额外开 OIT 或资源重载。

- `F` 完整校验显示源、可见性、网号、缺电与亮灭。`V` 保留可见性和连线端点扫描，跳过网号、缺电与亮灭核对。`N` 只取跟踪集合大小，跳过压测器的逐源循环；**游戏自身仍照常提取并渲染所有效果**。三种模式均检查外壳提交、连线非空、移动数和窗口尺寸。未执行的校验在帧日志里写零，不是通过的证明。
- [audit.cjs](../../test/src/perf/audit.cjs) 复核窗口顺序、帧时钟及场景，输出 `test/build/perf/audit.csv`。`verify_ms` 是压测器检查耗时，`extract_ms` 和 `submit_ms` 分别是世界渲染状态提取事件、自定义几何提交事件的监听器区间，均为每帧平均墙钟耗时。`submit_ms` 包含准备与上传命令，不代表 GPU 绘制时间或引擎后续执行的几何回调。窗口按帧开始时间划分；汇总 FPS 用总帧数除以总秒数。
- `audit` 故意跳过部分诊断，不能用 `perfReport` 替代正式六轮。反之也不能把 `acceptance` 送给 `audit.cjs`。

### 分段诊断

仅在 `:test:runPerfClient` 加 `'-Pperf.trace=true'` 时，加载 [perf 专用 Mixin](../../test/src/perf/resources/anvilpowertrace.mixins.json)。普通游戏、GameTest、独立库和发行 JAR 不注入计时器。计时包含插桩成本，**不要与关闭插桩的成绩拼接**。

```powershell
./gradlew.bat :test:runPerfClient '-Pperf.trace=true'
node test/src/perf/trace.cjs test/build/perf/run
# 先归档上次结果，再跑区块往返。可加 '-Pperf.control=true' 跳过接线。
./gradlew.bat :test:runPerfClient '-Pperf.suite=chunks' '-Pperf.layers=2' '-Pperf.trace=true'
node test/src/perf/trace.cjs test/build/perf/run chunks
```

[PerfTrace](../../test/src/perf/java/dev/anvilcraft/powertest/PerfTrace.java) 写出 `run/trace.csv`（纳秒及调用次数）。新计时区间可在隔离客户端初始化时通过 `PerfTrace.register("my_phase")` 注册，保存返回对象并在服务端线程调用 `time` 或配对的 `begin` / `end`。名称用小写字母开头，只含小写字母、数字和下划线。打开 CSV 时按注册顺序冻结列，重复或迟到的注册会报错。[trace.cjs](../../test/src/perf/trace.cjs) 先对齐 `ticks.csv` 或 `chunks.csv`，再从每场选择建场、拔插、存档及峰值所在区间，输出 `test/build/perf/trace-report.csv`（毫秒）。`reason` 标记选中原因。同一行的各列来自同一区间，不能用不同区间的最大值来拼接长刻。

- `interval` 是相邻两次服务端 Post 采样间隔，包括空闲、刻间任务和上一次 Post 驱动的操作。`tick` 是游戏对本刻的计时。`setup` / `attach` / `detach` 由上一次 Post 发起；区块测试的手动保存同理。自动存档则在游戏刻内。
- `host` 包含宿主创建和端口暂存；`blocks` 包含上一场的清理，`drones` 是生成移动实体。`commit` 是图结算（含 `rebuild`），`dispatch` 是批次通知（含 `view`）。`view` 计 `RangeSource.publish` 调用，不代表实际发包数量。常规报告里的 `commit_ms` 是建场总时间减去宿主时间，**包含通知**。
- `level` 包含 `cache`、`manager`、`tracking`；`broadcast` 计区块变更广播。`connection` 包含 `player`。`wait` 是主线程同步获取区块时的 `managedBlock` 区间，可包含其他任务，不是纯磁盘 IO。`save` 包含玩家、区块、实体和元数据，`file` 是元数据写入 `level.dat` 路径的时间（含压缩和替换文件）。嵌套计时不可累加。

- 第八阶段起，`trace.cjs` 保留所有帧、刻或 Post 间隔达到 100 ms 的 `stall` 区间。`frame_extract_ms`、`frame_submit_ms`、`frame_tracked` 对应同一段内最长帧，`tracked` 则是服务端采样时最近一帧的值。`uptime_ms` 和 `frame_uptime_ms` 分别是 Post 和最长帧结束时的 JVM 运行时间；`post_pause_ms`、`frame_pause_ms` 从同次 `perf-jvm.log` 估算与安全点的重合时间（毫秒精度），不是归因，无日志则留空。
- `players` 可细分为 `player_data`、`stats`、`advancements`。`between` 为引擎等待下一刻并处理任务的时间，`park` 计等待任务，`slice` 包含一批世界操作及提交，不含计划生成。后面三个计时从第八阶段的 Shenandoah 对照开始记录。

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
- `chunks` 默认 `-Pperf.travel=direct` 保留同步传送；`'-Pperf.travel=prepared'` 使用测试宿主的 3×3 就绪检查和巡检卸载预算。`PERF TRAVEL` 的 `elapsed` 是等待刻数，`total` 是请求至传送返回的总毫秒数，`teleport` 是其中传送调用耗时。`post_ns` 是相邻采样间隔（含刻间任务），`trace=true` 时另在同步取块等待 ≥ 10 ms 后输出 `PERF WAIT` 调用栈。用 `node test/src/perf/trace.cjs test/build/perf/run chunks` 提取分段峰值。
- 可加 `'-Pperf.latency=g1'` 在本机六核配置下对照测试：初始堆 2,304 MiB，G1 区域 4 MiB，目标停顿 15 ms，游戏后台线程上限 2。仅影响指定的 `runClient` 或 `runPerfClient`，不改默认参数。这不是硬实时保证。
- `custom` 可配置 `width/depth/layers/pitch/moving/seconds`。`display=full|shell|links|off` 分别代表完整显示、仅外壳、仅连线、关闭电网显示。还可以传 `radius`、`amplitude`、`seed`。场景必须能放下足量受跟踪的运动实体，且能组成单网；超出视野或拆成多网时按无效测试处理。

比较时应同时注明总数、层数、间距、半径、移动数量、相机和显示模式。独立库的批次耗时不是游戏的 MSPT；渲染循环的 FPS 也不是显示器刷新率。
