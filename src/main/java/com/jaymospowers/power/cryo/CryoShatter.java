package com.jaymospowers.power.cryo;

import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.combat.Stagger;
import com.jaymospowers.compat.ComboClashCompat;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.power.darktide.DarktideStatus;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Power parity 3 (Andy's picks, 2026-12-09): the finisher of a combo string landed on a foe shut in a Flash Freeze shell
 * shatters it there and then ({@link CryoFlashFreeze#shatterBy}): shards burst round it, hitting the prisoner and the
 * foes near it for {@link #LEAST} damage and {@link #PER_BLOW} more for each blow landed before the finisher in your
 * streak ({@link HitStreak}), up to {@link #MOST}, and staggering them, bosses too. Any shell breaks so (plain, dark
 * road, the Glacier Rampart's); light-road Ice Cuffs shards only stagger, never hurt or kill.
 */
public final class CryoShatter {
	static final float LEAST = 4.0F, PER_BLOW = 1.0F, MOST = 10.0F;
	/** A boss the burst staggers is held this long (ticks; a person-sized foe reels as any stagger does). */
	static final int BOSS_STUN_TICKS = 20;

	private CryoShatter() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (!(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player || victim == player
				|| !Powers.has(player, CryoPower.INSTANCE) || !CryoFlashFreeze.jailed(victim) || !ComboClashCompat.finishing(player)) {
				return;
			}
			CryoFlashFreeze.shatterBy(player, victim, damage(player));
		});
	}

	/** The burst's damage: 4, and 1 for each blow landed before the finisher (HitStreak counted this one already), up to 10. */
	static float damage(ServerPlayer player) {
		int before = Math.max(0, HitStreak.count(player) - 1);
		return Math.min(MOST, LEAST + PER_BLOW * before) * CryoPower.strength(player);
	}

	/** Staggers {@code body} as a full blow from {@code at}; a boss, which never reels, is held still a moment instead. */
	static void stagger(ServerLevel level, LivingEntity body, ServerPlayer by, Vec3 at) {
		if (Stagger.stagger(level, body, by, at, 1.0F, 0)) {
			return;
		}
		boolean boss = body.getType().builtInRegistryHolder().is(BodyPlan.BOSSES) || KingdomsCompat.boss(body);
		if (boss && body.isAlive() && body instanceof Mob mob) {
			DarktideStatus.stun(mob, BOSS_STUN_TICKS);
			level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.0F, 0.6F);
		}
	}
}
