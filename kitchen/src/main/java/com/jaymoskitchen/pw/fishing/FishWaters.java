package com.jaymoskitchen.pw.fishing;

import com.jaymoskitchen.pw.core.Solar;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * (0.21.61, Andy: "The goal is more realistic fishing") When fish are keen: what bites, and how many there are, is up to
 * the real fish in the water ({@link FishBites}); this is only how ready they are to notice the bait. They feed more at
 * dawn and dusk and in the rain (ideas from Au Naturel, public domain, and Reel to Fish; nothing copied), and in the sea
 * while the tide runs ({@link #tide}; Andy: tide effects for everyone, {@code docs/Solar-Day-Plan.md} T4).
 */
public final class FishWaters {
    /** Fish notice bait this many times as often at dawn and dusk, and in the rain. */
    static final float DAWN_DUSK_BITES = 1.6F;
    static final float RAIN_BITES = 1.3F;
    /** Dawn and dusk, in the day's ticks (0 is sunrise, 12000 sunset). */
    static final int DAWN_FROM = 23000, DAWN_TO = 1500, DUSK_FROM = 11000, DUSK_TO = 13500;
    /** Sea fish at slack water (the tide turning), and at the middle of a spring tide's flood or ebb, when the running water stirs up food. */
    static final float SLACK_BITES = 0.85F, RUNNING_BITES = 1.3F;

    private FishWaters() {
    }

    /** How much keener (1 = usual) fish at {@code pos} are just now: dawn, dusk and rain. */
    public static float bites(ServerLevel level, BlockPos pos) {
        float f = 1.0F;
        long day = Solar.dayTime(level);
        if (day >= DAWN_FROM || day < DAWN_TO || day >= DUSK_FROM && day < DUSK_TO) {
            f *= DAWN_DUSK_BITES;
        }
        if (level.isRainingAt(pos.above())) {
            f *= RAIN_BITES;
        }
        return f;
    }

    /** How much keener sea fish are with the tide (1 where it never turns): least at slack water, most while it runs hardest. */
    public static float tide(ServerLevel level) {
        if (!Solar.turns(level)) {
            return 1.0F;
        }
        return SLACK_BITES + (RUNNING_BITES - SLACK_BITES) * (float) Math.min(1.0, Solar.tideFlow(level));
    }
}
