package com.jaymospowers.rig;

import com.jaymospowers.core.fx.LandingFx;
import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The one-knee landing: a fall that would have hurt (from {@link #MIN_FALL_DAMAGE} up) is caught by a full set with
 * charge to spare ({@link #COST}). The wearer drops to one knee, fist on the ground (client {@code RigPose}, move
 * {@link RigMoves#KNEE}, drawn as the nanites' landing is), the pack's landing look plays in the Rig's flame
 * ({@link LandingFx}: cracks, a shockwave ring, dust, a shake), and what stands close is thrown back and hurt a little.
 */
public final class RigLanding {
	/** A fall's damage that is caught with a landing (7 blocks is about 4), and what the catch costs in charge. */
	static final float MIN_FALL_DAMAGE = 4.0F;
	static final int COST = 40;
	/** The shockwave: how far it hurts and throws (blocks), the damage (up with the fall, capped) and the throw. */
	static final double SHOCK_RADIUS = 3.5, KNOCKBACK = 0.9;
	static final float SHOCK_DAMAGE_SHARE = 0.5F, SHOCK_DAMAGE_MAX = 8.0F;
	/** How big the landing looks ({@link LandingFx}): the fall damage at which it is as big as it gets. */
	static final float FULL_LOOK_DAMAGE = 20.0F;

	private RigLanding() {
	}

	/** Whether this fall is caught (and the landing played); true cancels the damage. Server. */
	static boolean catches(ServerPlayer player, float damage) {
		if (damage < MIN_FALL_DAMAGE || !Rig.fullSet(player) || Rig.core(player).isEmpty() || !Rig.spend(player, COST)) {
			return false;
		}
		land(player, damage);
		return true;
	}

	private static void land(ServerPlayer player, float damage) {
		ServerLevel level = player.level();
		Vec3 at = player.position();
		RigMoves.start(player, RigMoves.KNEE);
		// the pack's one landing look (cracks, shockwave ring, dust, shake), in the Rig's flame; the Rig's own blast on top
		LandingFx.land(player, Mth.clamp((damage - MIN_FALL_DAMAGE) / (FULL_LOOK_DAMAGE - MIN_FALL_DAMAGE), 0.0F, 1.0F), RigFinish.fx(player, RigActives.FLAME_COLOR));
		MagicFx.blast(level, at.add(0.0, 0.3, 0.0), 1.2F, RigFinish.fx(player, RigActives.FLAME_HOT));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.6F, 1.4F);
		float shock = Math.min(SHOCK_DAMAGE_MAX, damage * SHOCK_DAMAGE_SHARE);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SHOCK_RADIUS), e -> e != player && e.isAlive())) {
			near.hurtServer(level, level.damageSources().playerAttack(player), shock);
			Vec3 away = near.position().subtract(at);
			near.knockback(KNOCKBACK, -away.x, -away.z, level.damageSources().playerAttack(player), shock);
			near.syncVelocity = true;
		}
	}
}
