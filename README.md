# AnvilPowerTest

AnvilPowerTest **0.2.0** 是面向 **Minecraft 26.4.1** 的电网实验项目。`power` 是电网库，只维护端口、拓扑、瞬时功率和范围渲染；`test` 是可独立启动的测试模组。方块与实体都持有 [PowerPort](power/src/main/java/dev/anvilcraft/power/PowerPort.java)，自行决定何时移动、改变功率和执行工作。

## 构建环境

| 组件 | 本仓库使用的版本 |
| --- | --- |
| Minecraft / NeoForge | `26.4.1` / `26.4.1.3-beta` |
| AnvilLib（`neoforge-26.4`） | `2.0.1+snapshot.764` |
| JDK | `25` |
| Gradle Wrapper / ModDevGradle | `9.7.1` / `2.0.151` |

项目和 Java 版本见 [build.gradle](build.gradle)，NeoForge 和 AnvilLib 版本见 [gradle.properties](gradle.properties)。测试模组的依赖与运行目录见 [test/build.gradle](test/build.gradle)。

## 运行与观察

将 `JAVA_HOME` 指向 JDK 25，在仓库根目录执行 `./gradlew.bat :test:runClient`（Linux/macOS 用 `./gradlew :test:runClient`）。客户端使用 `test/run-26.4.1/`，不会打开旧版 `test/run/` 下的存档。

内存充足时可选 `./gradlew.bat :test:runClient '-Pperf.latency=g1-fixed'`，启动时预先分配并触碰 3,200 MiB 的堆。此选项不改变存档行为。压测与普通游戏分离，连续窗口的验收命令、自动存档前等待和区块往返诊断见[性能报告索引](docs/perf/README.md)。`perf.reserve`、`perf.preciseWait` 和 `perf.snapshot` 默认关闭；后两者仅用于隔离压测，快照只限可丢弃的测试世界。

需要远距离查看电网时，可在旁观模式使用 `/power_survey 1200 272 0`（与 `/tp` 相同的命令权限，限自身和当前维度）。[巡检命令](test/src/main/java/dev/anvilcraft/powertest/SurveyCommand.java) 在目标及相邻区块就绪后才传送；等待期间仍可操作，重复请求替换目的地，离开旁观模式或等待 100 刻后取消。不修改原版 `/tp`。

在允许命令的创造模式世界里，任选一种方式开始：

- `/function anvilpowertest:kit`：领取九种测试物品，含 16 个连线中继器，也可从红石物品栏中获取。
- `/function anvilpowertest:demo`：领取物品，并在玩家南侧（+Z）布置球盒相交的发电机、中继和灯，投放两种移动设备。建议在超平坦世界面朝南执行。方块使用 `keep` 不覆盖已有方块；重复执行会额外投放实体。
- `/function anvilpowertest:supply`：在南侧布置发电机、输电塔、配电站和两盏灯。默认只有配电站旁的灯亮，读表为发电 8、有效需求 6。潜行空手右击输电塔，局部供电覆盖另一盏灯，需求变为 12，两灯因过载熄灭。拆掉配电站，塔旁的灯立即亮起。再次关闭局部供电，需求降至 0。
- `/function anvilpowertest:links`：在另一片空地上执行，在玩家南侧布置间距 4 格的 3 × 3 连线中继网格，在东侧投放一个来回移动的连线中继。建议站在地面执行，再飞到上方俯视。重复执行不会覆盖已有方块，但会再投放一个实体。

