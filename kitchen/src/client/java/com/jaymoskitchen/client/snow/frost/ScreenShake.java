package com.jaymoskitchen.client.snow.frost;

import net.minecraft.util.Mth;

public final class ScreenShake {
    private static float strength;
    private static long startMs;
    private static long durationMs;
    private static float rumble;
    private static float kick;
    private static long kickStartMs;
    private static long kickMs;

    private ScreenShake() {
    }

    public static void shake(float degrees, long durationMillis) {
        if (degrees < ScreenShake.current()) {
            return;
        }
        strength = degrees;
        durationMs = Math.max(1L, durationMillis);
        startMs = System.currentTimeMillis();
    }

    public static float lastStrength() {
        return strength;
    }

    private static float current() {
        float t = (float)(System.currentTimeMillis() - startMs) / (float)durationMs;
        return t >= 1.0f ? 0.0f : strength * (1.0f - t) * (1.0f - t);
    }

    public static void kick(float degrees, long durationMillis) {
        kick = degrees;
        kickMs = Math.max(1L, durationMillis);
        kickStartMs = System.currentTimeMillis();
    }

    private static float kickNow() {
        if (kick <= 0.0f) {
            return 0.0f;
        }
        float t = (float)(System.currentTimeMillis() - kickStartMs) / (float)kickMs;
        if (t >= 1.0f) {
            return 0.0f;
        }
        return t < 0.15f ? kick * (t / 0.15f) : kick * (1.0f - (t - 0.15f) / 0.85f) * (1.0f - (t - 0.15f) / 0.85f);
    }

    public static void setRumble(float degrees) {
        rumble = Math.max(0.0f, degrees);
    }

    public static float[] offsets() {
        float amp = ScreenShake.current();
        float k = ScreenShake.kickNow();
        if (amp <= 0.0f && rumble <= 0.0f && k <= 0.0f) {
            return null;
        }
        float time = (float)(System.currentTimeMillis() - startMs) * 0.06f;
        float yaw = 0.0f;
        float pitch = k;
        if (amp > 0.0f) {
            yaw += Mth.sin((double)(time * 1.7f)) * amp;
            pitch += Mth.cos((double)(time * 2.3f)) * amp * 0.7f;
        }
        if (rumble > 0.0f) {
            float t = (float)System.currentTimeMillis() * 0.001f;
            yaw += (Mth.sin((double)(t * 47.0f)) * 0.6f + Mth.sin((double)(t * 89.0f)) * 0.4f) * rumble;
            pitch += (Mth.cos((double)(t * 53.0f)) * 0.6f + Mth.sin((double)(t * 101.0f)) * 0.4f) * rumble * 0.7f;
        }
        return new float[]{yaw, pitch};
    }

    static {
        durationMs = 1L;
        kickMs = 1L;
    }
}

