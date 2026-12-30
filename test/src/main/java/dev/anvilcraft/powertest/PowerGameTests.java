package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.registrum.Registrum;
import dev.anvilcraft.power.DelaunayTriangulator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/// 在真实服务端世界中验证方块加载、同刻通知和实体生命周期。
public final class PowerGameTests {
    private PowerGameTests() {
    }

    static void register(Registrum registrum, IEventBus bus) {
        Map<String, Consumer<GameTestHelper>> cases = Map.of(
            "survey_budget", PowerGameTests::surveyBudget,
            "rotate_and_switch", PowerGameTests::rotateAndSwitch,
            "supply_coverage", PowerGameTests::supplyCoverage,
            "overload_and_remove_relay", PowerGameTests::overloadAndRemoveRelay,
            "restore_orientation", PowerGameTests::restoreOrientationAfterReplacement,
            "drone_crosses_boundary", PowerGameTests::droneCrossesBoundary,
            "display_snapshot", PowerGameTests::displaySnapshot,
            "resume_tracking", PowerGameTests::resumeTracking,
            "mobile_relay", PowerGameTests::mobileRelay,
            "link_relays", PowerGameTests::linkRelays
        );
        cases.forEach((name, test) -> registrum.simple(name, Registries.TEST_FUNCTION, () -> test));
        bus.addListener((RegisterGameTestsEvent event) -> {
            var environment = event.registerEnvironment(AnvilPowerTest.id("power"));
            var data = new TestData<>(environment, AnvilPowerTest.id("empty"), 120, 0, true);
            cases.keySet().forEach(name -> {
                var id = AnvilPowerTest.id(name);
                var function = ResourceKey.create(Registries.TEST_FUNCTION, id);
                event.registerTest(id, new FunctionGameTestInstance(function, data));
            });
        });
    }

    /// 验证巡检区块预加载票与卸载限流预算规则。
    ///
    /// @param test GameTest 辅助上下文
    public static void surveyBudget(GameTestHelper test) {
        var target = new SurveyDestination(Vec3.atCenterOf(test.absolutePos(new BlockPos(4, 2, 4))));
        test.succeedWhen(() -> {
            test.assertTrue(target.prepare(test.getLevel()), "目标位置周围区块尚未就绪");
            var budget = SurveyBudget.wrap(test.getLevel(), () -> false);
            test.assertTrue(budget instanceof SurveyBudget && !budget.getAsBoolean(), "不能延长引擎给出的空闲时间");
            var survey = (SurveyBudget) budget;
            test.assertTrue(survey.minimum(0) == 0 && survey.minimum(10) == 10 && survey.minimum(2000) == 64
                && survey.minimum(6400) == 200, "巡检期间的强制卸载下限异常");
            test.assertTrue(!SurveyDestination.SURVEY.doesSimulate() && !SurveyDestination.SURVEY.persist()
                && SurveyDestination.SURVEY.hasTimeout(), "巡检票不得强制模拟或常驻存档");
        });
    }

    /// 验证旋转发电机开关切换与姿态旋转后的供电状态更新。
    ///
    /// @param test GameTest 辅助上下文
    public static void rotateAndSwitch(GameTestHelper test) {
        BlockPos source = new BlockPos(4, 2, 4);
        BlockPos lamp = source.east(4);
        test.setBlock(source, AnvilPowerTest.GENERATOR.get());
        test.setBlock(lamp, AnvilPowerTest.LAMP.get());
        test.runAfterDelay(3, () -> {
            DeviceBlockEntity generator = test.getBlockEntity(source, DeviceBlockEntity.class);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
            generator.adjustGenerator(true);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            generator.adjustGenerator(true);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
            generator.adjustGenerator(false);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            test.assertTrue(generator.grid().size() == 1, "旋转后负载仍连接到发电机");
            test.succeed();
        });
    }