| 设备 | 范围与功率 | 操作 |
| --- | --- | --- |
| 旋转发电机 | 有向盒，完整尺寸 9 × 3 × 3，发电 8 | 空手右击在 X 轴、水平 45°、Z 轴、斜向上四种姿态间循环。潜行空手右击开关输出，关闭时仍可中继 |
| 球形中继器 | 球，半径 3，功率 0 | 空手右击查看电网编号、元件数、发电、用电和余量 |
| 连线中继器 | 球，半径 3，功率 0 | 金色对角线图案。操作同球形中继器，额外参与同网三角化连线 |
| 输电塔 | 传电半径 6，默认不供电 | 潜行空手右击切换半径 2 的局部供电。半径 6 的传电范围始终参与并网 |
| 配电站 | 供电半径 3，不传电 | 用方块碰撞体积接入传电范围，只给本网供电，不桥接相邻电网 |
| 负载灯 | 方块自身，需求 6 | 空手右击读表。正常供电时亮起，每累计工作 20 个游戏刻发出电火花 |
| 移动电源投放器 | 发电机外观的球形实体，半径 2.5，发电 8 | 右击地面投放；沿 X 轴在两侧各 4 格内往返。空手右击实体暂停或继续，潜行空手右击移除 |
| 移动中继投放器 | 中继器外观的球形实体，半径 2.5，发电与用电均为 0 | 操作和运动轨迹同移动电源，同时传电和供电，需要外部发电才能点灯 |
| 移动连线中继投放器 | 连线中继器外观的球形实体，半径 2.5，功率 0 | 操作同移动中继，连线端点随实体移动，离开重叠范围后断线 |

以下距离都按方块中心计算。各组实验分开摆放，避免另一个电源改变结果。

1. **旋转与过载**：在发电机东侧第 4 格放一盏灯。灯应亮起，余量为 2。空手右击发电机一次，灯应熄灭。转回 X 轴后，在西侧第 4 格再放一盏灯。总需求变成 12，超过发电量 8，两盏灯熄灭，流动条纹变红。拆掉一盏，另一盏立即亮起，条纹恢复电网色。整个过载和恢复过程中，边框、交线和半透明底色都应保持原色。
2. **球盒相交**：在默认朝向的发电机东侧第 6 格放中继器，东侧第 9 格放灯。中继器中心在发电机盒外，两者的范围仍有重叠，灯应亮起。观察同色外壳、交线和流动条纹；拆掉中继器后灯应熄灭。
3. **区分移动电源与移动中继**：单独放一盏灯，在旁边同高度的空格投放移动电源，观察灯随球面进出而亮灭。移除电源，改投任一种移动中继，灯应保持熄灭。暂停实体后条纹仍然流动。
4. **移动桥接**：在默认发电机东侧第 8 格放灯，第 6 格同高度投放移动中继。它同时接触发电机和灯时灯亮；向任意一边移出桥接位置后灯灭。右击查看读数，接通时总发电为 8（不含重复计数）。
5. **固定对角线**：`links` 场景中，九个固定中继之间有 12 条横纵边和 4 条同向对角线。移动中继靠近时多出两条连线，离开时消失。另摆一个边长 5 格的正方形，四条边相连，但对角线长约 7.07 格，大于两个半径之和 6，故不画对角线。

执行 `./gradlew.bat build` 后，按用途选择产物：

- **进入游戏测试**：只需将 `test/build/libs/anvil-power-test-0.2.0.jar` 放入对应 NeoForge 实例的 `mods/`。它已打包电网库、条纹资源和所需的 AnvilLib 模块。
- **在其他模组中接入电网**：`power/build/libs/anvil-power-0.2.0.jar` 是库，不注册测试设备，不能单独作为测试模组使用。

## 电网设计

### 1. 端口身份与世界位置

旧版 `IPowerComponent` 用 `BlockPos` 表达固定元件，`DynamicPowerComponent` 单独接入动态负载，客户端还按方块坐标索引。这里把端口身份、范围和宿主生命周期分开。端口编号在一次接入期间稳定；位置取 `port.ranges().body().center()` 的 `Vec3`，允许同位置多个端口。方块传入 `Vec3.atCenterOf(pos)`，实体传入自身包围盒中心。

