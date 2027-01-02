package dev.anvilcraft.power;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// 维度级电网蓄电能量池，为每张独立电网维护缓冲电量、充放电步进、合并与欠压停机状态。
///
/// 能量单位统一为功率刻（每刻瞬时功率的累积值），与 [GridState] 的瞬时发电和用电申报直接对齐。
public final class GridEnergyBank {
    /// 欠压停机后自动恢复供电所需的最低蓄电比例（5%）。
    public static final double DEFAULT_RECOVERY_RATIO = 0.05d;

    /// 持久化 MapCodec（供 NeoForge Attachment 使用）。
    public static final MapCodec<GridEnergyBank> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BankEntry.CODEC.listOf().fieldOf("entries").forGetter(GridEnergyBank::entries)
    ).apply(instance, GridEnergyBank::new));
    /// 持久化编解码器。
    public static final Codec<GridEnergyBank> CODEC = MAP_CODEC.codec();

    private final Map<Long, BankState> states = new HashMap<>();

    /// 创建空的蓄电能量池。
    public GridEnergyBank() {
    }

    private GridEnergyBank(List<BankEntry> saved) {
        for (BankEntry entry : saved) {
            this.states.put(entry.gridId(), new BankState(entry.capacity(), entry.stored(), entry.brownout()));
        }
    }

    /// 按瞬时发电与用电快照推进一个游戏刻，返回该电网更新后的蓄电与欠压快照。
    ///
    /// - 当有效发电大于等于需求时，净余量按容量上限充入蓄电池；存在发电且满足恢复阈值或需求为零时解除欠压。
    /// - 当有效发电小于需求时，优先扣除蓄电池余量维持供电；电量不足时触发欠压停机。
    ///
    /// @param gridId 电网编号
    /// @param state 当前电网瞬时状态
    /// @param extraBaseGeneration 额外基础发电功率，非正数按 `0` 处理
    /// @param totalCapacityTicks 该电网当前总蓄电容量，非正数按 `0` 处理
    /// @return 步进后的蓄电与供电快照
    public BankSnapshot step(long gridId, GridState state, long extraBaseGeneration, long totalCapacityTicks) {
        if (gridId == 0L || state.size() <= 0) {
            this.states.remove(gridId);
            return BankSnapshot.EMPTY;
        }
        long clampedCapacity = Math.max(0L, totalCapacityTicks);
        BankState bank = this.states.computeIfAbsent(gridId, ignored -> new BankState(clampedCapacity, 0L, false));
        bank.capacity = clampedCapacity;
        if (bank.stored > bank.capacity) {
            bank.stored = bank.capacity;
        }
        long effectiveGeneration = state.generation() + Math.max(0L, extraBaseGeneration);
        long demand = state.demand();
        long net = effectiveGeneration - demand;

        if (net >= 0L) {
            if (bank.capacity > 0L && net > 0L) {
                long headroom = bank.capacity - bank.stored;
                bank.stored += Math.min(headroom, net);
            }
            if (bank.brownout) {
                long recoveryThreshold = (long) Math.ceil(bank.capacity * DEFAULT_RECOVERY_RATIO);
                if (effectiveGeneration > 0L && (bank.capacity == 0L || bank.stored >= recoveryThreshold || demand == 0L)) {
                    bank.brownout = false;
                }
            }
        } else {
            long deficit = -net;
            if (!bank.brownout && bank.stored >= deficit) {
                bank.stored -= deficit;
            } else {
                bank.stored = 0L;
                bank.brownout = true;
            }
        }

        boolean powered = !bank.brownout && (effectiveGeneration > 0L || bank.stored > 0L);
        return new BankSnapshot(gridId, bank.capacity, bank.stored, effectiveGeneration, demand, bank.brownout, powered);
    }

    /// 合并两张电网的蓄电状态，将源电网容量与余量并入目标电网。
    ///
    /// @param sourceGridId 被合并的源电网编号
    /// @param targetGridId 合并后的目标电网编号
    public void mergeInto(long sourceGridId, long targetGridId) {
        if (sourceGridId == targetGridId || sourceGridId == 0L || targetGridId == 0L) {
            return;
        }
        BankState source = this.states.remove(sourceGridId);
        if (source == null) {
            return;
        }
        BankState target = this.states.computeIfAbsent(targetGridId, ignored -> new BankState(0L, 0L, false));
        target.capacity = Math.addExact(target.capacity, source.capacity);
        long sum = target.stored + Math.min(Long.MAX_VALUE - target.stored, source.stored);
        target.stored = Math.min(target.capacity, sum);
        target.brownout = target.brownout && source.brownout;
    }

    /// 清理不再存活的电网编号，避免内存持续增长。
    ///
    /// @param activeGridIds 当前活跃电网编号集合
    public void retainActive(Iterable<Long> activeGridIds) {
        Map<Long, BankState> retained = new HashMap<>();
        for (Long id : activeGridIds) {
            BankState existing = this.states.get(id);
            if (existing != null) {
                retained.put(id, existing);
            }
        }
        this.states.clear();
        this.states.putAll(retained);
    }

    /// 读取指定电网当前的蓄电与欠压快照；未知电网按无蓄电容量计算瞬时状态。
    ///
    /// @param gridId 电网编号
    /// @param state 当前电网瞬时状态
    /// @param extraBaseGeneration 额外基础发电功率
    /// @return 蓄电与供电快照
    public BankSnapshot snapshot(long gridId, GridState state, long extraBaseGeneration) {
        BankState bank = this.states.get(gridId);
        long effectiveGeneration = state.generation() + Math.max(0L, extraBaseGeneration);
        if (bank == null) {
            boolean powered = state.size() > 0 && effectiveGeneration > 0L && effectiveGeneration >= state.demand();
            return new BankSnapshot(gridId, 0L, 0L, effectiveGeneration, state.demand(), !powered && state.demand() > 0L, powered);
        }
        boolean powered = !bank.brownout && (effectiveGeneration > 0L || bank.stored > 0L);
        return new BankSnapshot(gridId, bank.capacity, bank.stored, effectiveGeneration, state.demand(), bank.brownout, powered);
    }

    /// 判断指定电网当前是否处于欠压停机状态。
    ///
    /// @param gridId 电网编号
    /// @return 欠压停机时返回 `true`
    public boolean isBrownout(long gridId) {
        BankState bank = this.states.get(gridId);
        return bank != null && bank.brownout;
    }

    /// 直接设置某张电网的容量与当前电量，供初始化或测试使用。
    ///
    /// @param gridId 电网编号
    /// @param capacityTicks 总容量
    /// @param storedTicks 当前电量
    public void setStored(long gridId, long capacityTicks, long storedTicks) {
        long clampedCapacity = Math.max(0L, capacityTicks);
        long clampedStored = Math.clamp(storedTicks, 0L, clampedCapacity);
        this.states.put(gridId, new BankState(clampedCapacity, clampedStored, false));
    }

    private List<BankEntry> entries() {
        return Collections.unmodifiableList(
            this.states.entrySet().stream()
                .map(entry -> new BankEntry(
                    entry.getKey(),
                    entry.getValue().capacity,
                    entry.getValue().stored,
                    entry.getValue().brownout
                ))
                .toList()
        );
    }

    private static final class BankState {
        private long capacity;
        private long stored;
        private boolean brownout;

        private BankState(long capacity, long stored, boolean brownout) {
            this.capacity = capacity;
            this.stored = stored;
            this.brownout = brownout;
        }
    }

    private record BankEntry(long gridId, long capacity, long stored, boolean brownout) {
        private static final Codec<BankEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("grid_id").forGetter(BankEntry::gridId),
            Codec.LONG.fieldOf("capacity").forGetter(BankEntry::capacity),
            Codec.LONG.fieldOf("stored").forGetter(BankEntry::stored),
            Codec.BOOL.fieldOf("brownout").forGetter(BankEntry::brownout)
        ).apply(instance, BankEntry::new));
    }

    /// 单个电网的蓄电与供电快照。
    ///
    /// @param gridId 电网编号
    /// @param capacityTicks 蓄电总容量
    /// @param storedTicks 当前蓄电量
    /// @param effectiveGeneration 有效发电功率
    /// @param demand 总用电需求
    /// @param brownout 是否处于欠压停机状态
    /// @param powered 当前是否有效供电
    public record BankSnapshot(
        long gridId,
        long capacityTicks,
        long storedTicks,
        long effectiveGeneration,
        long demand,
        boolean brownout,
        boolean powered
    ) {
        /// 空电网快照。
        public static final BankSnapshot EMPTY = new BankSnapshot(0L, 0L, 0L, 0L, 0L, false, false);

        /// 计算当前储电比例，范围 `[0, 1]`。
        ///
        /// @return 储电比例
        public double fillRatio() {
            if (this.capacityTicks <= 0L) {
                return 0d;
            }
            return (double) this.storedTicks / this.capacityTicks;
        }
    }
}
