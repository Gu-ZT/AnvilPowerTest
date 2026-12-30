package dev.anvilcraft.powertest;

import dev.anvilcraft.lib.v2.registrum.Registrum;
import dev.anvilcraft.lib.v2.registrum.util.entry.BlockEntityEntry;
import dev.anvilcraft.lib.v2.registrum.util.entry.BlockEntry;
import dev.anvilcraft.lib.v2.registrum.util.entry.EntityEntry;
import dev.anvilcraft.lib.v2.registrum.util.entry.data.AttachmentEntry;
import dev.anvilcraft.power.PowerNetwork;
import dev.anvilcraft.powertest.client.PowerDroneRenderer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

/// 电网测试模组入口，负责注册设备方块、移动实体、附件与 GameTest。
@Mod(AnvilPowerTest.ID)
public final class AnvilPowerTest {
    /// 测试模组标识。
    public static final String ID = "anvilpowertest";
    // 测试运行器可单独计量真实区块生命周期中的同步接入和断开；普通游戏直接执行。
    static BiConsumer<Integer, Runnable> wiring = (count, operation) -> operation.run();
    static final AtomicLong SOURCE_IDS = new AtomicLong();
    private static final Registrum REGISTRUM = Registrum.create(ID).defaultCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS);
    /// 旋转发电机方块注册项。
    public static final BlockEntry<DeviceBlock> GENERATOR = device("generator");
    /// 球形中继器方块注册项。
    public static final BlockEntry<DeviceBlock> RELAY = device("relay");
    /// 连线中继器方块注册项。
    public static final BlockEntry<DeviceBlock> LINK_RELAY = device("link_relay");
    /// 可切换局部供电的输电塔方块注册项。
    public static final BlockEntry<DeviceBlock> TRANSMITTER = device("transmitter");
    /// 仅提供供电范围的配电站方块注册项。
    public static final BlockEntry<DeviceBlock> DISTRIBUTOR = device("distributor");
    /// 负载灯方块注册项。
    public static final BlockEntry<DeviceBlock> LAMP = device("lamp");
    static final BlockEntityEntry<DeviceBlockEntity> DEVICE = REGISTRUM.blockEntity("device", DeviceBlockEntity::new)
        .validBlocks(GENERATOR, RELAY, LINK_RELAY, TRANSMITTER, DISTRIBUTOR, LAMP).register();
    static final EntityEntry<PowerDrone> DRONE = drone("drone");
    static final EntityEntry<PowerDrone> RELAY_DRONE = drone("relay_drone");
    static final EntityEntry<PowerDrone> LINK_RELAY_DRONE = drone("link_relay_drone");

    // 附件都不写入存档：巡检请求与起始刻、服务端拓扑、跟踪者收到的显示数据、当前客户端世界内的范围源。
    static final AttachmentEntry<Optional<SurveyCommand>> SURVEY_REQUEST = REGISTRUM
        .<Optional<SurveyCommand>>attachment("survey_request", Optional::empty).register();
    static final AttachmentEntry<Integer> SURVEY_START = REGISTRUM.attachment("survey_start", () -> 0).register();
    static final AttachmentEntry<PowerNetwork> NETWORK = REGISTRUM.attachment("network", PowerNetwork::new).register();
    static final AttachmentEntry<GridAttachment> GRID_VIEW = REGISTRUM
        .attachment("grid_view", () -> new GridAttachment(GridView.EMPTY))
        .sync(GridAttachment.STREAM_CODEC).register();
    /// 当前客户端世界内已跟踪的范围显示源集合附件。
    public static final AttachmentEntry<Set<RangeSource>> SOURCES = REGISTRUM.<Set<RangeSource>>attachment(
        "range_sources", () -> new LinkedHashSet<>()).register();

    /// 注册移动设备投放器、巡检区块票与 GameTest。
    ///
    /// @param bus 模组事件总线
    public AnvilPowerTest(IEventBus bus) {
        REGISTRUM.item("drone_launcher", props -> new DroneLauncher(props, DRONE)).register();
        REGISTRUM.item("relay_drone_launcher", props -> new DroneLauncher(props, RELAY_DRONE)).register();
        REGISTRUM.item("link_relay_drone_launcher", props -> new DroneLauncher(props, LINK_RELAY_DRONE)).register();
        REGISTRUM.simple("survey", Registries.TICKET_TYPE, () -> SurveyDestination.SURVEY);
        PowerGameTests.register(REGISTRUM, bus);
    }

    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    private static BlockEntry<DeviceBlock> device(String name) {
        return REGISTRUM.block(name, DeviceBlock::new).simpleItem().register();
    }

    private static EntityEntry<PowerDrone> drone(String name) {
        return REGISTRUM.entity(name, PowerDrone::new, MobCategory.MISC)
            .properties(builder -> builder.sized(0.6f, 0.6f).clientTrackingRange(8).updateInterval(1).noLootTable())
            .renderer(() -> PowerDroneRenderer::new).register();
    }
}
