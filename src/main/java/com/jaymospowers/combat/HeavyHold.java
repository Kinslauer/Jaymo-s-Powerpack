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
 * A heavy blow held, as everyone sees it. Andy (2026-11-30): "the hit should be held, gradually getting to the end of the
 * windup animation, then firing the damage window ... same attack that starts finishes". The blow's own motion goes on
 * playing, slowed: from where it was when it was caught ({@link #CATCH}) it creeps on to the end of its wind-up over
 * {@link #CREEP} ticks and stays there; let go, it runs on into the blow. Each motion keeps a clock of its own, so each asks
 * how far behind ({@link #delay}) or how fast ({@link #rate}) it should be.
 */
public final class HeavyHold {
	/** This far into a swing (ticks) a key still down slows it; the end of the wind-up, as a share of the ticks to the blow. */
	public static final int CATCH = 1;
	static final float WOUND = 0.65F, WOUND_LEAST = 0.4F;
	/** How long it creeps on to the end of its wind-up (ticks); let go as a heavy, the blow lands this long after. */
	static final float CREEP = 40.0F;
	public static final int RELEASE = 3;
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
				float k = Mth.clamp((age - CATCH) / CREEP, 0.0F, 1.0F);
				float wound = Math.min(Math.max(impact * WOUND, CATCH + WOUND_LEAST), Math.max(CATCH, impact - WOUND_LEAST));
				return CATCH + (wound - CATCH) * k * (2.0F - k);
			}
			float from = at(go), since = age - go;
			return since < left ? Mth.lerp(since / left, from, impact) : impact + since - left;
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

	/** Whether {@code who}'s heavy was held to the very end of its wind-up ({@link #CREEP}) before it was let go. */
	public static boolean fullyWound(Entity who) {
		Hold hold = who.getAttached(HOLD);
		return hold != null && hold.released >= 0L && hold.released - hold.start >= CATCH + CREEP;
	}

	/** How far into its motion {@code who}'s held swing is (ticks of that motion), or null with none. */
	public static @Nullable Float at(Entity who) {
		Hold hold = who.getAttached(HOLD);
		return hold == null ? null : hold.at(who.level().getGameTime() - hold.start);
	}
}
