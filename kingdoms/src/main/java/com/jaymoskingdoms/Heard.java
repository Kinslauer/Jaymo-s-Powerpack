package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A happening told in the world, never as a line in chat (Andy, 2026-12-17: "assassins or any other happening that shows
 * in text like this should only ever be visible in game"). Near it, someone who's there says it aloud: a townsman shouts
 * it, a neighbour remarks on it, and a player sees their bubble or hears them. Far from it, it comes only as news, by pigeon
 * or townsman ({@link Post#news}), the way tidings already come.
 */
public final class Heard {
	/** How near a player someone has to be to remark on a thing to them. */
	public static final double NEAR = 24.0;
	/** How far a shout carries (the bubble, to players this near the one shouting). */
	public static final double SHOUT = 48.0;

	private Heard() {
	}

	/** The nearest grown, awake townsman within {@code range} of {@code at}: one who could say it; null if none. */
	public static @Nullable LivingEntity teller(ServerLevel level, Vec3 at, double range) {
		LivingEntity best = null;
		double bestD = range * range;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(range),
			e -> e.isAlive() && !e.isBaby() && !e.isSleeping() && !Assassins.is(e) && FireAlarm.townsfolk(e))) {
			double d = e.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** The nearest one within {@code range} of {@code at} shouts {@code words}; true if anyone was there to. */
	public static boolean shout(ServerLevel level, Vec3 at, double range, Component words, int color) {
		LivingEntity by = teller(level, at, range);
		if (by == null) {
			return false;
		}
		Speech.say(level, by, words.plainCopy(), color, SHOUT);
		return true;
	}

	/**
	 * A happening at {@code at}: shouted by the nearest one of the town within {@code range} of it, so the players about
	 * hear it there; with nobody there to say it, it comes later as news.
	 */
	public static void tell(ServerLevel level, Vec3 at, double range, Component words) {
		if (!shout(level, at, range, words, Speech.GOLD)) {
			Post.news(level.getServer(), words);
		}
	}

	/**
	 * Something every one of {@code players} can see or feel where they stand (the moon, the ground shaking, a storm
	 * building): whoever's beside each of them remarks on it ({@code words} for that player), once a speaker. A player
	 * alone has only what they see.
	 */
	public static void remark(ServerLevel level, Collection<ServerPlayer> players, Function<ServerPlayer, Component> words, int color) {
		List<LivingEntity> spoke = new ArrayList<>();
		for (ServerPlayer p : players) {
			if (p.level() != level) {
				continue;
			}
			LivingEntity by = teller(level, p.position(), NEAR);
			if (by == null || spoke.contains(by)) {
				continue;
			}
			spoke.add(by);
			Speech.say(level, by, words.apply(p), color, NEAR * 1.5);
		}
	}
}
