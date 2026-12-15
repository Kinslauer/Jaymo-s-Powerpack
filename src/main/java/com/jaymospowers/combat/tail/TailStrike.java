package com.jaymospowers.combat.tail;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's tail fighting picks, 2026-12-14) The tail's part of a tail move as it's drawn: which move, when it started,
 * how long it runs and to which side, synced to everyone ({@link #STRIKE}). Every tail renderer asks {@link #pose} for
 * what to add to its own idle swing: Kingdoms' modeled tails and the Bio-built's (by name, from its client), the
 * Warrior-born's ({@code client.power.zfighter.ZFighterTail}). Keyframes only, eased, no physics (the craft guide).
 */
public final class TailStrike {
	/** The move under way: its start (game time) from bit 16, its length in ticks in bits 8-15, the side in bit 4, the move below. */
	public static final AttachmentType<Long> STRIKE = AttachmentRegistry.create(JaymosPowers.id("tail_strike"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	private TailStrike() {
	}

	/** {@code entity}'s tail starts {@code move}, lasting {@code ticks}, swung to its left or right. Server. */
	public static void start(LivingEntity entity, TailMove move, int ticks, boolean left) {
		long packed = entity.level().getGameTime() << 16 | (long)Mth.clamp(ticks, 2, 255) << 8 | (left ? 1L : 0L) << 4 | move.ordinal();
		entity.setAttached(STRIKE, packed);
	}

	/**
	 * What {@code entity}'s tail adds to its own swing at {@code ageInTicks} (its render state's, for the frame's partial
	 * tick): {pitch of the first segment (up), yaw of every segment (to its left), how stiff the rest is held (0 to 1)},
	 * or null when no move is under way. Either side.
	 */
	public static float @Nullable [] pose(LivingEntity entity, float ageInTicks) {
		Long packed = entity.getAttached(STRIKE);
		if (packed == null) {
			return null;
		}
		long start = packed >>> 16;
		int ticks = (int)(packed >> 8 & 0xFF);
		float side = (packed >> 4 & 1) != 0 ? 1.0F : -1.0F;
		TailMove move = TailMove.values()[(int)(packed & 0xF) % TailMove.values().length];
		float t = (entity.level().getGameTime() - start + Mth.frac(ageInTicks)) / ticks;
		if (t < 0.0F || t > 1.0F) {
			return null;
		}
		float env = Mth.sin(t * Mth.PI);
		return switch (move) {
			// held out level and stiff while the body turns round under it
			case SWEEP -> new float[] {0.55F * env, side * 0.25F * Mth.sin(t * Mth.TWO_PI), 0.8F * env};
			// up over the shoulder, then whipped down and out in front
			case LASH -> new float[] {whip(t, 2.6F, 1.1F), side * 0.35F * env, 0.6F * env};
			// planted on the ground behind, stiff as a prop
			case BRACE -> new float[] {-0.9F * env, 0.0F, 0.9F * env};
			// arched over the head, then driven down
			case STAB -> new float[] {whip(t, 2.9F, 2.0F), 0.0F, 0.3F * env};
			// low and round to one side for the ankle, then drawn back
			case COIL -> new float[] {-0.4F * env, side * 1.5F * env, 0.0F};
			// low under the foe, then heaved up and over
			case THROW -> new float[] {t < 0.4F ? -0.5F * ease(t / 0.4F) : whip(t, 2.4F, 1.6F), side * 0.6F * env, 0.5F * env};
			// round to the side the blow came from
			case GUARD -> new float[] {0.4F * env, side * 1.3F * env, 0.5F * env};
			default -> null;
		};
	}

	/** A whip: up to {@code top} by 40% of the way, snapped to {@code hit} by 60% (the blow lands halfway), then back to rest. */
	private static float whip(float t, float top, float hit) {
		if (t < 0.4F) {
			return top * ease(t / 0.4F);
		}
		if (t < 0.6F) {
			return Mth.lerp((t - 0.4F) / 0.2F, top, hit);
		}
		return hit * (1.0F - ease((t - 0.6F) / 0.4F));
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}
}
