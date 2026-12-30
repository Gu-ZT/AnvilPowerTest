package dev.anvilcraft.power;

/// 标记显示订阅，由端口在结算时一并筛选电网状态和设备入网、受电变化。
record DisplayListener(PowerNetworkListener delegate) implements PowerNetworkListener {
    /// 转发端口筛选后的通知，设备状态变化时前后电网快照可以相同。
    @Override
    public void onGridChanged(PowerPort port, GridState before, GridState after) {
        this.delegate.onGridChanged(port, before, after);
    }
}
