package com.jaymoskingdoms.disasters;

import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * A falling world broken late comes down on the land it was falling on (Andy's Pangaea picks, 2026-12-31: "break it late, and it comes down
 * on you"). Broken far off, only its star metal reaches us (Jaymo's Powers' {@code Endings}). Broken once it fills the sky, pieces big enough to
 * crater a town come down round everyone for a minute and a half, the more and the bigger the nearer it was. Each is one of the falling
 * stones we have ({@link Bolides}): seen coming, a crater, a quake, fires, and the towns it hits put back up in time.
 */
public final class Wreckage {
	/** How long it goes on (ticks), and the wait from one piece to the next: broken as it began to fill the sky, and as it touched. */
	static final int LASTS = 1800, FEWEST_EVERY = 360, MOST_EVERY = 110;
	/** The first piece takes this long to get here (ticks), so there's time to look up. */
	static final int FIRST = 100;
	/** They come down this far from somebody (blocks): never on their head. */
	static final double NEAREST = 28.0, FARTHEST = 110.0;

	private static float late;
	private static int left, next;

	private Wreckage() {
	}

	static void clear() {
		left = 0;
	}

	/** (Jaymo's Powers, by name) The world falling on the Overworld was broken this {@code late}: 0 as it began to fill the sky, 1 as it touched. */
	public static void broke(MinecraftServer server, float late) {
		Wreckage.late = Mth.clamp(late, 0.0F, 1.0F);
		left = LASTS;
		next = FIRST;
	}

	/** Whether pieces are still coming down. */
	static boolean falling() {
		return left > 0;
	}

	/** How strong a piece of one broken this late is ({@link Magnitude}): great ones only when it was all but here. */
	static int magnitude(float late, float roll) {
		return Magnitude.clamp(Magnitude.SEVERE + (roll < late ? 1 : 0) + (roll < late * late * 0.3F ? 1 : 0));
	}

	/** The wait to the next piece (ticks). */
	static int every(float late) {
		return Math.round(Mth.lerp(late, (float)FEWEST_EVERY, (float)MOST_EVERY));
	}

	static void tick(MinecraftServer server) {
		if (left <= 0) {
			return;
		}
		left--;
		if (--next > 0) {
			return;
		}
		ServerLevel level = server.overworld();
		RandomSource random = level.getRandom();
		next = Math.round(every(late) * (0.7F + random.nextFloat() * 0.6F));
		List<ServerPlayer> under = level.players().stream().filter(p -> !p.isSpectator() && com.jaymoskingdoms.Stacked.realm(level, p.getY()) == Level.OVERWORLD).toList();
		if (under.isEmpty()) {
			return;
		}
		ServerPlayer p = under.get(random.nextInt(under.size()));
		double a = random.nextDouble() * Math.PI * 2.0, d = Mth.lerp(random.nextDouble(), NEAREST, FARTHEST);
		Bolides.fall(level, p.position().add(Math.cos(a) * d, 0.0, Math.sin(a) * d), magnitude(late, random.nextFloat()), false);
	}
}