每个 `ServerLevel` 通过不持久化的 NeoForge 附件持有一个 [PowerNetwork](power/src/main/java/dev/anvilcraft/power/PowerNetwork.java)。宿主在加载时接入，卸载、移除或换维度时 `close()`，重新加载时从自身存档创建新端口。端口编号和电网编号都不作为存档键。`network.at(point)` 查询传电范围，`network.supplyAt(point)` 查询供电范围。两者都包含边界，能同时命中多个独立电网。

[PowerRanges](power/src/main/java/dev/anvilcraft/power/PowerRanges.java) 分别声明设备碰撞体积、传电范围和供电范围。后两项可各自传入 `null` 表示缺少该能力，也可以采用不同的形状、尺寸、朝向和偏移。`moveTo` 按碰撞体积中心整体平移。直接传单个 `PowerRange` 给 `connect` 或 `update` 表示三个体积共用这个范围。

```java
var body = OrientedBox.cube(center, 0.5);
var ranges = new PowerRanges(body, new Sphere(center, 32), new Sphere(center, 8));
PowerPort port = network.connect(ranges, new Power(8, 2),
    (source, before, after) -> updateIndicator(source.powered()));
port.moveTo(nextCenter);
port.setPower(new Power(4, 2));
port.update(new PowerRanges(body.at(nextCenter), new Sphere(nextCenter, 32), null), Power.IDLE);
port.close();
```

上例中的 `network` 由宿主世界持有，`updateIndicator` 是宿主的状态显示逻辑。[PowerNetworkListener](power/src/main/java/dev/anvilcraft/power/PowerNetworkListener.java) 的首次回调可能先于 `connect` 返回，回调应使用参数 `source`，不要读取尚未赋值的宿主字段。

只有传电范围互相重叠才会合并两个电网。无传电能力的设备按碰撞体积接入一个电网；同时接触多个传电端口时选择编号最小的端口。配电站通过传电范围取电，不能串接其他配电站来扩大传电范围。独立的发电兼供电设备能建立自己的供电区域。普通发电和用电端口没有接触传电范围时，也能通过碰撞体积接入覆盖它的供电区域，多个供电端口重叠时同样选编号最小的端口。

### 2. 旋转盒

[OrientedBox](power/src/main/java/dev/anvilcraft/power/OrientedBox.java) 保存中心、三个局部半边长和归一化的四元数副本。`Quaternionf`、`Quaterniond` 均可传入，旋转从局部坐标指向世界坐标。迁移旧的立方体范围 `r` 时用 `OrientedBox.cube(Vec3.atCenterOf(pos), r + 0.5)`，保持原有的 `2r + 1` 边长。盒盒精确相交使用分离轴定理（SAT），检查双方六个面法向和九个棱叉积方向。

### 3. 球与空间索引

[Sphere](power/src/main/java/dev/anvilcraft/power/Sphere.java) 直接按半径建模。球球比较球心距离与半径和；球盒把球心投影到盒的三个局部轴，比较到最近点的距离与球半径。沿用旧 `PowerGrid.connect` 的范围重叠语义：内部重叠才连通，只贴面、贴边或相切不导电。点查询包含边界。

[RangeIndex](power/src/main/java/dev/anvilcraft/power/RangeIndex.java) 按范围最大轴向尺寸选择网格层（向上取 2 的幂，最小边长 4），每个端口只在中心所在的桶中保存一次。查询按各层的半格宽度扩张，跨度过大时只扫描已分配的桶。[RangeBucket](power/src/main/java/dev/anvilcraft/power/RangeBucket.java) 连续存放球心和半径，同桶内移动、缩放和换形都会刷新对应槽位。未命中的球不需要再读取端口对象；涉及旋转盒时仍调用精确形状检测。

构建大型批次时，如果旧索引已经清空且本批有至少 64 个存活端口，先按提交顺序保存与前驱的相交边，统计最终度数，再分配反向槽位。相同尺度的球网还会按单元缓存相邻非空桶；混合形状仍用跨层精确相交检测。当每个非首端口都触及某个前驱时，整个批次必然连通，可以直接汇总快照。不能这样证明时仍按分量搜索。局部接入旧网不重新分配旧端口的槽位。纯追加批次中，如果每个新端口在插入当时都已接到某个旧端口或同批前驱，且只碰到一个旧网，则沿前驱必能回到这个网。此时直接汇总本批功率、追加成员并通知，无需重扫旧图。孤立前缀、跨网桥接或同时移动、删除已有端口时不走这条追加路径。

