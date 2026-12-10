package com.jaymospowers.power.gravity;

import com.jaymospowers.combat.Stagger;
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
 * Power parity 4 (Andy's picks, 2026-12-09): a Gravity user's bare-handed dash attack ({@code combat.DashAttack}'s
 * shoulder) lands with the power's weight behind it. The foe isn't thrown back: it's driven to its knees for
 * {@link #KNEEL_TICKS} (held still, the kneeling pose of the Well's force kneel), and a boss, which never kneels, is
 * held still for {@link #BOSS_TICKS} instead. Dashes with a weapon in hand keep their own thrust, cut or spin.
 */
public final class GravityShoulder {
	/** How long the foe kneels (ticks), and how long a boss is held instead. */
	static final int KNEEL_TICKS = 40, BOSS_TICKS = 20;
	/** The little shove it still takes (blocks a tick), along the dash. */
	static final double SHOVE = 0.15;

	private GravityShoulder() {
	}

	/** Whether {@code player}'s shoulder dash is Gravity's heavy one (the power, and nothing in the main hand). */
	public static boolean heavy(ServerPlayer player) {
		return player.getMainHandItem().isEmpty() && Powers.has(player, GravityPower.INSTANCE);
	}

	/** The shoulder lands on {@code foe}, the dash going along {@code dir}. */
	public static void slam(ServerLevel level, ServerPlayer player, LivingEntity foe, Vec3 dir) {
		foe.push(dir.x * SHOVE, 0.0, dir.z * SHOVE);
		foe.needsSync = true;
		GravityPower.touch(foe, player);
		boolean boss = foe.getType().builtInRegistryHolder().is(BodyPlan.BOSSES) || KingdomsCompat.boss(foe);
		if (boss) {
			if (!Stagger.stagger(level, foe, player, player.position(), 1.0F, 0)) {
				DarktideStatus.stun(foe, BOSS_TICKS);
			}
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
