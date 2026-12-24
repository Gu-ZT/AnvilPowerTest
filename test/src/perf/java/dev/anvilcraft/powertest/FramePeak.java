package dev.anvilcraft.powertest;

/// 将单帧耗时与同一帧的提取、提交耗时及跟踪数量打包传给服务器线程，保持同帧指标对应一致。
record FramePeak(long duration, long extract, long submit, int tracked, long uptime) {
    static final FramePeak EMPTY = new FramePeak(0, 0, 0, 0, 0);

    FramePeak longer(FramePeak other) {
        if (other.duration > this.duration) {
            return other;
        }
        return this;
    }
}
