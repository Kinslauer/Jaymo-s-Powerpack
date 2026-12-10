package com.jaymoskitchen.corpse;

import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;

/**
 * Andy's pick (2026-12-10, from Ragdoll Deaths, MIT, Frostfleee): "Lava burns what touched it. Only the pixels of skin,
 * clothes and armour that were under the lava turn black, with darker rings round them, and the burn stays. Joins our
 * charred corpses: a foot dipped in lava comes out burnt, the rest untouched."
 *
 * <p>A body lying loose is looked over part by part (its head, each arm, each leg, its trunk): a part with a point under
 * lava is scorched for good, painted black on that part only (the client's {@code Dressed}, from the bits here in the
 * body's dressed number). Only the trunk going under lights the whole body and burns it away as before; a hand or a
 * foot in the lava just sizzles and comes out burnt. A body shaped as a box or a chain has no limbs to tell apart: any
 * of it under lava is its trunk.
 */
public final class Scorch {
	/** The parts, as bits (the first five are {@link CorpseEntity}'s part bits), and the trunk's. */
	public static final int HEAD = CorpseEntity.PART_HEAD, RIGHT_ARM = CorpseEntity.PART_RIGHT_ARM, LEFT_ARM = CorpseEntity.PART_LEFT_ARM,
		RIGHT_LEG = CorpseEntity.PART_RIGHT_LEG, LEFT_LEG = CorpseEntity.PART_LEFT_LEG, TRUNK = 32;
	/** Where the scorched parts sit in the body's dressed number (six bits), above the client's weathering bits. */
	public static final int SHIFT = 25, MASK = 63;
	/** How often a loose body is looked over (ticks). */
	static final int CHECK_TICKS = 5;
	/** A point this far above the lava's surface still counts as in it (it's lying in it, not over it). */
	private static final double SURFACE = 0.08;

	private Scorch() {
	}

	/** The parts of {@code body} under lava now, as bits. */
	public static int under(Level level, RagdollBody body) {
		int parts = 0;
		RagdollRig rig = body.rig;
		switch (rig.shape) {
			case HUMANOID -> {
				parts |= in(level, body, RagdollRig.HEAD) || mid(level, body, RagdollRig.NECK, RagdollRig.HEAD) ? HEAD : 0;
				parts |= in(level, body, RagdollRig.R_HAND) || mid(level, body, RagdollRig.R_SHOULDER, RagdollRig.R_HAND) ? RIGHT_ARM : 0;
				parts |= in(level, body, RagdollRig.L_HAND) || mid(level, body, RagdollRig.L_SHOULDER, RagdollRig.L_HAND) ? LEFT_ARM : 0;
				parts |= in(level, body, RagdollRig.R_FOOT) || mid(level, body, RagdollRig.R_HIP, RagdollRig.R_FOOT) ? RIGHT_LEG : 0;
				parts |= in(level, body, RagdollRig.L_FOOT) || mid(level, body, RagdollRig.L_HIP, RagdollRig.L_FOOT) ? LEFT_LEG : 0;
				parts |= in(level, body, RagdollRig.CHEST) || mid(level, body, RagdollRig.R_HIP, RagdollRig.L_HIP)
					|| mid(level, body, RagdollRig.R_SHOULDER, RagdollRig.L_SHOULDER) ? TRUNK : 0;
			}
			case QUADRUPED -> {
				// a beast's front legs are drawn as its arms (the parts it loses use the same bits)
				parts |= in(level, body, RagdollRig.SNOUT) || in(level, body, RagdollRig.MUZZLE) ? HEAD : 0;
				parts |= in(level, body, RagdollRig.FR_FOOT) || mid(level, body, RagdollRig.FRONT_RIGHT, RagdollRig.FR_FOOT) ? RIGHT_ARM : 0;
				parts |= in(level, body, RagdollRig.FL_FOOT) || mid(level, body, RagdollRig.FRONT_LEFT, RagdollRig.FL_FOOT) ? LEFT_ARM : 0;
				parts |= in(level, body, RagdollRig.BR_FOOT) || mid(level, body, RagdollRig.BACK_RIGHT, RagdollRig.BR_FOOT) ? RIGHT_LEG : 0;
				parts |= in(level, body, RagdollRig.BL_FOOT) || mid(level, body, RagdollRig.BACK_LEFT, RagdollRig.BL_FOOT) ? LEFT_LEG : 0;
				parts |= in(level, body, RagdollRig.MIDDLE) || mid(level, body, RagdollRig.FRONT_RIGHT, RagdollRig.BACK_LEFT)
					|| mid(level, body, RagdollRig.FRONT_LEFT, RagdollRig.BACK_RIGHT) ? TRUNK : 0;
			}
			default -> {
				for (int i = 0; i < body.x.length; i++) {
					if (in(level, body, i)) {
						return TRUNK;
					}
				}
			}
		}
		return parts;
	}

	/**
	 * Server, every {@link #CHECK_TICKS} on a loose body that burns: scorches the parts under lava that weren't yet, with a
	 * sizzle and a puff of smoke where each went in. Returns whether its trunk is under (the whole body is in the lava).
	 */
	static boolean tick(CorpseEntity corpse, ServerLevel level, RagdollBody body) {
		int under = under(level, body);
		int limbs = under & ~TRUNK & ~corpse.missing();
		int had = corpse.dressed() >> SHIFT & MASK;
		int fresh = limbs & ~had;
		if (fresh != 0) {
			corpse.addDressed(fresh << SHIFT);
			double[] middle = body.middle();
			level.playSound(null, middle[0], middle[1], middle[2], SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, 0.6F, 1.4F);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, middle[0], middle[1] + 0.2, middle[2], 3, 0.25, 0.1, 0.25, 0.01);
		}
		if ((under & TRUNK) != 0 && (had & TRUNK) == 0) {
			corpse.addDressed(TRUNK << SHIFT);
		}
		return (under & TRUNK) != 0;
	}

	private static boolean in(Level level, RagdollBody body, int point) {
		return point < body.x.length && lava(level, body.x[point], body.y[point], body.z[point]);
	}

	private static boolean mid(Level level, RagdollBody body, int a, int b) {
		return a < body.x.length && b < body.x.length
			&& lava(level, (body.x[a] + body.x[b]) * 0.5, (body.y[a] + body.y[b]) * 0.5, (body.z[a] + body.z[b]) * 0.5);
	}

	private static boolean lava(Level level, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y - SURFACE, z);
		FluidState fluid = level.getFluidState(pos);
		return fluid.is(FluidTags.LAVA) && y - SURFACE <= pos.getY() + fluid.getHeight(level, pos);
	}
}
