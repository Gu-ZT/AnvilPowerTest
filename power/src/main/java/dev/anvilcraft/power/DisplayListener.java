package dev.anvilcraft.power;

/// 订阅显示状态而非每次成员数变化，初次接入与断开仍然通知。
record DisplayListener(PowerNetworkListener delegate) implements PowerNetworkListener {
    @Override
    public void onGridChanged(PowerPort port, GridState before, GridState after) {
        if (PowerGrid.displayChanged(before, after)) {
            this.delegate.onGridChanged(port, before, after);
        }
    }
}
