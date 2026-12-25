package com.jaymoskitchen.client.snow.frost;

import com.jaymoskitchen.snow.Snow;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;
import com.jaymoskitchen.client.snow.ClientCompat;
import com.jaymoskitchen.client.snow.frost.EngulfClient;
import com.jaymoskitchen.client.snow.frost.FrostClient;

public final class SnowHudOverlay {
    private static final Identifier ICE = Identifier.withDefaultNamespace((String)"textures/block/ice.png");
    private static final int TILE = 32;
    private static final int FROST_CELL = 16;
    private static final long POP_MS = 220L;
    private static final long MELT_MS = 900L;
    private static final float CREEP_SPEED = 0.004f;
    private static final float CREEP_MAX = 0.06f;
    private static final List<Splat> SPLATS = new ArrayList<Splat>();
    private static int lastFace;
    private static int splatCounter;
    private static float whiteout;
    private static float frostDepth;
    private static long lastMs;
    private static float buried;
    private static final Identifier POWDER_OUTLINE;
    private static final float BURIED_DEPTH = 0.35f;
    private static final float BURIED_MARGIN = 0.3f;
    private static final int FACE_WHITEOUT = 6;
    private static final long FLY_MS = 260L;
    private static final Identifier[] SNOWS;

    private SnowHudOverlay() {
    }

    public static void reset() {
        SPLATS.clear();
        lastFace = 0;
        whiteout = 0.0f;
        frostDepth = 0.0f;
        buried = 0.0f;
    }

