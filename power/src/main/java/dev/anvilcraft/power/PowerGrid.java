package dev.anvilcraft.power;

import java.util.Set;

/// 一次结算后由同一连通分量内所有端口共享的成员集合和快照。
record PowerGrid(Set<PowerPort> members, GridState state) {
    static final PowerGrid DETACHED = new PowerGrid(Set.of(), GridState.DISCONNECTED);
}
