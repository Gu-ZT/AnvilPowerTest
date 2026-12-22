# 第十二阶段：自动存档前预算与双向连续时钟

2026-12-23（测试机本地时间） · [第十一阶段](../2026-12-23-phase11/README.md) · [性能总览](../README.md) · [正式采样](acceptance.csv) · [连续覆盖](continuity.csv) · [自动存档对照](autosave.csv)

**第十二阶段的六轮严格连续验收通过。** 本阶段在单人、未对 LAN 开放的集成测试世界中增加了一个默认关闭的 `perf.reserve=true` 实验：当下一刻正好要触发自动存档时，最多从上一刻已经空闲的等待预算中借用 44 ms，仍保留至少 1 ms，仍执行原版的任务泵和等待逻辑，并在等待结束时恢复原定时钟。新增 `Pre` 时钟后，帧、刻、相邻 Post 和相邻 Pre 都纳入严格的 100 ms 卡顿门槛。

## 实施边界

- [自动存档预算](../../../test/src/main/java/dev/anvilcraft/powertest/AutosaveBudget.java)只在 `perf.reserve=true`、非专服、单人、未发布到局域网、恰有一个玩家、未暂停、未冻结、未冲刺且正常 20 TPS 时启用。它不改变自动存档计数、存档调用、NeoForge 事件、玩家文件或普通客户端默认行为。
- [服务器等待包装](../../../test/src/main/java/dev/anvilcraft/powertest/mixin/ServerSaveMixin.java)临时调整当前 `waitUntilNextTick()` 可见的两个绝对截止时间，最多提前 44 ms；`finally` 中恢复原值，避免累计漂移。这个方案会把等待从当前刻移到下一刻，因此不能只看当前 Post，必须同时检查 `Pre`。
- [连续记录器](../../../test/src/perf/java/dev/anvilcraft/powertest/Continuity.java)、[服务端采样](../../../test/src/perf/java/dev/anvilcraft/powertest/GameScale.java)和[严格校验器](../../../test/src/perf/continuity.cjs)新增 `pre_ns`、`pre_max_ms`、`peak_pre_tick` 和 `long_pres`。旧版三时钟文件仍可验证，但新旧 ticks/span 文件不能混用。
- `reserve` 与 `snapshot` 相互独立。快照仍只用于可丢弃的压测世界；写入使用原版同样的同步落盘标志，不能据此推断普通世界存档变为异步。

## 正式复测条件

六轮交替运行单层 `64 × 32 × 1` 和双层 `32 × 32 × 2`，每轮 2,048 个固定元件、512 个运动元件，间距 8、范围半径 32、全显示、普通透明、1280 × 720、渲染距离 22、模拟距离 20，连续 64 秒稳态采样。使用独立 C 盘临时世界、`g1-fixed`、分批建场、`snapshot=true` 和 `reserve=true`；没有同时运行其他 Gradle 或 CPU 密集任务，也没有最小化游戏窗口。

复现命令：

```powershell
./gradlew.bat :test:runPerfClient "-Pperf.storage=$env:TEMP" '-Pperf.latency=g1-fixed' '-Pperf.placement=staged' '-Pperf.snapshot=true' '-Pperf.reserve=true'
./gradlew.bat :test:perfVerify "-Pperf.storage=$env:TEMP"
```

第二行中的引号按 PowerShell 实际输入应为：

```powershell
./gradlew.bat :test:perfVerify "-Pperf.storage=$env:TEMP"
```

## 六轮结果

| 指标 | 结果 |
| --- | ---: |
| 稳态帧数 | 84261 |
| 连续覆盖帧数 | 94,005 |
| 连续覆盖服务器刻数 | 8,305 |
| 连续最大帧 | 54.6786 ms |
| 连续最大刻 | 78.1284 ms |
| 连续最大相邻 Post | 87.0803 ms |
| 连续最大相邻 Pre | 89.8807 ms |
| 严格 100 ms 失败 | 0 |
| 严格校验结果 | 通过 |

> 稳态帧数是六轮 `acceptance.csv` 的逐轮帧数之和；连续窗口还包含建造、热拔插、显示预热、截图、自动存档和刻间调度，不能用平均值或 P99 代替。

正式数据见 [acceptance.csv](acceptance.csv) 和 [continuity.csv](continuity.csv)。本阶段的校验器自测还覆盖了缺失 Pre 列、Pre 时钟倒退、Pre 超过 Post、峰值低估和单独出现的 100 ms Pre 间隔。

## 自动存档前后对照

| 版本 | 第 6,000 刻 tick | 第 6,000 刻 Post 间隔 | 下一刻 Pre 间隔 | 512 次移动 |
| --- | ---: | ---: | ---: | ---: |
| 第十一阶段 | 93.5950 ms | 137.5443 ms | 未记录 | 2.8879 ms |
| 第十二阶段 | 78.1284 ms | 81.6538 ms | 89.8807 ms | 2.9497 ms |

第十一阶段的自动存档 Post 间隔超过严格门槛；第十二阶段的六轮连续窗口未出现帧、刻、Post 或 Pre 达到 100 ms。第十二阶段这次第 6,000 刻的后台元数据快照写入日志为 `562` 字节、`139.5465 ms`，该 IO 不在服务器刻时中；文件关闭后 `level.dat` 与 `level.dat_old` 均可解压且含 `DataVersion`。自动存档四周的原始样本见 [autosave.csv](autosave.csv)。

## 不能过度解读的部分

- 这一实验只解决了已定位的“自动存档刻与上一刻空闲重叠”场景，不会让磁盘 IO 变快，也不处理手动保存、停服保存、专服、局域网开放世界或非 20 TPS 状态。
- 临时提前截止时间会将一部分等待移到下一刻，所以 `Pre` 和 `Post` 必须同时通过；默认配置仍关闭该实验。若产品要求每刻严格等间距，应保持 `reserve=false`。
- 之前区块离开 / 返回对照中仍有未归因的系统调度尖峰：单层返回曾记录 114.37 ms，双层原地曾记录 105.37 ms；它们不是自动存档窗口，也没有记录到电网接断线、存档或安全点重合。下一阶段继续针对这个场景，而不是把第十二阶段结果扩展到区块旅行。

## 验证

- `:power:javadoc`、`:test:compilePerfJava`、`:test:runGameTestServer`、`:test:prepareClientRun`、`:test:runData` 和 Checkstyle 通过。
- `node --test test/src/perf/continuity.test.cjs`：4 个校验器测试通过。
- `node test/src/perf/report.cjs <run> strict`：六轮完整覆盖通过。
- `node build/p12check.cjs`：本报告、索引、CSV 链接和列数检查通过。
