package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * A heavy blow held, as everyone sees it. Andy (2026-11-30): "the hit should be held ... then firing the damage window ...
 * same attack that starts finishes". Andy (2026-12-17): charged heavies "slowly go through the whole animation when they
 * should play the start, and hold there, releasing at full speed when you let go". So the blow's own motion plays its
 * wind-up at its own pace, eases to a stop at the end of it and stays there while the key is down; let go, it runs on into
 * the blow over {@link #RELEASE} ticks, never slower than its own pace (the hold point sits at least that far from the
 * blow). Each motion keeps a clock of its own, so each asks how far behind ({@link #delay}) or how fast ({@link #rate}) it
 * should be.
 * <p>
 * Andy (2026-12-20): "all weapon's heavy attacks should raise or rear the weapon in it's wind up animation, then only
 * release and damage on release of the button. the axe in the clip ... still has the issue, but fists work this way". A
 * blow with a short wind-up (a hand axe's chop lands about 4 ticks in) used to stop at its very first tick, since the hold
 * point kept {@link #RELEASE} ticks of motion before the blow: held, it never looked raised. Now a short blow ({@link
 * #SHORT}) is held near its peak, {@link #release} ticks of its motion from the blow (one tick for the axe's chop), and
 * let go it runs on into the blow over just those ticks, at its own pace. Blows past {@link #SHORT} ticks are held as
 * before.
 */
public final class HeavyHold {
	/** This far into a swing (ticks) a key still down slows it; the end of the wind-up, as a share of the ticks to the blow. */
	public static final int CATCH = 1;
	static final float WOUND = 0.65F, WOUND_LEAST = 0.4F;
	/** Held this long (ticks) past {@link #CATCH} before it's let go, it counts as fully charged ({@link #fullyWound}). */
	static final float FULL = 40.0F;
	/** Let go as a heavy, the blow lands at most this many ticks after ({@link #release}). */
	public static final int RELEASE = 3;
	/** A blow landing this many ticks into its motion or fewer is a short one, held near its peak ({@link #release}). */
	static final int SHORT = 8;

	/**
	 * How many ticks after a heavy blow landing {@code impact} ticks into its motion is let go it lands: {@link #RELEASE} for
	 * a long blow; for a short one ({@link #SHORT}) the last third of its wind-up or so, at least one tick. Both sides read
	 * it, the server to time the blow ({@code Fighting#release}), the motion to stand where it waits ({@link Hold#wound}).
	 */
	public static int release(int impact) {
		if (impact > SHORT) {
			return RELEASE;
		}
		return Mth.clamp(Math.round(impact * (1.0F - WOUND)), 1, RELEASE);
	}
	/** The last of the wind-up (ticks of its motion) eases to a stop rather than halting dead. */
	static final float SETTLE = 2.0F;
	/** The motion goes no slower than this (a share of its pace), for the libraries that can't stand still. */
	public static final float SLOWEST = 0.001F;

	/** The swing's start (game time), the ticks from it to its blow, and when it was let go and how long until it lands (-1: held). */
	public record Hold(long start, int impact, long released, int left) {
		static final StreamCodec<ByteBuf, Hold> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Hold::start, ByteBufCodecs.VAR_INT, Hold::impact,
			ByteBufCodecs.VAR_LONG, Hold::released, ByteBufCodecs.VAR_INT, Hold::left, Hold::new);

		/** How far into its motion it is (ticks of that motion), {@code age} ticks after the swing began. */
		public float at(float age) {
			if (age <= CATCH) {
				return age;
			}
			float go = released - start;
			if (released < 0L || age <= go) {
				return held(age);
			}
			float from = at(go), since = age - go;
			return since < left ? Mth.lerp(since / left, from, impact) : impact + since - left;
		}

		/**
		 * Where the motion stops while held: the end of its wind-up, but never nearer the blow than {@link #release} ticks of
		 * it, so the let-go runs at least at its own pace. A short blow ({@link #SHORT}) waits right there, near its peak,
		 * raised, rather than back at its first tick.
		 */
		public float wound() {
			if (impact <= SHORT) {
				return Math.max((float)CATCH, impact - release(impact));
			}
			float wound = Math.min(Math.max(impact * WOUND, CATCH + WOUND_LEAST), Math.max(CATCH, impact - WOUND_LEAST));
			return Math.max((float)CATCH, Math.min(wound, impact - RELEASE));
		}

		/**
		 * Held: the wind-up plays at its own pace, then eases over its last {@link #SETTLE} ticks (taking twice that long, so
		 * it slows evenly from full pace to still) and waits at {@link #wound}.
		 */
		private float held(float age) {
			float span = wound() - CATCH, t = age - CATCH;
			float settle = Math.min(SETTLE, span), from = span - settle;
			if (t <= from) {
				return CATCH + t;
			}
			float u = Math.min(t - from, 2.0F * settle);
			return settle <= 0.0F ? CATCH + span : CATCH + from + u - u * u / (4.0F * settle);
		}
	}

	/** On a player: the heavy they hold, or just let go (till their next swing). */
	public static final AttachmentType<Hold> HOLD = AttachmentRegistry.create(JaymosPowers.id("heavy_hold"),
		builder -> builder.syncWith(Hold.CODEC, AttachmentSyncPredicate.all()));

	private HeavyHold() {
	}

	/**
	 * How many ticks behind its own clock the motion {@code who} began at {@code began} is now ({@code partial} of the way
	 * through the tick). 0 for one that isn't the held swing's. Both sides.
	 */
	public static float delay(Entity who, long began, float partial) {
		Hold hold = who.getAttached(HOLD);
		return hold == null || began < hold.start - 1L || hold.released >= 0L && began > hold.released ? 0.0F : delay(who, hold, partial);
	}

	/** {@link #delay} for a motion whose start isn't known: the swing under way. */
	public static float delay(Entity who, float partial) {
		Hold hold = who.getAttached(HOLD);
		return hold == null ? 0.0F : delay(who, hold, partial);
	}

	private static float delay(Entity who, Hold hold, float partial) {
		float age = who.level().getGameTime() - hold.start + partial;
		return age <= CATCH ? 0.0F : Math.max(0.0F, age - hold.at(age));
	}

	/** How fast the held swing's motion goes over this tick, as a share of its own pace. */
	public static float rate(Entity who) {
		Hold hold = who.getAttached(HOLD);
		if (hold == null) {
			return 1.0F;
		}
		float age = who.level().getGameTime() - hold.start;
		return Math.max(SLOWEST, hold.at(age + 1.0F) - hold.at(age));
	}

	/** Whether {@code who}'s heavy was held for a full charge ({@link #FULL}) before it was let go. */
	public static boolean fullyWound(Entity who) {
		Hold hold = who.getAttached(HOLD);
		return hold != null && hold.released >= 0L && hold.released - hold.start >= CATCH + FULL;
	}

	/** How far into its motion {@code who}'s held swing is (ticks of that motion), or null with none. */
	public static @Nullable Float at(Entity who) {
		Hold hold = who.getAttached(HOLD);
		return hold == null ? null : hold.at(who.level().getGameTime() - hold.start);
	}
}
