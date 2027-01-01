package com.jaymoskitchen.corpse;

import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Dege (2026-12-21): "When humanoids burn the flesh should fall and burn off, eventually leaving the bare charred
 * skeleton." A person's body ({@link #person}) that burns loses its flesh a part at a time: its arms and legs first, in an
 * order of its own, then its head, then its trunk, each at its share of the burn ({@link #AT}). As each part goes, burning
 * flesh drops off it with a hiss and a burst of smoke. The parts gone are {@link CorpseEntity#burnedOff()} (the bits of
 * {@link CorpseEntity#missing()}, and {@link #TRUNK}), synced to clients: Jaymo's Powers draws the charred bones there in
 * place of the flesh (its {@code Bones}); alone, Kitchen draws the body whole as it chars. Burned through, it isn't left as
 * an ashen body: its flesh's ash falls round its charred skeleton, which burns on to ash itself ({@link CharredBones#burn}).
 * <p>
 * A part the body had already lost burns off nothing. A body put out keeps the parts already gone, and goes on from them
 * if it catches again.
 */
public final class FleshBurn {
	/** The trunk's bit, beside the five part bits (Powers' {@code Vaporize#SINGED_TRUNK}, Kitchen's {@link Scorch#TRUNK}). */
	public static final int TRUNK = Scorch.TRUNK;
	/** The four limbs, burned off first in an order picked from the body's pose seed. */
	private static final int[] LIMBS = {CorpseEntity.PART_RIGHT_ARM, CorpseEntity.PART_LEFT_ARM, CorpseEntity.PART_RIGHT_LEG,
		CorpseEntity.PART_LEFT_LEG};
	/**
	 * The share of the burn ({@code burnTicks / burnEnd}) by which each next part's flesh has fallen: the four limbs, the
	 * head, the trunk. The trunk goes well before the end, so the bare bones burn a while before the ashes settle.
	 */
	static final float[] AT = {0.18F, 0.28F, 0.38F, 0.48F, 0.62F, 0.78F};
	/** Burning bits of flesh dropped as a part goes, and puffs of smoke. */
	static final int FLESH_BITS = 6, CHAR_BITS = 4, SMOKE = 4;

	private FleshBurn() {
	}

	/** Whether {@code corpse}'s flesh burns off its bones: a person's body (anything built like one), not bones already. */
	public static boolean person(CorpseEntity corpse) {
		if (corpse.kind() == CorpseKind.SKELETON || corpse.isMachine() || CharredBones.is(corpse)) {
			return false;
		}
		EntityType<?> type = corpse.isPlayerCorpse() ? EntityTypes.PLAYER : corpse.sourceType();
		return type != null && (type == EntityTypes.PLAYER || type.builtInRegistryHolder().is(CharredBones.PEOPLE));
	}

	/** The parts {@code corpse} has burned off by {@code share} of its burn (0 to 1), in its own order. */
	static int burnedBy(CorpseEntity corpse, float share) {
		int[] order = order(corpse.poseSeed());
		int mask = 0;
		for (int i = 0; i < order.length && share >= AT[i]; i++) {
			mask |= order[i];
		}
		return mask & ~corpse.missing();
	}

	/** The limbs in the order {@code seed} burns them, then the head, then the trunk. */
	private static int[] order(int seed) {
		int[] limbs = LIMBS.clone();
		java.util.Random random = new java.util.Random(seed * 31L + 7L);
		for (int i = limbs.length - 1; i > 0; i--) {
			int j = random.nextInt(i + 1);
			int swap = limbs[i];
			limbs[i] = limbs[j];
			limbs[j] = swap;
		}
		return new int[] {limbs[0], limbs[1], limbs[2], limbs[3], CorpseEntity.PART_HEAD, TRUNK};
	}

	/**
	 * Server, each tick {@code corpse} burns ({@code share} of the way through): the parts whose time has come lose their
	 * flesh, each with its bits of flesh falling and smoke where it was.
	 */
	static void tick(CorpseEntity corpse, ServerLevel level, float share) {
		if (!person(corpse)) {
			return;
		}
		int had = corpse.burnedOff();
		int now = burnedBy(corpse, share) | had;
		int fresh = now & ~had;
		if (fresh == 0) {
			return;
		}
		corpse.setBurnedOff(now);
		RagdollBody body = corpse.physicsBody();
		for (int bit = 1; bit <= TRUNK; bit <<= 1) {
			if ((fresh & bit) != 0) {
				fall(corpse, level, body, bit);
			}
		}
	}

	/** The flesh of part {@code bit} drops away burning where the part lies. */
	private static void fall(CorpseEntity corpse, ServerLevel level, @Nullable RagdollBody body, int bit) {
		double[] at = where(corpse, body, bit);
		double x = at[0], y = at[1] + 0.1, z = at[2];
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.ROTTEN_FLESH), x, y, z, FLESH_BITS, 0.12, 0.05, 0.12, 0.06);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.CHARCOAL), x, y, z, CHAR_BITS, 0.12, 0.05, 0.12, 0.05);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 0.1, z, SMOKE, 0.15, 0.1, 0.15, 0.02);
		level.sendParticles(ParticleTypes.FLAME, x, y, z, SMOKE, 0.12, 0.08, 0.12, 0.02);
		level.playSound(null, x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.35F, 1.6F + level.getRandom().nextFloat() * 0.3F);
	}

	/** Where part {@code bit} of {@code corpse} lies: the middle of the limb (or the head, or the chest) as it lies now. */
	private static double[] where(CorpseEntity corpse, @Nullable RagdollBody body, int bit) {
		if (body != null && body.rig.shape == RagdollRig.Shape.HUMANOID) {
			int end = bit == TRUNK ? RagdollRig.CHEST : body.rig.partPoint(bit);
			int root = switch (bit) {
				case CorpseEntity.PART_RIGHT_ARM -> RagdollRig.R_SHOULDER;
				case CorpseEntity.PART_LEFT_ARM -> RagdollRig.L_SHOULDER;
				case CorpseEntity.PART_RIGHT_LEG -> RagdollRig.R_HIP;
				case CorpseEntity.PART_LEFT_LEG -> RagdollRig.L_HIP;
				default -> end;
			};
			if (end >= 0 && end < body.x.length && root < body.x.length) {
				return new double[] {(body.x[end] + body.x[root]) * 0.5, (body.y[end] + body.y[root]) * 0.5,
					(body.z[end] + body.z[root]) * 0.5};
			}
		}
		return new double[] {corpse.getX(), corpse.getY(), corpse.getZ()};
	}
}