    public static void render(GuiGraphicsExtractor ctx, DeltaTracker tick) {
        int y;
        int x;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            SnowHudOverlay.reset();
            return;
        }
        FrostClient.Frost frost = FrostClient.get(client.player.getId());
        long now = System.currentTimeMillis();
        float dt = Compat.clamp((float)(now - lastMs) / 1000.0f, 0.0f, 0.1f);
        lastMs = now;
        SnowHudOverlay.update(frost, now, dt);
        buried = SnowHudOverlay.glide(buried, Compat.clamp((EngulfClient.cameraDepth(client) + 0.3f) / 0.35f, 0.0f, 1.0f), dt * 10.0f);
        if (ClientCompat.hudHidden(client)) {
            return;
        }
        int w = ctx.guiWidth();
        int h = ctx.guiHeight();
        if (buried > 0.01f) {
            int snow = SnowHudOverlay.argb(buried * 0.94f);
            for (x = 0; x < w; x += 32) {
                for (y = 0; y < h; y += 32) {
                    SnowHudOverlay.snowTile(ctx, x, y, 32, snow);
                }
            }
            ctx.blit(RenderPipelines.GUI_TEXTURED, POWDER_OUTLINE, 0, 0, 0.0f, 0.0f, w, h, w, h, SnowHudOverlay.argb(buried));
        }
        SnowHudOverlay.drawFrost(ctx, w, h);
        for (Splat s : SPLATS) {
            SnowHudOverlay.drawSplat(ctx, s, w, h, now);
        }
        if (whiteout > 0.01f) {
            int color = SnowHudOverlay.argb(whiteout);
            for (x = 0; x < w; x += 32) {
                for (y = 0; y < h; y += 32) {
                    SnowHudOverlay.snowTile(ctx, x, y, 32, color);
                }
            }
        }
    }

    private static void update(FrostClient.Frost frost, long now, float dt) {
        int i;
        int face = frost.face();
        for (int level = lastFace; level < face; ++level) {
            for (i = 0; i < 2; ++i) {
                SPLATS.add(SnowHudOverlay.newSplat(level + 1, now));
            }
        }
        int toMelt = Math.max(0, lastFace - face) * 2;
        if (toMelt > 0) {
            SnowHudOverlay.shakeOffParticles(lastFace - face);
        }
        for (i = SPLATS.size() - 1; i >= 0 && toMelt > 0; --i) {
            Splat s2 = SPLATS.get(i);
            if (s2.meltMs >= 0L) continue;
            s2.meltMs = now;
            s2.flying = true;
            --toMelt;
        }
        if (face == 0) {
            for (Splat s2 : SPLATS) {
                if (s2.meltMs >= 0L) continue;
                s2.meltMs = now;
            }
        }
        lastFace = face;
        for (Splat s2 : SPLATS) {
            if (s2.meltMs >= 0L) continue;
            s2.creep = Math.min(0.06f, s2.creep + 0.004f * dt);
        }
        SPLATS.removeIf(s -> s.meltMs >= 0L && now - s.meltMs >= (s.flying ? 260L : 900L));
        boolean clearing = face < 6 && whiteout > 0.0f;
        whiteout = SnowHudOverlay.glide(whiteout, face >= 6 ? 1.0f : 0.0f, dt * (clearing ? 14.0f : 5.0f));
        float depthTarget = frost.trapped() ? 6.5f : (float)Math.min(5, frost.stacks());
        frostDepth = SnowHudOverlay.glide(frostDepth, depthTarget, dt * 2.5f);
    }

    private static void shakeOffParticles(int levels) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }
        Vec3 eye = client.player.getEyePosition();
        Vec3 look = client.player.getLookAngle();
        BlockParticleOption snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
        RandomSource random = client.level.getRandom();
        for (int i = 0; i < 10 + levels * 8; ++i) {
            double sx = (random.nextDouble() - 0.5) * 0.5;
            double sy = (random.nextDouble() - 0.5) * 0.4;
            double sz = (random.nextDouble() - 0.5) * 0.5;
            client.level.addParticle((ParticleOptions)(i % 3 == 0 ? ParticleTypes.SNOWFLAKE : snow), eye.x + look.x * 0.45 + sx, eye.y + look.y * 0.45 + sy, eye.z + look.z * 0.45 + sz, sx * 0.6 + look.x * 0.05, 0.05 + random.nextDouble() * 0.1, sz * 0.6 + look.z * 0.05);
        }
    }

    private static Splat newSplat(int level, long now) {
        Splat s = new Splat();
        s.seed = (long)splatCounter++ * 734287L + 9413L;
        s.x = 0.12f + 0.76f * SnowHudOverlay.hash(s.seed);
        s.y = 0.1f + 0.7f * SnowHudOverlay.hash(s.seed + 1L);
        s.radius = 1.2f + 1.3f * SnowHudOverlay.hash(s.seed + 2L) + (float)level * 0.25f;
        s.bornMs = now;
        return s;
    }

    private static float glide(float value, float target, float step) {
        if (value < target) {
            return Math.min(target, value + step);
        }
        if (value > target) {
            return Math.max(target, value - step);
        }
        return value;
    }

    private static void drawSplat(GuiGraphicsExtractor ctx, Splat s, int w, int h, long now) {
        float p = Compat.clamp((float)(now - s.bornMs) / 220.0f, 0.0f, 1.0f) - 1.0f;
        float scale = 1.0f + 2.7f * p * p * p + 1.7f * p * p;
        if (s.flying) {
            float t = Compat.clamp((float)(now - s.meltMs) / 260.0f, 0.0f, 1.0f);
            float dx = s.x - 0.5f;
            float dy = s.y - 0.45f;
            float len = (float)Math.sqrt(dx * dx + dy * dy);
            if (len < 0.05f) {
                dx = SnowHudOverlay.hash(s.seed + 5L) - 0.5f;
                dy = -0.4f;
                len = (float)Math.sqrt(dx * dx + dy * dy);
            }
            float fly = t * t * 0.9f;
            int fx = (int)((float)w * (s.x + dx / len * fly));
            int fy = (int)((float)h * (s.y + s.creep + dy / len * fly));
            int fr = Math.max(4, (int)(32.0f * s.radius * (1.0f + t * 0.7f)));
            int fcolor = SnowHudOverlay.argb((1.0f - t) * (1.0f - t));
            int fhalf = 16;
            for (int gx = -fr; gx <= fr; gx += fhalf) {
                for (int gy = -fr; gy <= fr; gy += fhalf) {
                    float d = (float)Math.sqrt((double)gx * (double)gx + (double)gy * (double)gy) / (float)fr;
                    if (d > 0.8f + 0.35f * SnowHudOverlay.hash(s.seed + 97L * (long)(gx / fhalf) + 31L * (long)(gy / fhalf)) || SnowHudOverlay.hash(s.seed + 13L * (long)gx + 7L * (long)gy) < t * 0.6f) continue;
                    SnowHudOverlay.snowTile(ctx, fx + gx, fy + gy, fhalf, fcolor);
                }
            }
            return;
        }
        float melt = s.meltMs < 0L ? 0.0f : Compat.clamp((float)(now - s.meltMs) / 900.0f, 0.0f, 1.0f);
        float alpha = 1.0f - melt * melt;
        if (scale <= 0.02f || alpha <= 0.02f) {
            return;
        }
        int color = SnowHudOverlay.argb(alpha);
        int cx = (int)((float)w * s.x);
        int cy = (int)((float)h * (s.y + s.creep + melt * melt * 0.35f));
        int r = Math.max(4, (int)(32.0f * s.radius * scale));
        int half = 16;
        for (int gx = -r; gx <= r; gx += half) {
            for (int gy = -r; gy <= r; gy += half) {
                float jag;
                float d = (float)Math.sqrt((double)gx * (double)gx + (double)gy * (double)gy) / (float)r;
                if (d > (jag = 0.8f + 0.35f * SnowHudOverlay.hash(s.seed + 97L * (long)(gx / half) + 31L * (long)(gy / half)))) continue;
                SnowHudOverlay.snowTile(ctx, cx + gx, cy + gy, half, color);
            }
        }
        float stretch = 1.0f + s.creep / 0.06f * 0.8f + melt * 2.0f;
        for (int i = 0; i < 3; ++i) {
            int dx = cx + (int)((SnowHudOverlay.hash(s.seed + 30L + (long)i) - 0.5f) * (float)r);
            int len = (int)((float)r * (0.3f + 0.6f * SnowHudOverlay.hash(s.seed + 40L + (long)i)) * stretch);
            for (int y = 0; y < len; y += half / 2) {
                SnowHudOverlay.snowTile(ctx, dx, cy + r / 2 + y, half / 2, color);
            }
        }
    }

    private static void drawFrost(GuiGraphicsExtractor ctx, int w, int h) {
        if (frostDepth <= 0.02f) {
            return;
        }
        int cols = (w + 16 - 1) / 16;
        int rows = (h + 16 - 1) / 16;
        int reach = Mth.ceil((float)(frostDepth + 1.5f));
        for (int cx = 0; cx < cols; ++cx) {
            for (int cy = 0; cy < rows; ++cy) {
                float strength;
                int d = Math.min(Math.min(cx, cols - 1 - cx), Math.min(cy, rows - 1 - cy));
                if (d > reach || (strength = (frostDepth - (float)d + SnowHudOverlay.hash((long)cx * 31L + (long)cy * 977L) * 1.5f - 0.75f) / 1.5f) <= 0.03f) continue;
                SnowHudOverlay.tile(ctx, ICE, cx * 16, cy * 16, 16, SnowHudOverlay.argb(Math.min(1.0f, strength) * 0.8f));
            }
        }
    }

    private static void snowTile(GuiGraphicsExtractor ctx, int x, int y, int size, int color) {
        long key = (long)x * 73856093L ^ (long)y * 19349663L;
        Identifier tex = SNOWS[(int)(SnowHudOverlay.hash(key) * (float)SNOWS.length) % SNOWS.length];
        int u = (int)(SnowHudOverlay.hash(key + 11L) * 9.0f);
        int v = (int)(SnowHudOverlay.hash(key + 23L) * 9.0f);
        ctx.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, (float)u, (float)v, size, size, 8, 8, 16, 16, color);
    }

    private static void tile(GuiGraphicsExtractor ctx, Identifier tex, int x, int y, int size, int color) {
        ctx.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, 0.0f, 0.0f, size, size, 16, 16, 16, 16, color);
    }

    private static int argb(float alpha) {
        return Compat.clamp((int)(alpha * 255.0f), 0, 255) << 24 | 0xFFFFFF;
    }

    private static float hash(long n) {
        n = (n ^ n >>> 33) * -49064778989728563L;
        n = (n ^ n >>> 33) * -4265267296055464877L;
        n ^= n >>> 33;
        return Compat.clamp((float)(n & 0xFFFFFFL) / 1.6777215E7f, 0.0f, 1.0f);
    }

    static {
        POWDER_OUTLINE = Identifier.withDefaultNamespace((String)"textures/misc/powder_snow_outline.png");
        SNOWS = new Identifier[]{Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)"textures/block/snowball_0.png"), Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)"textures/block/snowball_1.png"), Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)"textures/block/snowball_2.png"), Identifier.fromNamespaceAndPath(Snow.MOD_ID, (String)"textures/block/snowball_3.png")};
    }

    private static final class Splat {
        float x;
        float y;
        float radius;
        long seed;
        long bornMs;
        long meltMs = -1L;
        boolean flying;
        float creep;

        private Splat() {
        }
    }
}

