package dev.anvilcraft.powertest;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/// 检查真实画面而非仅检查提交数量：错误的射线可以使全部片元被丢弃，绘制计数却仍然正确。
public final class BobbingCheck {
    private BobbingCheck() {}

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args[0]);
        var stages = Files.readAllLines(root.resolve("stages.csv"));
        if (stages.size() != 4 || !stages.get(2).startsWith("1,3,5,0,full,1,") || !stages.get(3).startsWith("2,3,5,0,full,1,")) {
            throw new IllegalStateException("Expected a complete bobbing suite");
        }
        var still = read(root, 1);
        var moving = read(root, 2);
        int height = still.getHeight();
        int width = still.getWidth();
        if (height != moving.getHeight() || width != moving.getWidth()) {
            throw new IllegalStateException("Viewport changed between samples");
        }
        int reference = 0;
        int current = 0;
        int common = 0;
        for (int y = 0; y < height; y++) {
            // 排除方块、连线和准星所在的中线带，避免把残留的黄色连线当作外壳。
            if (Math.abs(y - height / 2) <= height / 24) {
                continue;
            }
            for (int x = 0; x < width; x++) {
                boolean a = shell(still, x, y);
                boolean b = shell(moving, x, y);
                if (a) {
                    reference++;
                }
                if (b) {
                    current++;
                }
                if (a && b) {
                    common++;
                }
            }
        }
        double iou = (double) common / Math.max(1, reference + current - common);
        System.out.println("BOBBING still=" + reference + " moving=" + current + " IoU=" + iou);
        if (reference < 0.06 * height * height || iou < 0.9 || iou == 1) {
            throw new IllegalStateException("Missing, unchanged or displaced power range shell");
        }
    }

    private static BufferedImage read(Path root, int frame) throws IOException {
        var image = root.resolve("screenshots/perf-" + frame + ".png");
        return ImageIO.read(image.toFile());
    }

    // 测试世界首网为黄色，砂岩与天空不会同时满足红、绿相对蓝色的色差阈值。
    private static boolean shell(BufferedImage image, int x, int y) {
        var color = new Color(image.getRGB(x, y));
        return Math.min(color.getRed(), color.getGreen()) - color.getBlue() > 45;
    }
}
