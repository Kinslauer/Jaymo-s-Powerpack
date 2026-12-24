package com.jaymoskitchen.snow.util;

import com.mojang.datafixers.kinds.App;
import com.mojang.datafixers.kinds.Applicative;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.jaymoskitchen.snow.Compat;

public final class AngelShape {
    public static final int SIZE = 48;
    public static final byte SNOW = 0;
    public static final byte PRESSED = 1;
    public static final byte DEEP = 2;
    public static final byte SHADOW = 3;
    public static final byte LIT = 4;
    public static final byte CREASE = 5;
    public static final byte LIP = 6;
    public static final float MAX_ARMS = 165.0f;
    public static final float MAX_LEGS = 34.0f;
    private static final float CX = 24.0f;
    private static final float SHOULDER_Y = 13.0f;
    private static final float ARM_X = 6.0f;
    private static final float ARM_HALF = 2.0f;
    private static final float HIP_Y = 24.5f;
    private static final float LEG_X = 2.0f;
    private static final float LEG_HALF = 2.0f;
    private static final float LEG_LEN = 11.5f;
    public static final byte OUT = 0;
    public static final byte M_LIMB = 1;
    public static final byte M_BODY = 2;
    public static final byte M_CREASE = 3;
    private static final Map<Angel, byte[]> MASKS = new LinkedHashMap<Angel, byte[]>(64, 0.75f, true){

        @Override
        protected boolean removeEldestEntry(Map.Entry<Angel, byte[]> eldest) {
            return this.size() > 256;
        }
    };

    private AngelShape() {
    }

    public static Style style(long seed) {
        Random r = new Random(seed);
        return new Style(11.5f + r.nextFloat() * 2.0f, 3 + r.nextInt(4), 0.8f + r.nextFloat() * 1.4f, r.nextFloat(), 1.5f + r.nextFloat() * 2.0f, 0.94f + r.nextFloat() * 0.06f, 0.94f + r.nextFloat() * 0.06f, 11.5f + r.nextFloat() * 1.0f);
    }

    public static synchronized byte[] mask(Angel a) {
        Angel key = new Angel(a.seed(), a.arms(), a.legs(), a.sweeps(), 0, 0, Direction.NORTH, 1.0f);
        byte[] m = MASKS.get(key);
        if (m == null) {
            m = AngelShape.drawMask(a.seed(), a.arms(), a.legs(), a.sweeps());
            MASKS.put(key, m);
        }
        return m;
    }

    private static byte[] drawMask(long seed, float arms, float legs, int sweeps) {
        Style st = AngelShape.style(seed);
        int n = 48;
        byte[] out = new byte[n * n];
        int creases = Math.min(6, sweeps / 2);
        for (int y = 0; y < n; ++y) {
            for (int x = 0; x < n; ++x) {
                float px = (float)x + 0.5f;
                float py = (float)y + 0.5f;
                if (AngelShape.inHead(px, py, st) || AngelShape.inTorso(px, py)) {
                    out[y * n + x] = 2;
                    continue;
                }
                boolean limb = false;
                boolean cr = false;
                for (int side = -1; side <= 1; side += 2) {
                    float wx = 24.0f + (float)side * 6.0f;
                    float wy = 13.0f;
                    float a = arms * (side < 0 ? st.leftBias() : st.rightBias());
                    if (AngelShape.inFan(px, py, wx, wy, side, a, st.reach(), 2.0f, st, true)) {
                        limb = true;
                        for (int c = 1; c <= creases && a > 20.0f; ++c) {
                            float ca = a * (float)c / ((float)creases + 1.0f);
                            if (!AngelShape.nearRay(px, py, wx, wy, side, ca, 5.0f, st.reach() - 1.0f, 0.55f)) continue;
                            cr = true;
                        }
                    }
                    if (!AngelShape.inFan(px, py, 24.0f + (float)side * 2.0f, 24.5f, side, legs, st.legLen(), 2.0f, st, false)) continue;
                    limb = true;
                }
                out[y * n + x] = (byte)(cr ? 3 : (limb ? 1 : 0));
            }
        }
        return out;
    }

    private static byte at(List<Angel> angels, int wx, int wz) {
        int best = 0;
        for (Angel a : angels) {
            float u = (float)wx + 0.5f - (float)(a.cx() * 16 + 8);
            float v = (float)wz + 0.5f - (float)(a.cz() * 16 + 8);
            Direction h = a.head();
            Direction l = h.getCounterClockWise();
            float along = u * (float)h.getStepX() + v * (float)h.getStepZ();
            float across = u * (float)l.getStepX() + v * (float)l.getStepZ();
            int px = Mth.floor((float)(24.0f - across / a.size()));
            int py = Mth.floor((float)(24.0f - along / a.size()));
            if (px < 0 || py < 0 || px >= 48 || py >= 48) continue;
            byte m = AngelShape.mask(a)[py * 48 + px];
            if (m == 2) {
                return 2;
            }
            if (m == 1) {
                best = 1;
                continue;
            }
            if (m != 3 || best != 0) continue;
            best = 3;
        }
        return (byte)best;
    }

