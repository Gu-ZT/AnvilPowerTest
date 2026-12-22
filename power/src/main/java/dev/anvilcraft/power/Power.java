package dev.anvilcraft.power;

/** 元件当前承诺的发电和用电功率。储能设备自行计量能量，只在这里申报瞬时输入或输出。 */
public record Power(int generation, int demand) {
    public static final Power IDLE = new Power(0, 0);

    public Power {
        if (generation < 0 || demand < 0) {
            throw new IllegalArgumentException("发电和用电功率不能为负数");
        }
    }
}