    /// 验证输电塔切换局部供电和移除配电站时的负载、过载及分层显示状态。
    ///
    /// @param test GameTest 辅助上下文
    public static void supplyCoverage(GameTestHelper test) {
        BlockPos generator = new BlockPos(1, 2, 4);
        BlockPos tower = generator.east(6);
        BlockPos near = tower.south(2);
        BlockPos station = tower.east(4);
        BlockPos far = tower.east(5);
        test.setBlock(generator, AnvilPowerTest.GENERATOR.get());
        test.setBlock(tower, AnvilPowerTest.TRANSMITTER.get());
        test.setBlock(near, AnvilPowerTest.LAMP.get());
        test.setBlock(station, AnvilPowerTest.DISTRIBUTOR.get());
        test.setBlock(far, AnvilPowerTest.LAMP.get());
        test.runAfterDelay(3, () -> {
            final var wire = test.getBlockEntity(tower, DeviceBlockEntity.class);
            var load = test.getBlockEntity(near, DeviceBlockEntity.class);
            var source = test.getBlockEntity(generator, DeviceBlockEntity.class);
            test.assertTrue(load.grid().size() == 5 && load.grid().demand() == 6, "未覆盖的负载应当入网并排除需求：" + load.grid());
            test.assertTrue(source.view().splitRanges(), "纯传电塔应使全网显示两套范围");
            test.assertBlockProperty(near, BlockStateProperties.LIT, false);
            test.assertBlockProperty(far, BlockStateProperties.LIT, true);
            wire.toggleSupply();
            test.assertTrue(!source.view().splitRanges() && source.view().deficit(), "开启局部供电后应切换为单层并过载");
            test.assertTrue(load.grid().demand() == 12, "受覆盖的负载应保留全部需求");
            test.assertBlockProperty(near, BlockStateProperties.LIT, false);
            test.assertBlockProperty(far, BlockStateProperties.LIT, false);
            test.destroyBlock(station);
            test.assertBlockProperty(near, BlockStateProperties.LIT, true);
            test.assertBlockProperty(far, BlockStateProperties.LIT, false);
            wire.toggleSupply();
            test.assertTrue(source.view().splitRanges() && load.grid().demand() == 0, "关闭局部供电后应恢复传电层");
            test.assertBlockProperty(near, BlockStateProperties.LIT, false);
            test.succeed();
        });
    }

    /// 验证球形中继桥接、过载告警以及移除负载和中继后的恢复与拆网。
    ///
    /// @param test GameTest 辅助上下文
    public static void overloadAndRemoveRelay(GameTestHelper test) {
        BlockPos generator = new BlockPos(2, 2, 5);
        BlockPos relay = generator.east(6);
        BlockPos lamp = relay.east(3);
        BlockPos extra = relay.south(2);
        test.setBlock(generator, AnvilPowerTest.GENERATOR.get());
        test.setBlock(relay, AnvilPowerTest.RELAY.get());
        test.setBlock(lamp, AnvilPowerTest.LAMP.get());
        test.setBlock(extra, AnvilPowerTest.LAMP.get());
        test.runAfterDelay(3, () -> {
            DeviceBlockEntity load = test.getBlockEntity(lamp, DeviceBlockEntity.class);
            var source = test.getBlockEntity(generator, DeviceBlockEntity.class);
            var bridge = test.getBlockEntity(relay, DeviceBlockEntity.class);
            test.assertTrue(load.grid().size() == 4 && load.grid().balance() < 0, "球形中继应接通两个负载并触发过载");
            test.assertTrue(source.view().deficit() && bridge.view().deficit(), "过载时同网的盒面和球面都应显示红条纹");
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            test.destroyBlock(extra);
            test.assertTrue(!source.view().deficit() && !bridge.view().deficit(), "负载移除后应立即恢复电网色条纹");
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
            test.destroyBlock(relay);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            test.assertTrue(load.grid().size() == 1, "移除中继后电网未拆分");
            test.succeed();
        });
    }