双向邻接表记录反向槽位，删边时用尾元素填补空位，不再扫描对端整张表。移动后只替换变化的邻接边，并在添加新边时判定是否需要并网，不再为此重扫全部邻居。合网保留较大的成员集合；删边存在公共邻居时，可以直接证明两端仍连通。无法证明时在受影响分量内进行广度优先搜索，不能把“没找到两跳路径”当成断网。空间索引不改变相切、桥接或拆网语义。

密集球网的单端口平移也可直接计算邻居差集。当原邻居至少 32 个、半径不变且位移不超过 1 格时，查询能同时包住新旧范围的最小轴对齐包围盒，逐项比较两个位置下的精确相交结果。至多 8 条边发生变化时，先全部增删，再在最终图上验证替代路径；超过 8 条就丢弃这份差集，按完整邻居列表处理。只减少中间写入，不推迟本次功率结算或事件。

#### 注册新的范围

实现不可变的 [PowerRange](power/src/main/java/dev/anvilcraft/power/PowerRange.java)，不必添加枚举或修改内置形状。`center()` 是范围内部的连线端点，不必是几何中心。对偏心形状，索引根据端点到外包盒最远一侧的距离选层。下面以[偏心中继](power/src/test/java/dev/anvilcraft/power/extension/SideRelay.java)为例，`body()` 返回与其等价的旋转盒：

```java
// 通用初始化：在两端各注册一次，反向调用自动交换参数。
RangeIntersections.register(SideRelay.class, Sphere.class, (relay, ball) -> relay.body().intersects(ball));
RangeIntersections.register(SideRelay.class, OrientedBox.class, (relay, box) -> relay.body().intersects(box));
RangeIntersections.register(SideRelay.class, SideRelay.class, (a, b) -> a.body().intersects(b.body()));

// 仅客户端初始化：可复用内置网格，也可以自行提供闭合凸体的面片和边框。
RangeMesh.register(SideRelay.class, relay -> RangeMesh.of(relay.body()));
```

[相交规则](power/src/main/java/dev/anvilcraft/power/RangeIntersections.java)以实际类配对，须为纯函数，不能仅凭外包盒相交就判定导通。还需注册同一 `PowerNetwork` 中会共存的扩展类型之间的配对。重复注册会报错；缺失配对时在写入拓扑前拒绝接入或换形，批次按最终共存类型检查。示例测试类已自行注册通用规则，无需再注册一次。

[网格生成器](power/src/main/java/dev/anvilcraft/power/client/RangeMesh.java)只用于显示。含可见扩展形状的电网对**该网全部可见范围**使用 CPU 凸面片并集裁剪，避免与球盒之间留下内部面；其他仅含球盒的电网仍用 GPU 解析外壳。大量动态扩展形状应单独评估裁剪开销。连线仍使用精确范围判定，不依赖显示网格。

### 4. 实时功率与事件

所有写入在同一世界线程完成。发电与用电分别为非负整数，全网分别用 `long` 汇总。`GridState` 记录网号、成员数、总发电、有效需求和分层显示标志。网号取最小的传电端口编号，独立供电区使用供电设备的编号。孤立端口保留自身快照。`working()` 只表示有成员且发电不小于有效需求，负载工作时应读取 `port.powered()`。

- `port.connected()` 表示已建立或接入电网。孤立的普通负载和纯发电机尚未入网。
- `port.covered()` 表示碰撞体积与本网至少一个供电范围有正体积重叠，允许自身覆盖。重叠的多个供电范围只计算一次需求。仅处于传电范围的负载保留网号和原始申报，需求不计入全网合计。发电部分单独计入全网。
- `port.powered()` 同时要求供电覆盖、有发电且功率充足。过载时所有受覆盖的负载继续申报需求，避免反复通断。

