package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * Knock and chase: a combo finisher sends the foe flying and opens a brief chase window. Pressing B while the foe is
 * airborne flashes ahead of its trajectory to intercept and strike it again (up to {@link #MAX_CHASES} chases, each
 * faster and harder). The player can also chase in flight and catch the foe with the air grab ({@link ZFighterGrab#airCatch})
 * for an alternate slam finisher.
 */
final class ZFighterChase {
	static final int MAX_CHASES = 3;
	static final int WINDOW_TICKS = 50;
	static final double CHASE_RANGE = 28.0;
	static final float CHASE_KI = 8.0F;
	/** Extra air-catch reach when grabbing a chased foe mid-flight. */
	static final double GRAB_REACH_BONUS = 1.5;
	/** Ticks before the next B chase can fire (shorter each chase so chains accelerate). */
	private static final int[] LOCKOUT_TICKS = {8, 4, 0};
	/** How many ticks ahead along the foe's velocity to intercept. */
	private static final double[] LEAD_TICKS = {3.0, 2.0, 1.5};
	/** Damage share of strike fists per chase hit. */
	private static final float[] CHASE_DAMAGE = {0.85F, 1.05F, 1.3F};
	/** Knockback on chases 1 and 2 to keep the foe airborne for another chase or a flight grab. */
	private static final double[] CHASE_PUSH = {1.55, 1.85};
	private static final double[] CHASE_LIFT = {0.48, 0.52};
	/** Third chase spikes the foe downward and away into the ground or wall. */
	private static final double FINAL_PUSH = 1.9;
	private static final double FINAL_SPIKE_Y = -0.85;
	private static final float FINAL_SLAM_SHARE = 1.0F;

	private static final class Window {
		final UUID foe;
		long until;
		long nextAt;
		int chases;

		Window(UUID foe, long until, long nextAt) {
			this.foe = foe;
			this.until = until;
			this.nextAt = nextAt;
		}
	}

	private static final Map<UUID, Window> WINDOWS = new HashMap<>();

	private ZFighterChase() {
	}

	/** Opens a chase window for {@code foe}, knocked flying by {@code player}'s combo finisher. */
	static void opened(ServerPlayer player, LivingEntity foe) {
		if (!Powers.has(player, ZFighterPower.INSTANCE) || ZFighterLineage.ape(player) || foe == null || !foe.isAlive() || foe == player) {
			return;
		}
		long now = player.level().getGameTime();
		WINDOWS.put(player.getUUID(), new Window(foe.getUUID(), now + WINDOW_TICKS, now + 2));
	}

	static void tick(ServerPlayer player) {
		Window window = WINDOWS.get(player.getUUID());
		if (window == null) {
			return;
		}
		ServerLevel level = player.level();
		if (level.getGameTime() >= window.until) {
			WINDOWS.remove(player.getUUID());
			return;
		}
		if (!(level.getEntity(window.foe) instanceof LivingEntity foe) || !foe.isAlive() || foe.level() != level) {
			WINDOWS.remove(player.getUUID());
		}
	}

	static void drop(ServerPlayer player) {
		WINDOWS.remove(player.getUUID());
	}

	static void clear() {
		WINDOWS.clear();
	}

	/** True while {@code player} is mid-air in an active chase chain (keeps server anti-float checks quiet). */
	static boolean active(ServerPlayer player) {
		Window window = WINDOWS.get(player.getUUID());
		return window != null && window.chases > 0 && player.level().getGameTime() < window.until;
	}

	/** True when {@code foe} is the target of {@code player}'s open chase window. */
	static boolean isChasing(ServerPlayer player, LivingEntity foe) {
		Window window = WINDOWS.get(player.getUUID());
		return window != null && window.foe.equals(foe.getUUID()) && player.level().getGameTime() < window.until;
	}

	/**
	 * Consumes an open chase window when the player catches the launched foe with a flight grab. Returns how many B chases
	 * had already landed (0..2), or -1 if this foe was not being chased.
	 */
	static int consumeForGrab(ServerPlayer player, LivingEntity foe) {
		Window window = WINDOWS.get(player.getUUID());
		if (window == null || !window.foe.equals(foe.getUUID()) || player.level().getGameTime() >= window.until) {
			return -1;
		}
		WINDOWS.remove(player.getUUID());
		return window.chases;
	}

	/**
	 * B pressed: if a launched foe is airborne in the chase window, flash to intercept it and strike again.
	 * Returns true if the press was handled as a chase (even if waiting on lockout or out of ki).
	 */
	static boolean intercept(ServerPlayer player, ZFighterPower.Live live) {
		if (player.getLastClientInput().backward()) {
			return false;
		}
		Window window = WINDOWS.get(player.getUUID());
		if (window == null) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now >= window.until || window.chases >= MAX_CHASES) {
			WINDOWS.remove(player.getUUID());
			return false;
		}
		if (!(level.getEntity(window.foe) instanceof LivingEntity foe) || !foe.isAlive() || foe.level() != level || foe.isSpectator()) {
			WINDOWS.remove(player.getUUID());
			return false;
		}
		if (!airborne(foe) || player.distanceTo(foe) > CHASE_RANGE) {
			return false;
		}
		if (now < window.nextAt) {
			return true;
		}
		int hit = window.chases;
		Vec3 start = player.position();
		Vec3 dest = findInterceptSpot(player, foe, hit);
		if (dest == null) {
			return false;
		}
		if (!ZFighterPower.spend(player, live, CHASE_KI)) {
			return true;
		}

		Vec3 toFoe = foe.getEyePosition().subtract(dest.add(0.0, player.getEyeHeight(), 0.0));
		float yaw = (float) (Mth.atan2(toFoe.z, toFoe.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) (-Mth.atan2(toFoe.y, Math.sqrt(toFoe.x * toFoe.x + toFoe.z * toFoe.z)) * Mth.RAD_TO_DEG);

		ParticleOptions image = ZFighterPower.dust(live);
		for (double h = 0.1; h < player.getBbHeight(); h += 0.35) {
			level.sendParticles(image, true, false, start.x, start.y + h, start.z, 3, 0.15, 0.05, 0.15, 0.0);
		}
		level.sendParticles(ParticleTypes.POOF, true, false, start.x, start.y + 1.0, start.z, 5, 0.2, 0.4, 0.2, 0.02);
		level.playSound(null, start.x, start.y, start.z, SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.75F, 1.6F + hit * 0.25F);

		live.stepUntil = now + 24;
		player.teleportTo(level, dest.x, dest.y, dest.z, Set.of(), yaw, pitch, false);
		player.resetFallDistance();
		player.setDeltaMovement(0.0, 0.16, 0.0);
		player.syncVelocity = true;

		double fists = ZFighterTraining.strikeFists(player);
		float damage = Math.min((float) fists * CHASE_DAMAGE[hit], ZFighterBattle.punchCap(player));
		foe.setInvulnerableTime(0);
		foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
		player.swing(hit % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);

		Vec3 at = foe.getBoundingBox().getCenter();
		Vec3 knock = foe.position().subtract(dest).multiply(1.0, 0.0, 1.0);
		if (knock.lengthSqr() < 1.0E-4) {
			knock = Vec3.directionFromRotation(0.0F, yaw);
		} else {
			knock = knock.normalize();
		}
		boolean last = hit == MAX_CHASES - 1;
		if (last) {
			foe.setDeltaMovement(knock.x * FINAL_PUSH, FINAL_SPIKE_Y, knock.z * FINAL_PUSH);
			foe.syncVelocity = true;
			ZFighterImpact.launched(foe, player, (float) fists * FINAL_SLAM_SHARE);
			ZFighterSenses.impactFrame(level, at);
			level.sendParticles(ParticleTypes.EXPLOSION, true, false, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		} else {
			foe.setDeltaMovement(Vec3.ZERO);
			ZFighterKi.push(foe, knock, CHASE_PUSH[hit], CHASE_LIFT[hit]);
			ZFighterImpact.launched(foe, player, (float) fists * ZFighterCombo.SLAM_SHARE);
		}

		level.sendParticles(image, true, false, at.x, at.y, at.z, 12 + hit * 5, 0.3, 0.3, 0.3, 0.18);
		level.sendParticles(ParticleTypes.CRIT, true, false, at.x, at.y, at.z, 8 + hit * 4, 0.25, 0.25, 0.25, 0.3);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.85F + hit * 0.2F);
		if (last) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, 1.4F);
		}
		Shakes.felt(player, at, 12.0, 0.35F + hit * 0.2F, 6);
		if (!player.isCreative()) {
			player.causeFoodExhaustion(0.4F);
		}

		window.chases++;
		window.until = now + WINDOW_TICKS;
		window.nextAt = now + LOCKOUT_TICKS[hit];
		if (window.chases >= MAX_CHASES || !foe.isAlive()) {
			WINDOWS.remove(player.getUUID());
			ZFighterPower.cooldown(player, ZFighterState.STEP, ZFighterKi.STEP_COOLDOWN);
		}
		return true;
	}

	private static boolean airborne(LivingEntity foe) {
		return !foe.onGround() && !foe.isInWater() || foe.getDeltaMovement().y > 0.08;
	}

	private static Vec3 findInterceptSpot(ServerPlayer player, LivingEntity foe, int hit) {
		Vec3 vel = foe.getDeltaMovement();
		Vec3 lead = vel.scale(LEAD_TICKS[hit]);
		if (lead.lengthSqr() > 6.25) {
			lead = lead.normalize().scale(2.5);
		}
		Vec3 predicted = foe.position().add(lead);
		Vec3 dir = vel.horizontalDistanceSqr() > 0.01 ? new Vec3(vel.x, 0.0, vel.z).normalize()
			: foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (dir.lengthSqr() < 1.0E-4) {
			dir = Vec3.directionFromRotation(0.0F, player.getYRot());
		} else {
			dir = dir.normalize();
		}
		double gap = foe.getBbWidth() * 0.5 + 1.0;
		for (Vec3 candidate : new Vec3[] {
			predicted.add(dir.scale(gap)),
			foe.position().add(dir.scale(gap)),
			foe.position().subtract(dir.scale(gap)),
			foe.position().add(0.0, foe.getBbHeight() + 0.3, 0.0)
		}) {
			if (player.level().noCollision(player, player.getBoundingBox().move(candidate.subtract(player.position())))) {
				return candidate;
			}
		}
		return null;
	}
}
