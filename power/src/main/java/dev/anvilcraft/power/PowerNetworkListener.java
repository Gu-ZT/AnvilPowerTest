package dev.anvilcraft.power;

/// 监听单个 [PowerPort] 的接入、断开和电网快照变化。仅移动但快照未变时不会收到通知。
@FunctionalInterface
public interface PowerNetworkListener {
    /// 在本次结算完成后接收前后快照。回调内的写入立即生效，其通知排在已有通知之后。
    ///
    /// @param port 触发通知的端口，可在首次回调中直接使用
    /// @param before 变更前的快照，首次接入时为 [GridState#DISCONNECTED]
    /// @param after 此次变更产生的快照，断开后为 [GridState#DISCONNECTED]
    void onGridChanged(PowerPort port, GridState before, GridState after);

    /// 只订阅电网编号、供电是否充足、是否有发电的变化，适用于仅刷新设备外观的宿主。
    ///
    /// @param listener 接收相邻两次结算的前后快照
    /// @return 传给 [PowerNetwork#connect] 的精简订阅
    static PowerNetworkListener display(PowerNetworkListener listener) {
        return new DisplayListener(java.util.Objects.requireNonNull(listener));
    }
}