- 纯功率变更按差额更新总数，无需重新检测碰撞。范围和功率同时变化时用 `update` 一次提交，避免中间状态触发误报。
- 拆并网先更新所有受影响端口的快照，再依次通知快照有变化的端口。通知含前后快照，覆盖接入、断开、功率变化及过载恢复。回调内的写入立即生效，衍生通知按顺序排队；回调应避免自激式反复修改需求。
- [负载灯](test/src/main/java/dev/anvilcraft/powertest/DeviceBlockEntity.java)在自己的方块实体刻累计工作时间；[移动电源与移动中继](test/src/main/java/dev/anvilcraft/powertest/PowerDrone.java)在实体刻移动，位置改变时上报端口。网络没有 `gridTick`、定期扫描或统一扣能。

完整监听器接收每一次快照变化。只关心颜色与亮灭的设备可以用 `PowerNetworkListener.display(listener)`，在网号、过载状态、有无发电、分层标志、自身入网或受电覆盖状态变化时收到回调。即使移动配电站让两台相同功率的负载交换受电状态、全网快照值相等，两个端口也都会收到通知。读表仍然直接取最新的 `port.state()`。

宿主若明确知道一组装卸或移动属于同一个操作，可在同一世界线程使用 [PowerBatch](power/src/main/java/dev/anvilcraft/power/PowerBatch.java)：

```java
network.batch(batch -> {
    batch.moveTo(relay, nextCenter);
    batch.setPower(generator, new Power(8, 0));
    batch.disconnect(retired);
});
```

写入回调内的读取仍见旧快照；对同一网络直接使用端口写方法也会加入本次事务。正常返回后按最终形状结算受影响的分量，纯功率批次只合并差额。同网少量断线逐个验证后立即解绑；[成批卸载](docs/perf/2026-12-23-phase9/README.md)则直接丢弃一起离网的两端之间的边，只修正幸存端口的反向槽位，最后在剩余图上验证连通。无法证明时按剩余图重建，避免两个即将移除的桥互相作证。每个变更端口至多通知一次，通知时其他端口也已结算。写入回调抛异常会丢弃未发布的电网写入，不回滚世界方块或宿主的其他副作用。禁止嵌套或保存写入器供稍后使用；普通单端口写入仍然同步生效。

测试模组的 [DeviceUnloads](test/src/main/java/dev/anvilcraft/powertest/DeviceUnloads.java) 在引擎同步降级区块或清空卸载队列时按网络收集断线请求，在该次调用返回前提交。区块先停止跟踪实体、再写入存储；如果同一实体在移除前恢复跟踪，立即恢复接线。`updateChunkFutures`、`processUnloads` 与 `startTracking` 的 Mixin 仅在 `test` 包中；移植到其他游戏版本时要复核方法签名和回调顺序。手动拆除、普通移动和功率变化不等卸载队列。`power` 库本身不注入游戏方法。

### 5. 同网渲染与同步