    /// 验证方块实体重建加载 NBT 后正确恢复发电机朝向且不产生重复端口。
    ///
    /// @param test GameTest 辅助上下文
    public static void restoreOrientationAfterReplacement(GameTestHelper test) {
        BlockPos source = new BlockPos(4, 2, 4);
        BlockPos lamp = source.south(4);
        test.setBlock(source, AnvilPowerTest.GENERATOR.get());
        test.setBlock(lamp, AnvilPowerTest.LAMP.get());
        test.runAfterDelay(3, () -> {
            DeviceBlockEntity generator = test.getBlockEntity(source, DeviceBlockEntity.class);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            generator.adjustGenerator(false);
            generator.adjustGenerator(false);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
            var registries = test.getLevel().registryAccess();
            final var tag = generator.saveWithoutMetadata(registries);
            test.destroyBlock(source);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            test.setBlock(source, AnvilPowerTest.GENERATOR.get());
            DeviceBlockEntity replacement = test.getBlockEntity(source, DeviceBlockEntity.class);
            replacement.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));
            test.runAfterDelay(3, () -> {
                test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
                test.assertTrue(replacement.grid().size() == 2, "恢复朝向后存在重复端口");
                test.succeed();
            });
        });
    }

    /// 验证移动电源进出负载范围及移除后的实时供电通断。
    ///
    /// @param test GameTest 辅助上下文
    public static void droneCrossesBoundary(GameTestHelper test) {
        BlockPos lamp = new BlockPos(7, 2, 5);
        test.setBlock(lamp, AnvilPowerTest.LAMP.get());
        PowerDrone drone = test.spawn(AnvilPowerTest.DRONE.get(), lamp.above(2));
        test.runAtTickTime(4, () -> test.assertBlockProperty(lamp, BlockStateProperties.LIT, true));
        test.runAtTickTime(40, () -> test.assertBlockProperty(lamp, BlockStateProperties.LIT, false));
        test.runAtTickTime(80, () -> {
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
            var center = drone.position();
            drone.setPos(center.add(5, 0, 0));
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            drone.setPos(center);
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
            drone.discard();
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            test.succeed();
        });
    }

    /// 验证移动中继不独立发电，以及桥接、拆网和缺电告警状态切换。
    ///
    /// @param test GameTest 辅助上下文
    public static void mobileRelay(GameTestHelper test) {
        BlockPos source = new BlockPos(2, 2, 5);
        BlockPos lamp = source.east(8);
        test.setBlock(lamp, AnvilPowerTest.LAMP.get());
        var drone = test.spawn(AnvilPowerTest.RELAY_DRONE.get(), source.east(6));
        test.runAfterDelay(3, () -> {
            var load = test.getBlockEntity(lamp, DeviceBlockEntity.class);
            test.assertTrue(load.grid().size() == 2 && load.grid().generation() == 0, "移动中继不能独立供电");
            test.assertTrue(drone.view().deficit(), "移动中继连接无电负载时应显示红条纹");
            test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
            test.setBlock(source, AnvilPowerTest.GENERATOR.get());
            test.runAfterDelay(2, () -> {
                var generator = test.getBlockEntity(source, DeviceBlockEntity.class);
                var center = Vec3.atCenterOf(test.absolutePos(source.east(6)));
                drone.setPos(center);
                test.assertTrue(load.grid().size() == 3 && load.grid().generation() == 8, "移动中继未正确桥接");
                test.assertTrue(generator.view().gridId() == drone.view().gridId(), "合网后颜色标识不同");
                test.assertTrue(!drone.view().deficit(), "桥接供电后移动中继仍在告警");
                test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
                drone.setPos(center.add(3, 0, 0));
                test.assertTrue(generator.view().gridId() != drone.view().gridId(), "拆网后颜色标识未更新");
                test.assertTrue(drone.view().deficit() && !generator.view().deficit(), "拆网后只有连接负载的一侧应告警");
                test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
                drone.setPos(center.add(0, 4, 0));
                test.assertTrue(!drone.view().lit() && !drone.view().deficit(), "无发电且无负载的中继不应发光或告警");
                drone.setPos(center);
                test.assertBlockProperty(lamp, BlockStateProperties.LIT, true);
                drone.discard();
                test.assertBlockProperty(lamp, BlockStateProperties.LIT, false);
                test.succeed();
            });
        });
    }

    /// 验证同网方块各自持有独立显示附件且旧快照保持不可变。
    ///
    /// @param test GameTest 辅助上下文
    public static void displaySnapshot(GameTestHelper test) {
        var pos = new BlockPos(4, 2, 4);
        test.setBlock(pos, AnvilPowerTest.GENERATOR.get());
        test.setBlock(pos.east(2), AnvilPowerTest.RELAY.get());
        test.runAfterDelay(3, () -> {
            var generator = test.getBlockEntity(pos, DeviceBlockEntity.class);
            var relay = test.getBlockEntity(pos.east(2), DeviceBlockEntity.class);
            final var first = generator.view();
            var slot = generator.getData(AnvilPowerTest.GRID_VIEW);
            test.assertTrue(slot != relay.getData(AnvilPowerTest.GRID_VIEW), "同一电网的方块不能共享可变槽位");
            generator.adjustGenerator(false);
            generator.adjustGenerator(true);
            test.assertTrue(generator.getData(AnvilPowerTest.GRID_VIEW) == slot, "显示更新不应替换附件");
            test.assertTrue(first.orientation() == 0 && first.lit(), "先前读到的快照不能被后续操作修改");
            test.assertTrue(generator.view().orientation() == 1 && !generator.view().lit(), "朝向或关闭状态未同步");
            test.assertTrue(relay.view().orientation() == 0 && !relay.view().lit(), "同网中继只应同步供电状态");
            test.succeed();
        });
    }

    /// 验证移动实体离开追踪分区后断网，以及同刻返回时立即恢复接入。
    ///
    /// @param test GameTest 辅助上下文
    public static void resumeTracking(GameTestHelper test) {
        var pos = new BlockPos(4, 2, 4);
        test.setBlock(pos, AnvilPowerTest.RELAY.get());
        var drone = test.spawn(AnvilPowerTest.LINK_RELAY_DRONE.get(), pos.east(1));
        test.runAfterDelay(2, () -> {
            var relay = test.getBlockEntity(pos, DeviceBlockEntity.class);
            Vec3 start = drone.position();
            test.assertTrue(relay.grid().size() == 2, "移动中继未接入");
            // 实际穿过 HIDDEN 分区，再在同一刻返回，走实体管理器的 stopTracking / startTracking。
            drone.setPos(start.add(4096, 0, 0));
            test.assertTrue(relay.grid().size() == 1 && !drone.isRemoved(), "离开跟踪范围后应断网但保留实体");
            drone.setPos(start);
            test.assertTrue(relay.grid().size() == 2 && drone.isAddedToLevel(), "重新跟踪时必须立即恢复接线");
            drone.discard();
            test.assertTrue(relay.grid().size() == 1, "重新跟踪后移除实体不应留下重复端口");
            test.succeed();
        });
    }

    /// 验证连线中继器的桥接、范围重叠判定与移动拆网行为。
    ///
    /// @param test GameTest 辅助上下文
    public static void linkRelays(GameTestHelper test) {
        BlockPos fixed = new BlockPos(2, 2, 5);
        BlockPos bridge = fixed.east(4);
        test.setBlock(fixed, AnvilPowerTest.LINK_RELAY.get());
        test.setBlock(bridge, AnvilPowerTest.RELAY.get());
        var drone = test.spawn(AnvilPowerTest.LINK_RELAY_DRONE.get(), fixed.east(7));
        var initial = drone.position();
        test.runAfterDelay(3, () -> {
            var relay = test.getBlockEntity(fixed, DeviceBlockEntity.class);
            var plain = test.getBlockEntity(bridge, DeviceBlockEntity.class);
            test.assertTrue(relay.isLinkRelay() && drone.isLinkRelay() && !plain.isLinkRelay(), "连线与普通中继类型混淆");
            test.assertTrue(drone.getX() > initial.x, "移动连线中继没有运动");
            test.assertTrue(relay.grid().size() == 3 && relay.grid().generation() == 0 && relay.grid().demand() == 0,
                "连线中继只能桥接，不能发电或用电");
            var range = relay.displayRange(1);
            test.assertTrue(relay.view().gridId() == drone.view().gridId(), "普通中继应能桥接两个连线中继");
            test.assertTrue(DelaunayTriangulator.triangulate(List.of(range, drone.displayRange(1))).isEmpty(),
                "同网但范围不重叠的两个中继不应连线");
            Vec3 base = range.center().add(0, -drone.getBbHeight() / 2, 0);
            drone.setPos(base.add(5, 0, 0));
            test.assertTrue(DelaunayTriangulator.triangulate(List.of(range, drone.displayRange(1))).size() == 1,
                "移动连线中继进入重叠区后应出现一条线");
            drone.setPos(base.add(10, 0, 0));
            test.assertTrue(relay.view().gridId() != drone.view().gridId() && relay.grid().size() == 2, "移动中继离开后应拆网");
            drone.discard();
            test.succeed();
        });
    }
}
