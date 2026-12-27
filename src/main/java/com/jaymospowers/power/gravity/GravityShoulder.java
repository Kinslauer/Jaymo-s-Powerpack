package com.jaymospowers.power.gravity;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.power.darktide.DarktideStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Power parity 4 (Andy's picks, 2026-12-09): a Gravity user's bare-handed blow out of a dash
 * ({@link com.jaymospowers.fight.DashBlow}) lands with the power's weight behind it. The foe isn't thrown back: it's driven to its knees for
 * {@link #KNEEL_TICKS} (held still, the kneeling pose of the Well's force kneel), and a boss, which never kneels, is
 * held still for {@link #BOSS_TICKS} instead.
 */
public final class GravityShoulder {
	/** How long the foe kneels (ticks), and how long a boss is held instead. */
	static final int KNEEL_TICKS = 40, BOSS_TICKS = 20;
	/** The little shove it still takes (blocks a tick), along the dash. */
	static final double SHOVE = 0.15;

	private GravityShoulder() {
	}

	static void init() {
		com.jaymospowers.fight.DashBlow.register((player, way, dashed) -> {
			if (!dashed || !heavy(player) || Powers.silenced(player)) {
				return false;
			}
			com.jaymospowers.fight.DashBlow.carry(player, way, com.jaymospowers.fight.DashBlow.reach(player), 0.0, java.util.Set.of());
			com.jaymospowers.fight.DashBlow.lands(player, foe -> slam(player.level(), player, foe, way));
			return true;
		});
	}

	/** Whether {@code player}'s shoulder dash is Gravity's heavy one (the power, and nothing in the main hand). */
	private static boolean heavy(ServerPlayer player) {
		return player.getMainHandItem().isEmpty() && Powers.has(player, GravityPower.INSTANCE);
	}

	/** The shoulder lands on {@code foe}, the dash going along {@code dir}. */
	private static void slam(ServerLevel level, ServerPlayer player, LivingEntity foe, Vec3 dir) {
		foe.push(dir.x * SHOVE, 0.0, dir.z * SHOVE);
		foe.needsSync = true;
		GravityPower.touch(foe, player);
		boolean boss = foe.getType().builtInRegistryHolder().is(BodyPlan.BOSSES) || KingdomsCompat.boss(foe);
		if (boss) {
			DarktideStatus.stun(foe, BOSS_TICKS);
		} else {
			DarktideStatus.stun(foe, KNEEL_TICKS);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, KNEEL_TICKS, GravityPower.CRUSH_PIN_SLOWNESS, false, false, true), player);
			GravityPower.kneel(foe, level.getGameTime() + KNEEL_TICKS);
		}
		Vec3 at = foe.position();
		BlockPos under = foe.blockPosition().below();
		com.jaymospowers.core.Debris.puff(level, under, level.getBlockState(under), 1.4F);
		level.sendParticles(MagicFx.VOID, at.x, at.y + 0.1, at.z, 18, 0.5, 0.05, 0.5, 0.04);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 0.9F, 0.7F);
		com.jaymospowers.core.Shakes.send(player, 0.4F, at);
	}
}