- [AnvilPowerTest](test/src/main/java/dev/anvilcraft/powertest/AnvilPowerTest.java) 用 AnvilLib Registrum 注册方块、物品、方块实体、三种移动实体、渲染器、测试函数和附件。[RangeSource](test/src/main/java/dev/anvilcraft/powertest/RangeSource.java) 通过 Registrum 同步附件发送 [GridView](test/src/main/java/dev/anvilcraft/powertest/GridView.java)，包含电网编号、缺电标记、分层标志、输电塔局部供电开关、设备亮灭与朝向，使用 AnvilLib Network 的 `BoolAndInt` 编码后两项。首次跟踪和重新进区块也会收到当前状态。实体位置复用游戏原生追踪与插值，不逐帧传输整网。
- 每个显示源通过 [GridAttachment](test/src/main/java/dev/anvilcraft/powertest/GridAttachment.java) 独占一个非持久化附件。替换其中的不可变快照后请求同步，不为纯网号和缺电颜色变化标记区块待存盘。方块实体首次创建附件依赖本版的延迟区块广播；移动实体首次直接发送完整值。传送或调整视距时，[客户端缓存钩子](test/src/main/java/dev/anvilcraft/powertest/mixin/ClientChunkCacheMixin.java) 会从范围源集合中移除已经不在缓存窗口内的方块实体，不依赖逐个卸载通知，不主动加载区块。
- [GridMeter](test/src/main/java/dev/anvilcraft/powertest/GridMeter.java) 用 AnvilLib RPC 把服务端读数发给操作玩家。校验器只允许客户端接收显示调用；操作和结算仍由服务端执行。无发电、无负载的中继网可以连通，但不发光。
- [PowerRangeRenderEvents](test/src/main/java/dev/anvilcraft/powertest/client/PowerRangeRenderEvents.java) 在提取阶段按服务端电网编号分组，灯是负载而非可视范围源。客户端不通过可见设备重新猜拓扑。[PowerRangeRenderer](power/src/main/java/dev/anvilcraft/power/client/PowerRangeRenderer.java) 对编号做哈希并映射至 HSV 色相。拆网和合网后以新编号为准，颜色不作为存档标识。
- 只要本网存在纯传电端口，服务端就设置 `splitRanges`。客户端将传电范围和供电范围各自合并，分别剔除内部面和框线，保留各自交线。传电层使用较淡的底色与边框，供电层有运动条纹。重合表面只绘制供电层，中继连线只剖分一次。若所有传电端口均具备供电能力，即使两种半径不同，也只绘制实际供电范围。
- 供电底色不透明度约 13%，条纹中心约 35%。仅当全网发电小于用电时，条纹改为红色；底色、边框和交线始终使用电网色。缺电状态独立于设备亮灭，零发电、零负载的中继不会告警。仅过载状态改变时沿用外壳和条纹相位。
- 默认由 [RangePipeline](power/src/main/java/dev/anvilcraft/power/client/RangePipeline.java) 使用引擎透明通道绘制解析球面和四元数旋转盒，同时支持改进透明度（OIT）。每帧用当前范围重新拟合同网层次包围盒树。相邻球的根平面收紧光栅化代理和查询边界。每个代理先收集局部候选，普通球直接读取球心与半径，盒子与重合球通过叶节点地址保留基轴和相同表面的取舍顺序。候选超出预算或像素覆盖范围过大时查询完整树，不截断候选。每个像素求射线的进入与离开交点，剔除同网内部面，在外壳上绘制交线、边框与球面经纬线。
- 同网有至少 128 个可见范围时，[SurfaceCandidates](power/src/main/java/dev/anvilcraft/power/client/SurfaceCandidates.java) 用每个代理向外扩 1 格的边界跨帧缓存候选叶地址。只有所有新代理都在各自扩张盒内时才复用，且逐帧用当前边界和形状复核。镜头快速移动、成员数量改变、候选表溢出时按完整树查询。候选表只记相对下标和判定所需的边界，不保留世界、设备或上一帧的渲染缓冲。
- 原来的 [MeshUnion](power/src/main/java/dev/anvilcraft/power/client/MeshUnion.java) 凸面片裁剪路径保留为兼容与对照。需要它时向**游戏 JVM** 传 `-Danvilpower.cpuRenderer=true`，不是给 Gradle 守护进程传参。大规模动态电网不建议使用此模式。
- 表面按世界坐标投影 `u = 0.65 × (x + y + z) − (gameTime % 40 + partialTick) / 40`。整帧减去相机附近的整数纹理周期以保留远坐标精度。条纹穿过盒棱、球面与交线时相位一致，40 个游戏刻滚动一周。提交阶段由 [PowerRangeFrame](power/src/main/java/dev/anvilcraft/power/client/PowerRangeFrame.java) 读取提取好的几何和颜色，不再访问实体或世界。

