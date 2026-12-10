package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.corpse.CorpseEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Blasts throw the dead (Andy, 2026-12-10: "keep the blast throws"): as in Ragdoll Deaths (Frostfleee, MIT: its
 * DeathBlow and Blasts), every part of a body is thrown away from the blast, harder the closer it is, so the parts nearer
 * it fly faster and the body tumbles; a block between a part and the blast shelters it. A mob killed by the blast is
 * thrown hardest (about 35 blocks from the very centre, 10 to 15 from the blast's own radius); a body already lying
 * near one is thrown as the game throws the living; a wind charge's burst only pushes. A heavy body goes less far.
 * Only the dead: the living, limp or not, keep the knockback caps (Andy's "super knockback" ruling).
 */
public final class BlastThrows {
	private BlastThrows() {
	}

	/**
	 * A blast's push on the one it kills, right at it and at the edge of its reach (blocks a second), falling off as
	 * closeness to this power. Ragdoll Deaths pushes 34 to 4 in a straight line; our bodies grip the ground and tumble
	 * more, so these are set to throw as far as theirs go in tools/ragdoll_sim: about 35 blocks from a blast at the feet,
	 * about 10 to 15 from one at the blast's radius.
	 */
	static final double DEATH_PUSH = 58.0, DEATH_EDGE_PUSH = 4.0, DEATH_CURVE = 1.6;
	/** How much of the way a killing blast throws goes upward on top of away from it. */
	static final double DEATH_LIFT = 0.55;
	/** A blast's push on a body already lying there, at its centre (blocks a second), and its lift; a wind charge's. */
	static final double LYING_PUSH = 20.0, LYING_LIFT = 0.35, WIND_PUSH = 24.0, WIND_LIFT = 0.7;
	/** A blast reaches this many times its radius (the game hurts and knocks back that far). */
	static final double REACH = 2.0;
	/** A part with a block between it and the blast keeps this much of the push. */
	static final double SHELTERED = 0.12;
	/** How far above a lying part its push is aimed from (the game aims it from a mob's eyes): a blast on top lifts it. */
	static final double EYE = 0.6;
	/** A body this big (a zombie's standing box) or smaller is thrown the full way; a bigger one less, as the root of its bulk. */
	static final double FULL_BULK = 0.6 * 0.6 * 1.95;

	/** A blast that just went off, kept for a tick or two so the deaths it caused are thrown by it. */
	private record Blast(ServerLevel level, Vec3 centre, double reach, boolean wind, long tick) {
	}

	private static final List<Blast> RECENT = new ArrayList<>();

	/** An explosion or a wind charge's burst goes off (ServerExplosion, before it hurts anything). */
	public static void exploded(ServerLevel level, Vec3 centre, float radius, @Nullable Entity direct) {
		boolean wind = direct != null && BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType()).getPath().contains("wind_charge");
		double reach = Math.max(0.5, radius * REACH);
		long now = level.getGameTime();
		synchronized (RECENT) {
			RECENT.removeIf(b -> now - b.tick > 2 || b.level != level && b.level.getGameTime() - b.tick > 2);
			if (RECENT.size() < 64) {
				RECENT.add(new Blast(level, centre, reach, wind, now));
			}
		}
		AABB around = new AABB(centre, centre).inflate(reach);
		for (CorpseEntity corpse : level.getEntitiesOfClass(CorpseEntity.class, around)) {
			RagdollBody body = corpse.physicsBody();
			if (body == null || corpse.tickCount < 1) {
				// carried, slung, in a cart; or made this tick (the blast that killed it throws it as it's made)
				continue;
			}
			throwBody(level, body, centre, reach, wind ? WIND_PUSH : LYING_PUSH, 0.0, 1.0, wind ? WIND_LIFT : LYING_LIFT, true, corpse,
				corpse.getRandom());
		}
	}

	/** Whether {@code mob} was just killed by a blast this side has seen go off. */
	public static boolean killedByBlast(LivingEntity mob) {
		return blastFor(mob) != null;
	}

	private static @Nullable Blast blastFor(LivingEntity mob) {
		DamageSource last = mob.getLastDamageSource();
		if (last == null || !last.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) || !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		long now = level.getGameTime();
		Vec3 middle = mob.getBoundingBox().getCenter();
		Blast best = null;
		double nearest = Double.MAX_VALUE;
		synchronized (RECENT) {
			for (Blast b : RECENT) {
				double d = b.centre.distanceTo(middle);
				if (b.level == level && now - b.tick <= 1 && !b.wind && d < b.reach + mob.getBbWidth() && d < nearest) {
					best = b;
					nearest = d;
				}
			}
		}
		return best;
	}

	/**
	 * A mob the blast killed: its new body is thrown hard, part by part. False (nothing done) if no blast this side saw
	 * killed it.
	 */
	public static boolean deathThrow(LivingEntity mob, RagdollBody body) {
		Blast blast = blastFor(mob);
		if (blast == null) {
			return false;
		}
		body.setSpeed(0.0, 0.0, 0.0);
		throwBody(blast.level, body, blast.centre, blast.reach, DEATH_PUSH, DEATH_EDGE_PUSH, DEATH_CURVE, DEATH_LIFT, false, mob, mob.getRandom());
		return true;
	}

	/**
	 * Throws each of the body's points away from {@code centre}: {@code push} at the centre falling to {@code edge} at
	 * {@code reach} (blocks a second; as closeness to the power {@code curve}), sheltered behind blocks, less for a big body.
	 */
	static void throwBody(ServerLevel level, RagdollBody body, Vec3 centre, double reach, double push, double edge, double curve, double lift,
		boolean eye, Entity self, RandomSource random) {
		RagdollRig rig = body.rig;
		double bulk = Math.max(0.01, rig.width * rig.width * rig.height);
		double heavy = Math.min(1.0, Math.sqrt(FULL_BULK / bulk));
		for (int i = 0; i < rig.count; i++) {
			double x = body.x[i], y = body.y[i], z = body.z[i];
			if (Double.isNaN(x)) {
				continue;
			}
			Vec3 at = new Vec3(x, y, z);
			double dx = x - centre.x, dy = y - centre.y, dz = z - centre.z;
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double closeness = Math.clamp(1.0 - d / reach, 0.0, 1.0);
			if (closeness <= 0.0 && edge <= 0.0) {
				continue;
			}
			if (d > reach) {
				continue;
			}
			HitResult wall = level.clip(new ClipContext(centre, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, self));
			boolean blocked = wall.getType() != HitResult.Type.MISS && wall.getLocation().distanceTo(centre) < d - 0.3;
			double speed = (edge + (push - edge) * Math.pow(closeness, curve)) * heavy * (blocked ? SHELTERED : 1.0);
			if (eye) {
				dy += EYE;
			}
			double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (length < 1.0E-3) {
				dx = 0.0;
				dy = 1.0;
				dz = 0.0;
			} else {
				dx /= length;
				dy /= length;
				dz /= length;
			}
			dy += lift;
			double way = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double share = (0.9 + 0.2 * random.nextDouble()) * speed / way / 20.0;
			body.shovePoint(i, dx * share, dy * share, dz * share);
		}
	}
}
