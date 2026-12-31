package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.PowersCompat;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * People read the side your blow comes from (Andy, 2026-12-18, of KingdomCome: Combat - Continue, pick n1: "their habits now
 * pick sides, and parry chances follow the match and your repetition"). A person holding a guard line holds its weapon on a
 * side too (Powers' {@code Sides}: high up, low down, the middle on its left or right; each blow it throws comes from a side
 * and flips it). Its parry ({@link MobParry}) goes by how its guard meets your blow:
 * <ul>
 * <li>Facing your blow's side: as ever ({@link #MATCHED}); a side beside it {@link #BESIDE} as often; the opposite side
 * {@link #OPPOSITE} as often (their numbers). A small shield faces any side but the opposite, a great shield or a poleaxe
 * every side.</li>
 * <li>Throw from the same side again and again and it reads you: each blow from the side the last came from adds
 * {@link #PRESSURE_STEP} to its odds, up to {@link #PRESSURE_MOST}, fading {@link #PRESSURE_FADE} a tick; a blow from another
 * side starts it over.</li>
 * </ul>
 * Who moves its middle side to cover yours, and when, goes by its fight skill and its habits ({@link NpcGuardLines}).
 */
final class NpcSides {
	/** Its parry odds by how its guard meets your blow's side. */
	static final float MATCHED = 1.0F, BESIDE = 0.7F, OPPOSITE = 0.1F;
	/** Reading a repeated side: added a blow, the most, and faded a tick. */
	static final float PRESSURE_STEP = 0.07F, PRESSURE_MOST = 0.45F, PRESSURE_FADE = 0.0025F;

	private static final class Read {
		int side = Integer.MIN_VALUE;
		float pressure;
		long at;
	}

	private static final Map<Mob, Read> READS = new WeakHashMap<>();

	private NpcSides() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> READS.clear());
	}

	/** {@link MobParry}: {@code attacker}'s blow is coming at {@code mob}: one more from the same side, or from a new one. */
	static void blowAt(Mob mob, LivingEntity attacker, long now) {
		int side = PowersCompat.sideAgainst(mob, attacker);
		if (side == Integer.MIN_VALUE) {
			return;
		}
		Read read = READS.computeIfAbsent(mob, m -> new Read());
		float faded = faded(read, now);
		read.pressure = side == read.side ? Math.min(PRESSURE_MOST, faded + PRESSURE_STEP) : 0.0F;
		read.side = side;
		read.at = now;
	}

	/** How far {@code mob} has read the side you keep throwing from (0 to {@link #PRESSURE_MOST}). */
	static float pressure(Mob mob, long now) {
		Read read = READS.get(mob);
		return read == null ? 0.0F : faded(read, now);
	}

	private static float faded(Read read, long now) {
		return Math.max(0.0F, read.pressure - PRESSURE_FADE * Math.max(0L, now - read.at));
	}

	/** {@link #MATCHED}, {@link #BESIDE} or {@link #OPPOSITE} for how {@code mob}'s guard meets {@code attacker}'s blow (matched without Powers). */
	static float share(Mob mob, LivingEntity attacker) {
		int match = PowersCompat.sideMatch(mob, attacker);
		return match == Integer.MIN_VALUE || match > 0 ? MATCHED : match < 0 ? OPPOSITE : BESIDE;
	}
}
