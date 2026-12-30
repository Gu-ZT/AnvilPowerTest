package dev.anvilcraft.power;

/// 监听单个 [PowerPort] 的接入、断开和电网快照变化。设备入网或受电覆盖状态改变时也会收到通知，此时两个电网快照可以相同。
@FunctionalInterface
public interface PowerNetworkListener {
    /// 在本次结算完成后接收前后快照。回调内的写入立即生效，其通知排在已有通知之后。
    ///
    /// @param port 触发通知的端口，可在首次回调中直接使用
    /// @param before 变更前的快照，首次接入时为 [GridState#DISCONNECTED]
    /// @param after 此次变更产生的快照，断开后为 [GridState#DISCONNECTED]
    void onGridChanged(PowerPort port, GridState before, GridState after);

    /// 只订阅电网编号、功率是否充足、有无发电、分层显示和本端口入网、受电状态的变化，适用于仅刷新设备外观的宿主。
    ///
    /// @param listener 接收相邻两次结算的前后快照
    /// @return 传给 [PowerNetwork#connect] 的精简订阅
    static PowerNetworkListener display(PowerNetworkListener listener) {
        return new DisplayListener(java.util.Objects.requireNonNull(listener));
    }
}