### 6. 连线中继的三角化

[DelaunayTriangulator](power/src/main/java/dev/anvilcraft/power/DelaunayTriangulator.java) 延续铁砧工艺的增量 Delaunay 剖分思路，直接使用 `Vec3` 在空间中剖分，不再把高度压成水平偏移。共面点产生三角网，共线点只连接相邻点；重合的中心合并，避免零长度线段。

- **选点**：每个电网独立计算，只收集客户端正在跟踪的连线中继器和移动连线中继。先收集再做外壳的视锥剔除，避免转动镜头改变对角线。普通中继、电源与灯仍参与电网结算，但不会成为连线端点。
- **选边**：按世界坐标 X、Y、Z 的字典序插入。共圆或共球时由后插入的点重新剖分，因此轴对齐矩形从较小坐标角连至较大坐标角，立方格的体对角线从 `(-X,-Y,-Z)` 连到 `(+X,+Y,+Z)`。非平局时仍按几何关系选边。
- **显示**：剖分后逐边调用 `PowerRange.intersects`，只保留两端范围内部重叠的边。即使通过第三个设备间接通电，两端相切或分离也不画线。中心连线与外壳边框使用电网色，缺电时仍然只有条纹变红。默认解析路径按帧保存[扁平端点对](power/src/main/java/dev/anvilcraft/power/client/ProjectedLinks.java)，直接读取坐标提交顶点，只有按列表访问时才构造 [LineSegment](power/src/main/java/dev/anvilcraft/power/LineSegment.java)。连线不反过来决定电网是否接通。

共面点先投到正交基并使用二维扫描线；空间点沿共享面搜索四面体空腔，按本次插入的顶点序号配对新面。只有在缝合完成后才复用被移除的单元；复用范围限于单次剖分。默认解析渲染路径中，96 个及以下端点同步计算，较大网络用一个有界后台队列，每网至多一个运行中的后台任务、每游戏刻至多提交一次。先提交剖分再构建外壳空间树，两者可以并行。树建好后再非阻塞地检查一次任务，已完成的结果可以用于当前帧。任务只接收冻结的 `RelayPoint` 数据，不读取世界。端点成员或顺序改变时丢弃旧结果，首份结果完成前不画旧线。移动期间允许候选拓扑略滞后，但端点位置和范围相交判定逐帧更新。切换世界或关闭显示时调用 `PowerRangeRenderer.clear()`。

## 迁回 AnvilCraft 时的边界

旧电网的对照代码来自 AnvilCraft 的 `releases/1.21/1.6` 分支（提交 `5fd5cdf01`），仅作为迁移参考，不是本项目的运行依赖。

先将发电机、负载和中继接到相同端口，再把旧 `gridTick()` 中的加工进度、充电器、胸甲和储能逻辑移回各自宿主。原 `PowerGrid.gridInterval()` 同时承担记账单位，迁移时必须明确能量换算。例如旧设备每 5 个游戏刻消耗 10 单位能量，改为逐刻执行时平均应消耗 2，非整除部分需要保留余数。瞬时功率更新和事件回调本身不增减库存能量。

实验没有直接移植旧储能调度、无限电力、多个充电器的剩余功率分配、全网 HUD 或旧同步包。多个储能设备不能各自把同一份余量全部记入库存；迁移时应先约定分配和预留规则，再由设备按自己的游戏刻记账。

## 客户端可见性与线程边界

客户端范围显示默认使用视锥剔除；实验压测可通过 `-Pperf.culling=off|frustum|links|occlusion` 做 A/B。`frustum` 和 `links` 均在候选连线超过 512 条时按整段筛选，不改变三角化端点。`occlusion` 额外检查近处实心方块层上的范围投影，默认不启用。复测及限制见[第十六阶段报告](docs/perf/2026-12-23-phase16/README.md)。大网连线剖分使用有界后台线程，[额外并行投影实验](docs/perf/2026-12-23-phase17/README.md)因双层网 P99 退化而未启用；服务端电网拓扑、功率结算和事件通知仍保持世界线程顺序，不用线程并行化伪造 TPS 收益。

