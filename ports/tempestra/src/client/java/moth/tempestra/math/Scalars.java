// From Butterfly API (MIT License, Copyright (c) 2026 Moth; github.com/Moth-SKW/Butterfly-API-1.21.11, LICENSE-butterfly-api),
// trimmed to what Tempestra uses so the port needs no extra jar.
package moth.tempestra.math;

import net.minecraft.util.Mth;

public final class Scalars {
    public static final double EPSILON = 1.0E-7D;

    private Scalars() {
    }

    public static double clamp01(double value) {
        return Mth.clamp(value, 0.0D, 1.0D);
    }

    public static float clamp01(float value) {
        return Mth.clamp(value, 0.0F, 1.0F);
    }

    public static double clamp(double value, double min, double max) {
        return Mth.clamp(value, min, max);
    }

    public static float clamp(float value, float min, float max) {
        return Mth.clamp(value, min, max);
    }

    public static int clamp(int value, int min, int max) {
        return Mth.clamp(value, min, max);
    }

    public static double lerp(double delta, double start, double end) {
        return Mth.lerp(delta, start, end);
    }

    public static float lerp(float delta, float start, float end) {
        return Mth.lerp(delta, start, end);
    }
}
