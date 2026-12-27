package com.jaymospowers.power.smoke;

import com.jaymospowers.core.Powers;
import com.jaymospowers.fight.DashBlow;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Power parity 7 (Andy's pick, 2026-12-09), the vapour lunge: while a Smoke user is carried through a dash attack's lunge
 * ({@link com.jaymospowers.fight.DashBlow#carried}, a quarter of a second), they are half smoke. Every blow and every shot passes through them
 * and they take nothing; smoke trails behind them. A Valor-coated blow still finds the body, as in Vapour Form.
 */
public final class SmokeLunge {
	/** Smoke left where the lunge starts. */
	static final float PUFF = 1.0F;

	private SmokeLunge() {
	}

	static void init() {
		DashBlow.register((player, way, dashed) -> {
			if (!dashed || !Powers.has(player, SmokePower.INSTANCE) || Powers.silenced(player)) {
				return false;
			}
			DashBlow.carry(player, way, DashBlow.reach(player), 0.0, java.util.Set.of());
			started(player);
			return true;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player) || !passes(player, source));
	}

	/** The lunge started: the body goes half to smoke. */
	private static void started(ServerPlayer player) {
		if (!Powers.has(player, SmokePower.INSTANCE) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		SmokeField.puff(level, player.position().add(0.0, player.getBbHeight() * 0.5, 0.0), PUFF, player);
		level.sendParticles(SmokeParticles.puff(player, ParticleTypes.LARGE_SMOKE), player.getX(), player.getY() + 1.0, player.getZ(), 14, 0.25, 0.5, 0.25, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4F, 1.4F);
	}

	/** Whether this blow or shot goes through {@code player}, mid-lunge. */
	private static boolean passes(ServerPlayer player, DamageSource source) {
		if (source.getEntity() == null && source.getDirectEntity() == null || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
			|| !DashBlow.carried(player) || !Powers.has(player, SmokePower.INSTANCE) || com.jaymospowers.core.wounds.ValorSkill.pierces(source)) {
			return false;
		}
		ServerLevel level = player.level();
		level.sendParticles(SmokeParticles.puff(player, ParticleTypes.LARGE_SMOKE), player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.2, 0.4, 0.2, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.3F, 1.8F);
		com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.pass", 1);
		return true;
	}
}