    public static byte[] block(List<Angel> angels, int bx, int bz) {
        int ox = bx * 16 - 1;
        int oz = bz * 16 - 1;
        byte[] grid = new byte[324];
        for (int z = 0; z < 18; ++z) {
            for (int x = 0; x < 18; ++x) {
                grid[z * 18 + x] = AngelShape.at(angels, ox + x, oz + z);
            }
        }
        byte[] out = new byte[256];
        for (int z = 0; z < 16; ++z) {
            for (int x = 0; x < 16; ++x) {
                boolean in;
                int gz = z + 1;
                int gx = x + 1;
                byte m = grid[gz * 18 + gx];
                boolean bl = in = m != 0;
                if (in) {
                    if (grid[(gz - 1) * 18 + gx - 1] == 0 || grid[(gz - 1) * 18 + gx] == 0 || grid[gz * 18 + gx - 1] == 0) {
                        out[z * 16 + x] = 3;
                        continue;
                    }
                    if (grid[(gz + 1) * 18 + gx + 1] == 0 || grid[(gz + 1) * 18 + gx] == 0 || grid[gz * 18 + gx + 1] == 0) {
                        out[z * 16 + x] = 4;
                        continue;
                    }
                    out[z * 16 + x] = (byte)(m == 2 ? 2 : (m == 3 ? 5 : 1));
                    continue;
                }
                if (grid[gz * 18 + gx + 1] == 0 && grid[gz * 18 + gx - 1] == 0 && grid[(gz + 1) * 18 + gx] == 0 && grid[(gz - 1) * 18 + gx] == 0) continue;
                out[z * 16 + x] = 6;
            }
        }
        return out;
    }

    private static boolean inHead(float px, float py, Style st) {
        float qy;
        float hx = Math.abs(px - 24.0f) - 4.0f;
        float hy = Math.abs(py - 9.0f) - 4.0f;
        float r = st.headRound();
        float qx = Math.max(hx + r, 0.0f);
        return Math.sqrt(qx * qx + (qy = Math.max(hy + r, 0.0f)) * qy) + (double)Math.min(Math.max(hx + r, hy + r), 0.0f) <= (double)r;
    }

    private static boolean inTorso(float px, float py) {
        return Math.abs(px - 24.0f) <= 4.0f && py >= 12.5f && py <= 25.5f;
    }

    private static boolean inFan(float px, float py, float wx, float wy, int side, float sweep, float len, float half, Style st, boolean hand) {
        float dx = (px - wx) * (float)side;
        float dy = py - wy;
        float r = (float)Math.sqrt(dx * dx + dy * dy);
        float a = (float)Math.toDegrees(Math.atan2(dx, dy));
        float edge = len;
        if (hand && sweep > 25.0f) {
            float t = Compat.clamp(a / Math.max(sweep, 1.0f), 0.0f, 1.0f);
            float bump = (float)Math.abs(Math.sin((double)(t * (float)st.scallops() + st.scallopPhase()) * Math.PI));
            edge = len + 0.6f + st.scallopDepth() * bump;
        }
        if (a >= 0.0f && a <= sweep && r <= edge) {
            return true;
        }
        return AngelShape.nearRay(px, py, wx, wy, side, 0.0f, 0.0f, len, half) || AngelShape.nearRay(px, py, wx, wy, side, sweep, 0.0f, len, half);
    }

    private static boolean nearRay(float px, float py, float wx, float wy, int side, float deg, float r0, float r1, float half) {
        float ey;
        float uy;
        float vy;
        float t;
        float vx = px - wx;
        double rad = Math.toRadians(deg);
        float ux = (float)Math.sin(rad) * (float)side;
        float ex = vx - ux * (t = Compat.clamp(vx * ux + (vy = py - wy) * (uy = (float)Math.cos(rad)), r0, r1));
        return ex * ex + (ey = vy - uy * t) * ey <= half * half;
    }

    public static float[] hand(long seed, int side, float arms) {
        Style st = AngelShape.style(seed);
        double rad = Math.toRadians(arms * (side < 0 ? st.leftBias() : st.rightBias()));
        return new float[]{24.0f + (float)side * 6.0f + (float)Math.sin(rad) * (float)side * st.reach(), 13.0f + (float)Math.cos(rad) * st.reach()};
    }

    public static float[] foot(long seed, int side, float legs) {
        Style st = AngelShape.style(seed);
        double rad = Math.toRadians(legs);
        return new float[]{24.0f + (float)side * 2.0f + (float)Math.sin(rad) * (float)side * st.legLen(), 24.5f + (float)Math.cos(rad) * st.legLen()};
    }

    public static Vec3 toWorld(Vec3 center, Direction head, float px, float py) {
        Direction left = head.getCounterClockWise();
        double along = (double)(24.0f - py) / 16.0;
        double across = (double)(24.0f - px) / 16.0;
        return center.add((double)head.getStepX() * along + (double)left.getStepX() * across, 0.0, (double)head.getStepZ() * along + (double)left.getStepZ() * across);
    }

    public record Style(float reach, int scallops, float scallopDepth, float scallopPhase, float headRound, float leftBias, float rightBias, float legLen) {
    }

    /** One angel: how far its arms and legs were swept, the block its middle is in, where its head lies, and how big whoever made it is (1: grown). */
    public record Angel(long seed, float arms, float legs, int sweeps, int cx, int cz, Direction head, float size) {
        public static final Codec<Angel> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.LONG.fieldOf("seed").forGetter(Angel::seed), Codec.FLOAT.fieldOf("arms").forGetter(Angel::arms), Codec.FLOAT.fieldOf("legs").forGetter(Angel::legs), Codec.INT.fieldOf("sweeps").forGetter(Angel::sweeps), Codec.INT.fieldOf("cx").forGetter(Angel::cx), Codec.INT.fieldOf("cz").forGetter(Angel::cz), Direction.CODEC.fieldOf("head").forGetter(Angel::head), Codec.FLOAT.optionalFieldOf("size", 1.0f).forGetter(Angel::size)).apply(i, Angel::new));

        public Angel swept(float arms, float legs, int sweeps) {
            return new Angel(this.seed, arms, legs, sweeps, this.cx, this.cz, this.head, this.size);
        }
    }
}

