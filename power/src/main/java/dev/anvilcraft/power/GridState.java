package dev.anvilcraft.power;

/** 一次变更完成后的电网快照。编号取连通分量中最早接入的端口编号，仅在所属电网空间内有效。 */
public record GridState(long id, int size, long generation, long demand) {
    public static final GridState DISCONNECTED = new GridState(0, 0, 0, 0);

    public long balance() {
        return generation - demand;
    }

    public boolean working() {
        return size > 0 && generation >= demand;
    }
}
