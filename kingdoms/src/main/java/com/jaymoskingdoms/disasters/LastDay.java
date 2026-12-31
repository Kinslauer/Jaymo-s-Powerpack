package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SkyTalk;
import com.jaymoskingdoms.Stacked;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * What a world falling on the Overworld does to the land under it on its last day (Andy's Pangaea picks, 2026-12-31). Its pull works at the
 * ground itself, more and more as the day goes:
 * <ul>
 * <li><b>The ground won't keep still</b> ({@link Earthquakes#sky}): one low rumble as the day begins, so there's time to move; by its end one shock
 * is hardly over before the next.</li>
 * <li><b>Hillsides let go</b> ({@link Avalanches}): snow and loose earth come down on whoever is in or by the mountains.</li>
 * <li><b>Gales on the high ground</b> ({@link Storms#pull}): the wind turns to blow toward the other world. On a bare crest it shoves whoever
 * stands there; in the lee of a hill or a wall there's next to none, so you'd go round by the valley.</li>
 * <li><b>Waves on the coast</b> ({@link Tsunamis}): first the sea draws back from the shore (Powers' {@code SeaTides}), and that's the warning. Then one
 * wave comes in.</li>
 * </ul>
 * All of it is the pack's own quakes, slides, wind and waves, near players only, under their own caps and the shared {@link BlockBudget}; it stops as soon as the
 * world is pushed away or broken, and none of it comes with {@link Disasters#DISASTER_DAMAGE} off.
 */
public final class LastDay {
	/** How often it looks (ticks). */
	private static final int EVERY = 20;
	static final int DAY = 24000;
	/** The wait from one shock to the next, and from one slide to the next, as the day begins and as it ends (ticks). */
	static final int QUAKE_FIRST = 4800, QUAKE_LAST = 400, SLIDE_FIRST = 3000, SLIDE_LAST = 900, WAVE_FIRST = 6000, WAVE_LAST = 2000;
	/** How long the sea draws back before a wave sets out (ticks); the wave is this strong at most. */
	static final int DRAWS = 400, WAVE_MOST = Magnitude.SEVERE;
	/** A shock is still going: the next waits this long (ticks). */
	private static final int STILL = 60;
	/** The gale as the day begins and as it ends (0 to 1), and how much of it comes or goes each look. */
	static final float GALE_FIRST = 0.3F, GALE_STEP = 0.02F;
	/** Two players this near each other are in it together (blocks): one shock does for both. */
	private static final double TOGETHER = 96.0;

	/** The waits running (ticks); less than nothing until the last day has been seen. */
	private static int quakeIn = -1, slideIn = -1, waveIn = -1;

	/** A wave to come: the shore it's for is the nearest to there, how strong, and how long it still has (ticks). */
	private record Coming(BlockPos near, int magnitude, int in) {
	}

	private static List<Coming> coming = List.of();

	private LastDay() {
	}

	static void clear() {
		quakeIn = -1;
		slideIn = -1;
		waveIn = -1;
		coming = List.of();
		Storms.pull = 0.0F;
	}

	/** (Operators) The next shock, slide and wave are due now. */
	static void now() {
		quakeIn = 0;
		slideIn = 0;
		waveIn = 0;
	}

	/** How far through its last day it is (0 to 1) with this long left (ticks), or less than nothing before that and with none falling here. */
	static float into(int left) {
		return left < 0 || left > DAY ? -1.0F : 1.0F - left / (float)DAY;
	}

	/** The wait to the next shock or slide, this far into the day. It shortens faster at first, and never to nothing. */
	static int every(float day, int first, int last) {
		return Math.round(last + (first - last) * (1.0F - day) * (1.0F - day));
	}

	/** How strong a shock is, this far into the day ({@link Magnitude}): a rumble at first, great ones only at the end. */
	static int magnitude(float day, float roll) {
		return Mth.clamp(Mth.floor(1.0F + day * 2.4F + roll * 0.9F), Magnitude.MINOR, Magnitude.GREAT);
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		float day = level.getGameRules().get(Disasters.DISASTER_DAMAGE) ? into(SkyTalk.left(level)) : -1.0F;
		float gale = day < 0.0F ? 0.0F : Mth.lerp(day, GALE_FIRST, 1.0F);
		Storms.pull += Mth.clamp(gale - Storms.pull, -GALE_STEP, GALE_STEP);
		if (day < 0.0F) {
			quakeIn = -1;
			slideIn = -1;
			waveIn = -1;
			coming = List.of();
			return;
		}
		double[] to = PowersCompat.skyLook(server);
		if (to != null) {
			Storms.pullAngle = (float)Math.atan2(to[2], to[0]);
		}
		waves(level);
		List<ServerPlayer> under = under(level);
		if (under.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		if (quakeIn < 0) {
			// (it begins with a rumble; come back to in the middle of it, the server waits its turn)
			quakeIn = day < 0.05F ? 0 : every(day, QUAKE_FIRST, QUAKE_LAST);
			slideIn = every(day, SLIDE_FIRST, SLIDE_LAST) / 2;
			waveIn = every(day, WAVE_FIRST, WAVE_LAST) / 2;
		}
		quakeIn = Math.max(0, quakeIn - EVERY);
		slideIn = Math.max(0, slideIn - EVERY);
		waveIn = Math.max(0, waveIn - EVERY);
		if (quakeIn == 0) {
			boolean still = false;
			for (ServerPlayer p : under) {
				if (Earthquakes.shaking(p.getX(), p.getZ())) {
					still = true;
				} else {
					Earthquakes.sky(level, p.position(), magnitude(day, random.nextFloat()), random);
				}
			}
			quakeIn = still ? STILL : Math.round(every(day, QUAKE_FIRST, QUAKE_LAST) * (0.8F + random.nextFloat() * 0.4F));
		}
		if (slideIn == 0) {
			for (ServerPlayer p : under) {
				if (Earthquakes.mountainous(level, p.blockPosition())) {
					Avalanches.near(level, p, Magnitude.MINOR + (random.nextFloat() < day ? 1 : 0) + (random.nextFloat() < day * day ? 1 : 0), random);
				}
			}
			slideIn = Math.round(every(day, SLIDE_FIRST, SLIDE_LAST) * (0.8F + random.nextFloat() * 0.4F));
		}
		if (waveIn == 0 && coming.isEmpty()) {
			for (ServerPlayer p : under) {
				Tsunamis.Coast coast = Tsunamis.coastNear(level, p.blockPosition());
				if (coast != null) {
					coming = new ArrayList<>(coming);
					coming.add(new Coming(p.blockPosition(), Math.min(WAVE_MOST, magnitude(day, random.nextFloat())), DRAWS));
					// (heard before it's seen: the water going out over the stones)
					level.playSound(null, coast.sea().x, coast.sea().y, coast.sea().z, SoundEvents.GENERIC_SPLASH, SoundSource.WEATHER, 6.0F, 0.3F);
				}
			}
			if (!coming.isEmpty()) {
				PowersCompat.seaDraws(level, DRAWS);
			}
			waveIn = Math.round(every(day, WAVE_FIRST, WAVE_LAST) * (0.8F + random.nextFloat() * 0.4F));
		}
	}

	/** The waves on their way set out when the sea has been back long enough. It comes in again ahead of them. */
	private static void waves(ServerLevel level) {
		if (coming.isEmpty()) {
			return;
		}
		List<Coming> left = new ArrayList<>();
		for (Coming wave : coming) {
			if (wave.in() > EVERY) {
				left.add(new Coming(wave.near(), wave.magnitude(), wave.in() - EVERY));
			} else {
				Tsunamis.toward(level, wave.near(), wave.magnitude(), 1);
			}
		}
		coming = left;
	}

	/** Whoever is under it, one for each lot of them together. */
	static List<ServerPlayer> under(ServerLevel level) {
		List<ServerPlayer> under = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.isAlive() && Stacked.realm(level, p.getY()) == Level.OVERWORLD && under.stream().noneMatch(o -> o.distanceToSqr(p) < TOGETHER * TOGETHER)) {
				under.add(p);
			}
		}
		return under;
	}
}
