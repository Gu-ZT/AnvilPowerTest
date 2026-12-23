package dev.anvilcraft.powertest;

import java.awt.Color;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/// 只检查固定机位的高饱和黄色线条，避免条纹运动和不同透明度模式影响精确像素比较。
public final class NearImageCheck {
    private NearImageCheck() {}

    public static void main(String[] args) throws IOException {
        Path root = Path.of(args[0]);
        for (int stage = 1; stage <= 10; stage++) {
            var frame = ImageIO.read(root.resolve("screenshots/perf-" + stage + ".png").toFile());
            if (frame.getWidth() != 1280 || frame.getHeight() != 720) {
                throw new IllegalStateException("Unexpected viewport at stage " + stage);
            }
            int total = 0;
            int above = 0;
            int below = 0;
            for (int y = 0; y < frame.getHeight(); y++) {
                for (int x = 0; x < frame.getWidth(); x++) {
                    var color = new Color(frame.getRGB(x, y));
                    if (Math.min(color.getRed(), color.getGreen()) - color.getBlue() <= 135) {
                        continue;
                    }
                    total++;
                    if (y < 210) {
                        above++;
                    } else if (y >= 500) {
                        below++;
                    }
                }
            }
            System.out.println("NEAR stage=" + stage + " yellow=" + total + " above=" + above + " below=" + below);
            // 上方天空没有连线；只画外壳时，下方仍应看到穿出球面的网格。
            int mode = (stage - 1) % 5;
            boolean close = stage > 5;
            boolean valid;
            if (mode == 1) {
                valid = above == 0 && total > 8000 && total < 22000;
            } else if (mode == 3) {
                valid = total == 0;
            } else if (mode == 2 && close) {
                valid = above > 16000 && below > 4000 && total < 43000;
            } else if (mode == 2) {
                valid = total > 20000 && total < 29000;
            } else if (close) {
                valid = above > 16000 && below > 6000 && total > 43000;
            } else {
                valid = total > 29000;
            }
            if (!valid) {
                throw new IllegalStateException("Missing or unexpected power geometry at stage " + stage);
            }
        }
    }
}
