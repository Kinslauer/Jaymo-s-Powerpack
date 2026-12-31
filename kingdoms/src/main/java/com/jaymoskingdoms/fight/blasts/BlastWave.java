package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.fight.combat.Deafened;
import com.jaymoskingdoms.inhabitants.ImpalerGear;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A blast's shockwave (Andy's blast effects picks, w-lift and w-concussion; our own take on Creeper's Dislikes' ideas, which
 * is All Rights Reserved, so none of its code). Every body near a blast, standing or downed, is lifted up and thrown out
 * from it, the nearer the harder, a shell's the hardest, as far as cover lets the blast reach it. The throw is kept inside
 * the ragdoll caps (Jaymo's Kitchen's {@code MobRagdolls}: a slide of a block or two, a short hop), so nobody is sent
 * across the field. And a player right beside a big blast (a shell, TNT or bigger) is concussed for a moment: slower
 * steps, the view swaying, the eyes lagging ({@link ImpalerGear#CONCUSSION}), with their ears ringing ({@link Deafened}),
 * which is the only ringing they hear.
 * <p>From cannon, ship's gun and mangonel hits ({@code sailing.ImpactFx}) and from every vanilla explosion
 * ({@code mixin.fifth.ExplosionRingMixin}).
 */
public final class BlastWave {
	/** The wave is felt this many times the blast's size (blocks) away. */
	static final double REACH_PER_SIZE = 1.6;
	/** Its throw out and its lift at the blast for a force of 1 (blocks a tick), falling off to nothing at its reach. */
	static final double OUT = 0.35, LIFT = 0.4;
	/** The most it adds along the ground and up (blocks a tick): the ragdoll caps (Kitchen's MAX_CARRY is 0.45). */
	static final double MOST_OUT = 0.45, MOST_LIFT = 0.45;
	/** Nobody leaves the blast faster than this upward (blocks a tick), whatever else pushed them: a hop, not a launch. */
	static final double MOST_UP = 0.6;
	/** A blast this big (radius; TNT is 4) or bigger concusses; within this many times its size. */
	public static final float BIG = 4.0F;
	static final double CONCUSS_PER_SIZE = 1.1;
	/** How long the concussion lasts (ticks): at the edge of its reach, and right at the blast. */
	static final int CONCUSS_SHORTEST = 40, CONCUSS_LONGEST = 110;
	/** Vanilla explosions smaller than this (a wind charge, a ghast's fireball) throw their own way. */
	static final float SMALLEST = 2.0F;

	private BlastWave() {
	}

	/** A vanilla explosion went off: its wave, after its own knockback (which already throws out, so this only lifts). */
	public static void explosion(ServerExplosion explosion) {
		if (explosion.radius() < SMALLEST || com.jaymoskingdoms.sailing.Bombardment.underwater(explosion.level(),
			net.minecraft.core.BlockPos.containing(explosion.center()))) {
			return;
		}
		wave(explosion.level(), explosion.center(), explosion.radius(), 1.0F, 0.0, explosion.radius() >= BIG);
	}

	/**
	 * A blast of {@code size} (blocks) at {@code at}: every body within reach is lifted ({@code force} times {@link #LIFT})
	 * and thrown out ({@code out} times {@link #OUT}), weaker with distance and behind cover; {@code big}: players close by
	 * are concussed.
	 */
	public static void wave(ServerLevel level, Vec3 at, double size, float force, double out, boolean big) {
		if (force <= 0.0F || size <= 0.0) {
			return;
		}
		double reach = size * REACH_PER_SIZE, concuss = size * CONCUSS_PER_SIZE;
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach),
			e -> e.isAlive() && !e.isSpectator() && !e.isPassenger())) {
			if (body instanceof Player p && p.isCreative() && p.getAbilities().flying) {
				continue;
			}
			double d = body.position().distanceTo(at);
			if (d > reach) {
				continue;
			}
			float seen = ServerExplosion.getSeenPercent(at, body);
			if (seen <= 0.0F) {
				continue;
			}
			double share = (1.0 - d / reach) * seen;
			double resist = 1.0 - net.minecraft.util.Mth.clamp(body.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
			if (resist > 0.0) {
				Vec3 away = new Vec3(body.getX() - at.x, 0.0, body.getZ() - at.z);
				double flat = Math.min(MOST_OUT, OUT * out * share * resist);
				Vec3 push = away.lengthSqr() > 1.0E-4 ? away.normalize().scale(flat) : Vec3.ZERO;
				double lift = Math.min(MOST_LIFT, LIFT * force * share * resist);
				Vec3 v = body.getDeltaMovement().add(push.x, lift, push.z);
				body.setDeltaMovement(v.x, Math.min(MOST_UP, v.y), v.z);
				body.syncVelocity = true;
			}
			if (big && body instanceof ServerPlayer player && d <= concuss && seen > 0.3F && ImpalerGear.CONCUSSION != null) {
				int ticks = (int) (CONCUSS_SHORTEST + (CONCUSS_LONGEST - CONCUSS_SHORTEST) * (1.0 - d / concuss));
				player.addEffect(new MobEffectInstance(ImpalerGear.CONCUSSION, ticks, 0, false, false, true));
				// its ringing is the blast's deafness: at least as long as the concussion
				Deafened.ring(player, ticks);
			}
		}
	}
}
