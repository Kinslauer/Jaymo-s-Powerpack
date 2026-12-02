package com.jaymospowers.power.smoke;

import com.jaymospowers.core.Powers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Fighting from inside your smoke (Andy's picks, 2026-12-02).
 * <ul>
 * <li><b>Unseen strikes</b>: a Smoke user standing in their own smoke who hits someone who can't see them (the victim's
 * head is in thick smoke, the user is buried in their own, or smoke lies between them) hits {@link #UNSEEN_BONUS} harder,
 * and the blow can't be blocked or parried ({@code combat.Guard} asks {@link #unseen}). Any blow counts: a blade, a bow
 * or a power. A mob struck this way loses track of the user again.</li>
 * <li><b>Blows pass through you</b>: standing in their own thick smoke, a blow that would land on a Smoke user has a
 * {@link #PASS_CHANCE} chance to pass through as the body puffs apart there for a moment. It costs hunger, then
 * {@link #PASS_COOLDOWN} ticks before it can happen again.</li>
 * </ul>
 */
public final class SmokeAmbush {
	/** The user's own smoke at their head or feet at least this thick counts as standing in it. */
	static final float IN_SMOKE = SmokeField.THICK;
	/** The victim's head in this much smoke (anyone's), or the user's head in this much of their own, and they can't see. */
	static final float BLIND_THICK = 1.0F;
	static final float UNSEEN_BONUS = 1.5F;
	/** Blows passing through: the chance, how thick your own smoke must be round your body, the cooldown and the hunger. */
	static final float PASS_CHANCE = 1.0F / 3.0F;
	static final float PASS_THICK = 1.0F;
	static final int PASS_COOLDOWN = 60;
	static final float PASS_EXHAUSTION = 1.5F;

	/** When each Smoke user last let a blow pass (game time). */
	private static final Map<UUID, Long> PASSED = new HashMap<>();

	private SmokeAmbush() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> PASSED.clear());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SmokeAmbush::passThrough);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// struck from the smoke, a mob loses the one who struck it
			if (taken > 0.0F && entity instanceof Mob mob && source.getEntity() instanceof ServerPlayer player && unseen(entity, source)) {
				if (mob.getTarget() == player) {
					mob.setTarget(null);
				}
				mob.setLastHurtByMob(null);
				mob.getNavigation().stop();
			}
		});
	}

	static void forget(ServerPlayer player) {
		PASSED.remove(player.getUUID());
	}

	/** Whether {@code player} stands in their own smoke (head or feet). */
	static boolean inOwnSmoke(LivingEntity player, float least) {
		long head = BlockPos.containing(player.getEyePosition()).asLong();
		long feet = BlockPos.containing(player.position().add(0.0, 0.2, 0.0)).asLong();
		return SmokeField.ownedDensity(player.level(), head, player.getId()) >= least
			|| SmokeField.ownedDensity(player.level(), feet, player.getId()) >= least;
	}

	/**
	 * Whether {@code source} is a Smoke user's blow out of their smoke on a {@code victim} who can't see them: it can't be
	 * blocked or parried, and lands {@link #UNSEEN_BONUS} harder.
	 */
	public static boolean unseen(LivingEntity victim, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer player) || player == victim || source.is(DamageTypeTags.BYPASSES_SHIELD)
			|| source.is(SmokeSmother.CHOKE_TYPE) || !SmokeField.any(victim.level()) || !Powers.has(player, SmokePower.INSTANCE)
			|| !inOwnSmoke(player, IN_SMOKE)) {
			return false;
		}
		if (SmokeField.density(victim.level(), BlockPos.containing(victim.getEyePosition())) >= BLIND_THICK) {
			return true;
		}
		if (SmokeField.ownedDensity(player.level(), BlockPos.containing(player.getEyePosition()).asLong(), player.getId()) >= BLIND_THICK) {
			return true;
		}
		return SmokeField.blocksSight(victim.level(), victim.getEyePosition(), player.getEyePosition());
	}

	/** From the hurt mixin: the blow out of the smoke lands harder. */
	public static float scale(LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0.0F || !(victim.level() instanceof ServerLevel) || !unseen(victim, source)) {
			return damage;
		}
		if (source.getEntity() instanceof ServerPlayer player) {
			com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.unseen", 1);
		}
		return damage * UNSEEN_BONUS;
	}

	/** A blow on a Smoke user in their own thick smoke may pass through. */
	private static boolean passThrough(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer player) || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		Entity attacker = source.getEntity();
		if (attacker == null || attacker == player || !SmokeField.any(player.level()) || !Powers.has(player, SmokePower.INSTANCE)
			|| !inOwnSmoke(player, PASS_THICK)) {
			return true;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = PASSED.get(player.getUUID());
		if (last != null && now - last < PASS_COOLDOWN && now >= last) {
			return true;
		}
		if (level.getRandom().nextFloat() >= PASS_CHANCE) {
			return true;
		}
		PASSED.put(player.getUUID(), now);
		player.causeFoodExhaustion(PASS_EXHAUSTION);
		Vec3 at = source.getSourcePosition() != null
			? player.getBoundingBox().getCenter().lerp(source.getSourcePosition(), 0.25)
			: player.getBoundingBox().getCenter();
		level.sendParticles(SmokeParticles.puff(player, ParticleTypes.LARGE_SMOKE), at.x, at.y, at.z, 14, 0.25, 0.35, 0.25, 0.04);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.4F);
		SmokeField.puff(level, at, 0.6F, player);
		com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.pass", 1);
		return false;
	}
}
