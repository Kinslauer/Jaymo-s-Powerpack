package com.jaymoskitchen.snow.util;

import com.jaymoskitchen.ragdoll.LivingRagdolls;
import com.jaymoskitchen.ragdoll.MobRagdolls;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How hard snow hits (Andy's pick): a hand-sized ball only stings, as the game's own snowballs do here; a big one hurts by
 * its size and floors whoever it hits, but snow never kills.
 */
public final class SnowBlow {
	/** What a hand-sized ball does, soft and packed (half hearts). */
	public static final float STING = 1.0F, PACKED_STING = 2.0F;
	/** A ball this big or bigger knocks people off their feet when it bowls into them or bursts on them. */
	public static final float FLOORS_FROM = 1.2F;
	/** What a body is always left with (half hearts). */
	private static final float LEFT = 1.0F;

	/** Whoever a snowball is landing on just now: {@link #least} keeps them that last half heart, whatever else weighs in on the blow. */
	private static @Nullable LivingEntity landingOn;

	private SnowBlow() {
	}

	/** Hurts {@code target} by {@code damage}, never past their last half heart. */
	public static void hurt(ServerLevel level, LivingEntity target, DamageSource source, float damage) {
		float most = target.getHealth() + target.getAbsorptionAmount() - LEFT;
		// (a body at its last half heart still feels it land: the knock and the flinch, for nothing)
		LivingEntity before = landingOn;
		landingOn = target;
		try {
			target.hurtServer(level, source, Math.max(0.0F, Math.min(damage, most)));
		} finally {
			landingOn = before;
		}
	}

	/**
	 * {@code health}, as {@code body} is about to be given it: never under half a heart while a snowball is landing on them.
	 * (A head counts double under Jaymo's Powers, and that's reckoned after {@link #hurt} has said how much it may do.)
	 */
	public static float least(LivingEntity body, float health) {
		return body == landingOn ? Math.max(health, Math.min(body.getHealth(), LEFT)) : health;
	}

	/** Knocks {@code target} off their feet along {@code dir} (flat, any length), harder the bigger the ball; they get up with weight. */
	public static void floor(LivingEntity target, Vec3 dir, float size) {
		if (size < FLOORS_FROM || !target.isAlive()) {
			return;
		}
		Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		double push = Math.min(0.9, 0.2 + size * 0.12);
		if (target instanceof ServerPlayer player) {
			if (LivingRagdolls.floors(player, LivingRagdolls.SURE_FLOOR_CHANCE)) {
				LivingRagdolls.knock(player, flat.x * push, 0.25, flat.z * push);
			}
		} else if (target instanceof Mob mob) {
			MobRagdolls.thrown(mob, flat.x * push, 0.25, flat.z * push);
		}
	}
}
