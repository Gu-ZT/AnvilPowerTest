package dev.anvilcraft.powertest;

/// 把帧时和同一帧的提取、提交、跟踪数一起交给服务器线程，而不是拼接独立峰值。
record FramePeak(long duration, long extract, long submit, int tracked, long uptime) {
    static final FramePeak EMPTY = new FramePeak(0, 0, 0, 0, 0);

    FramePeak longer(FramePeak other) {
        if (other.duration > this.duration) {
            return other;
        }
        return this;
    }
}