密集连线近景的主要开销可能来自重叠的范围外壳。邻球不足时扩大搜索范围，分别投影球面的两个可见部分；当外包盒跨过相机平面时，只把无法约束的方向扩展到视口边缘。`./gradlew.bat :test:runPerfClient :test:perfVerifyNear -Pperf.suite=near` 在同一张网中分开测试连线和外壳，详见[近景报告与复测](docs/perf/2026-12-23-near/README.md)。

密集运动中继按球半径更新邻居缓存，优先查找球心一侧的裁剪候选。局部邻居表填满时扩大候选表，不按距离丢弃整个范围或限制连线总数。普通透明外壳只测试、不写入场景深度，防止近处外壳遮掉远网。详见[存档重放与远网回归](docs/perf/remote-range/README.md)。

开启原版视角摇晃时，解析管线从实际投影矩阵恢复射线原点和方向，命中后回到相机相对坐标处理深度、裁剪与条纹。可用 `./gradlew.bat :test:runPerfClient :test:perfVerifyBobbing -Pperf.suite=bobbing` 对比静止和固定步态的实机截图，追加 `-Pperf.oit=true` 验证改进透明度。详见[视角摇晃回归](docs/perf/2026-12-23-bobbing/README.md)。

## 许可证

本仓库使用 ARR（All Rights Reserved），详见 [LICENSE](LICENSE)。第三方依赖、资源和平台组件仍受其各自许可证约束。

## 性能

[性能报告与复测说明](docs/perf/README.md)收录 2,048 个元件（512 个运动）的单层与双层全效果测试、同场校验开销对照、区块装卸与自动存档分段计时、旋转盒与运动球混合的三通道 OIT 对照、原 15 组复测及万端口微基准。压测使用独立的 `:test:runPerfClient`、`:test:perfReport` 和 `:test:perfCore`，不会改动普通客户端存档。

批量摆放时，测试宿主的 [DevicePlacement](test/src/main/java/dev/anvilcraft/powertest/DevicePlacement.java) 可以把**还没放下**的方块与实体分配到后续游戏刻。每批结束即完成结算和通知，不跨刻保留事务；需要整批原子操作时仍使用 `PowerNetwork.batch`。详见[建场和最长停顿实测](docs/perf/2026-12-23-phase7/README.md)。

仅测试宿主提供[可选世界快照](docs/perf/2026-12-23-phase6/README.md)。默认仍使用原版保存；开启时静默非强制保存返回并不代表文件已写完，请只在可丢弃的世界试验。

## 验证

- `./gradlew.bat :power:javadoc`：从 `///` Markdown 文档生成库 API 参考，入口为 `power/build/docs/javadoc/index.html`。
- `./gradlew.bat build`：编译两个模块、运行库单元测试并打包。测试覆盖相交边界、随机移动对照、拆并网、回调重入、并集外壳与局部缓存、远坐标条纹、分层着色、乱序网格的对角线和连线端点移动。
- `./gradlew.bat :test:runClientTest --debug-jvm`：在 `test/build/client-test/run` 重放本地 `New World` 的副本；需要对应的压力存档和 [JDB 连接](docs/perf/remote-range/README.md)。独立测试代码不进发布包。
- `./gradlew.bat :test:runGameTestServer`：在独立测试世界验证独立配电、局部供电切换、未覆盖负载、旋转与开关、中继与过载、朝向恢复、显示快照隔离、移动电源进出范围，以及两类移动中继的零发电、桥接、连线、拆网和同刻恢复跟踪。
- `./gradlew.bat :test:runData :test:prepareClientRun`：加载数据环境、准备客户端资源与启动参数。实际显示效果需用 `:test:runClient` 进入世界观察。
