package dev.anvilcraft.powertest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

record PerfScene(int width, int depth, int layers, int pitch, int moving, String display, int seconds) {
    PerfScene {
        if (width < 0 || depth < 0 || pitch <= 0 || layers <= 0 || moving < 0 || seconds <= 0
            || !Set.of("off", "full", "shell", "links").contains(display)) {
            throw new IllegalArgumentException("Invalid scene");
        }
    }

    int count() {
        return this.width * this.depth * this.layers;
    }

    static List<PerfScene> scenes() {
        List<PerfScene> result = new ArrayList<>();
        String suite = System.getProperty("power.suite", "acceptance");
        int seconds = Integer.getInteger("power.seconds", 64);
        String mode = System.getProperty("power.display", "full");
        result.add(new PerfScene(0, 0, 1, 16, 0, "off", 6));
        switch (suite) {
            case "baseline" -> {
                result.add(new PerfScene(8, 8, 1, 16, 0, "full", 6));
                result.add(new PerfScene(8, 8, 1, 16, 1, "full", 7));
                result.add(new PerfScene(8, 8, 1, 16, 8, "full", 7));
                result.add(new PerfScene(8, 8, 1, 16, 8, "shell", 7));
                result.add(new PerfScene(8, 8, 1, 16, 8, "links", 6));
                result.add(new PerfScene(8, 8, 1, 16, 8, "off", 6));
                result.add(new PerfScene(16, 16, 1, 16, 0, "full", 6));
                result.add(new PerfScene(16, 16, 1, 16, 16, "full", 10));
                result.add(new PerfScene(16, 16, 1, 16, 64, "links", 6));
                result.add(new PerfScene(16, 16, 1, 16, 64, "off", 8));
                result.add(new PerfScene(32, 32, 1, 8, 0, "off", 6));
                result.add(new PerfScene(32, 32, 1, 8, 64, "off", 10));
                result.add(new PerfScene(32, 32, 1, 8, 64, "links", 9));
                result.add(new PerfScene(32, 32, 1, 8, 256, "off", 14));
            }
            case "custom" -> result.add(new PerfScene(Integer.getInteger("power.width", 8), Integer.getInteger("power.depth", 8),
                Integer.getInteger("power.layers", 1), Integer.getInteger("power.pitch", 16), Integer.getInteger("power.moving", 8),
                mode, seconds));
            case "chunks" -> {
                int layers = Integer.getInteger("power.layers", 2);
                result.add(new PerfScene(64 / layers, 32, layers, 8, 512, "full", seconds));
            }
            case "mixed" -> {
                result.add(new PerfScene(8, 8, 1, 8, 8, "full", seconds));
                result.add(new PerfScene(32, 32, 2, 8, 512, "full", seconds));
            }
            case "visibility" -> VisibilityProbe.addScenes(result);
            case "near" -> NearProbe.addScenes(result);
            case "bobbing" -> {
                var scene = new PerfScene(3, 1, 1, 5, 0, "full", 2);
                result.add(scene);
                result.add(scene);
            }
            case "audit" -> {
                result.add(new PerfScene(64, 32, 1, 8, 512, "full", FrameAudit.DURATION));
                result.add(new PerfScene(32, 32, 2, 8, 512, "full", FrameAudit.DURATION));
            }
            case "acceptance" -> {
                for (int i = 0; i < Integer.getInteger("power.repeats", 3); i++) {
                    result.add(new PerfScene(64, 32, 1, 8, 512, mode, seconds));
                    result.add(new PerfScene(32, 32, 2, 8, 512, mode, seconds));
                }
            }
            default -> throw new IllegalArgumentException(suite);
        }
        return List.copyOf(result);
    }
}
