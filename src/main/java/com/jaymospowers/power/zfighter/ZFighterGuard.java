package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The guard (the guard key held, bare-handed). In combat mode the guard itself is the fight core's
 * ({@link com.jaymospowers.fight.Guard}: what the forearms meet is blocked, or parried as they come up), and this is what
 * his ki makes of it ({@link Art}): a block is paid in ki while he has it, a parry gives ki, arrows go back, the bracers
 * soak. The rest is for a blow with no line for arms to meet, and for the core's guard switched off: forearms crossed before him.
 * <ul>
 * <li>Melee blows and projectiles from the front {@link #FRONT_DEGREES}° lose {@link #BLOCK_SHARE} of their damage, paid
 * in ki ({@link #KI_PER_DAMAGE} a point blocked); with no ki left the blow goes through whole. Never falls, fire,
 * explosions or anything from behind.</li>
 * <li>(Bracers, {@link ZFighterBracers}) The guard soaks what it takes into a bar that pays out as a damage boost when it drops;
 * left click while guarding clashes the bracers (knockback); an arrow that hits the guard is sent back.</li>
 * <li>A blow in the first {@link #PARRY_TICKS} of raising the guard is parried: nothing taken, +{@link #PARRY_KI} ki, the
 * attacker is knocked back reeling (slowed and weakened), and his next punch within {@link #COUNTER_TICKS} is a
 * counter ({@link #COUNTER_BONUS} harder). Then {@link #PARRY_COOLDOWN} before another parry.</li>
 * </ul>
 * (0.18.24) The timing bar under the crosshair shows that window (gold), grey while the parry cools down ({@link Guard#showPower}),
 * and flashes on a parry. The guard slows him like charging does; everyone sees the crossed arms ({@link #GUARD}).
 */
public final class ZFighterGuard {
	static final float BLOCK_SHARE = 0.5F;
	static final float KI_PER_DAMAGE = 0.5F;
	static final double FRONT_DEGREES = 150.0;
	static final int PARRY_TICKS = 8;
	static final int PARRY_COOLDOWN = 20;
	static final float PARRY_KI = 10.0F;
	static final int STAGGER_TICKS = 30;
	static final double PARRY_KNOCKBACK = 0.9;
	static final int COUNTER_TICKS = 40;
	static final float COUNTER_BONUS = 0.6F;
	/** (NPC fights 1b) A guard raised within this many ticks of a feint was raised for nothing: its parry cools down this long and costs this much ki. */
	static final int FEINT_BAIT = 12, FEINT_COOLDOWN = 30;
	static final float FEINT_KI = 3.0F;

	/** He holds his guard up, for everyone's client (the crossed arms). Not saved. */
	public static final AttachmentType<Boolean> GUARD = AttachmentRegistry.create(JaymosPowers.id("zfighter_guard"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private ZFighterGuard() {
	}

	/** What his ki makes of the core's guard. */
	static final class Art implements com.jaymospowers.fight.GuardArt {
		private static boolean his(ServerPlayer player) {
			return Powers.has(player, ZFighterPower.INSTANCE) && player.getMainHandItem().isEmpty() && !Powers.silenced(player) && !ZFighterLineage.ape(player);
		}

		@Override
		public boolean open(ServerPlayer player) {
			return his(player) && ZFighterFullCounter.holding(player); // (it takes the blow itself, to turn it back: {@link #guard})
		}

		@Override
		public boolean met(ServerPlayer player, LivingEntity attacker, net.minecraft.world.entity.projectile.Projectile shot, boolean parry, float power) {
			if (!his(player)) {
				return false;
			}
			ZFighterPower.Live live = ZFighterPower.live(player);
			if (parry) {
				if (player.level().getGameTime() >= live.parryReadyAt) {
					parry(player, live, attacker, true);
				}
				if (shot instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow) {
					turned(player, arrow);
				}
				ZFighterBracers.soak(player, power);
				ZFighterGrowth.guarded(player, true);
				return true;
			}
			boolean paid = shot instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow && ZFighterBracers.turnBack(player, live, arrow, power);
			if (!paid) {
				paid = pay(player, live, power * BLOCK_SHARE);
				ZFighterBracers.soak(player, power * BLOCK_SHARE);
			}
			ZFighterGrowth.guarded(player, false);
			return paid;
		}
	}

	/** Ki for {@code blocked} damage kept off him; false with too little. */
	private static boolean pay(ServerPlayer player, ZFighterPower.Live live, float blocked) {
		float cost = blocked * KI_PER_DAMAGE * ZFighterAndroid.costFactor(player);
		if (player.isCreative() || live.raging()) {
			return true;
		}
		if (live.ki < cost) {
			return false;
		}
		live.ki -= cost;
		return true;
	}

	/** A parried arrow is struck back at whoever loosed it (with the ki weapon out, by the weapon). */
	private static void turned(ServerPlayer player, net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow) {
		if (ZFighterKiWeapon.out(player) >= 0) {
			ZFighterKiWeapon.deflect(player, arrow);
		} else {
			ZFighterBracers.sendBack(player, arrow);
		}
	}

	public static boolean guarding(net.minecraft.world.entity.player.Player player) {
		return Boolean.TRUE.equals(player.getAttached(GUARD));
	}

	/** From the client: right click held (bare-handed) or let go. */
	static void set(ServerPlayer player, boolean up) {
		ZFighterPower.Live live = ZFighterPower.live(player);
		up = up && player.isAlive() && !player.isSpectator() && player.getMainHandItem().isEmpty() && !Powers.silenced(player)
			&& !ZFighterLineage.ape(player) && ZFighterHooks.raiseGuardStamina(player);
		if (up == live.guarding) {
			return;
		}
		live.guarding = up;
		if (up) {
			live.guardStart = player.level().getGameTime();
			player.setAttached(GUARD, true);
			if (!com.jaymospowers.fight.Guard.governs(player)) {
				ZFighterKiWard.INSTANCE.raised(player); // (else the core says so as its guard comes up)
			}
			if (player.isShiftKeyDown()) {
				// (Awakening pick) raised with Sneak held: Full Counter
				ZFighterFullCounter.open(player);
			}
		} else {
			player.removeAttached(GUARD);
			// what the guard soaked pays out as a boost
			ZFighterBracers.released(player);
		}
		ZFighterPower.refresh(player, live);
	}

	/**
	 * (NPC fights 1b) A fighter just feinted at {@code player} (a swing that did nothing, {@code core/brawl/Feints}): a guard raised in answer
	 * to it, within {@link #FEINT_BAIT} ticks, was raised for nothing, so its parry is spent and cools down ({@link #FEINT_COOLDOWN}), and
	 * the real blow that follows meets only the plain guard. A guard held up long before, or not up, is not touched.
	 */
	public static void feinted(ServerPlayer player) {
		ZFighterPower.Live live = ZFighterPower.live(player);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (!live.guarding || now - live.guardStart > FEINT_BAIT || live.parryReadyAt > now + FEINT_COOLDOWN) {
			return;
		}
		live.parryReadyAt = now + FEINT_COOLDOWN;
		com.jaymospowers.fight.Guard.spoil(player);
		if (!player.isCreative() && !live.raging()) {
			live.ki = Math.max(0.0F, live.ki - FEINT_KI);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 0.7F);
	}

	/** Dropped when the power goes or he dies. */
	static void drop(ServerPlayer player, ZFighterPower.Live live) {
		live.guarding = false;
		player.removeAttached(GUARD);
		ZFighterBracers.dropped(player);
		ZFighterFullCounter.forget(player);
	}

	/** What's left of {@code damage} after his guard (the victim side of the damage hook). */
	static float guard(ServerPlayer player, ZFighterPower.Live live, DamageSource source, float damage) {
		if (live.guarding && ZFighterFullCounter.holding(player)) {
			// Full Counter: whatever hits him goes back
			damage = ZFighterFullCounter.take(player, source, damage);
		}
		if (!live.guarding || damage <= 0.0F) {
			return damage;
		}
		boolean projectile = source.is(DamageTypeTags.IS_PROJECTILE);
		Entity direct = source.getDirectEntity();
		boolean melee = !projectile && direct instanceof LivingEntity && direct == source.getEntity();
		if (!projectile && !melee || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.IS_EXPLOSION)
			|| source.is(DamageTypeTags.IS_FALL) || !projectile && source.is(DamageTypeTags.IS_FIRE) || !inFront(player, source.getSourcePosition())) {
			return damage;
		}
		if (com.jaymospowers.fight.Guard.governs(player) && com.jaymospowers.fight.Guard.lined(player, source)) {
			return damage; // (it came round his arms, or they weren't up)
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		// (guard stances) a longer window on the line the stance covers, a shorter one on the line it leaves open
		if (now - live.guardStart <= PARRY_TICKS + 0 && now >= live.parryReadyAt) {
			parry(player, live, melee ? (LivingEntity)direct : null, false);
			if (direct instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow) {
				turned(player, arrow);
			}
			ZFighterBracers.soak(player, damage);
			ZFighterGrowth.guarded(player, true);
			return 0.0F;
		}
		if (direct instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow && ZFighterBracers.turnBack(player, live, arrow, damage)) {
			// a raised guard turns an arrow back (a few ki)
			ZFighterGrowth.guarded(player, false);
			return 0.0F;
		}
		float blocked = damage * BLOCK_SHARE;
		if (!pay(player, live, blocked)) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 0.6F);
			return damage;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8F, 1.3F);
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.6));
		level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y - 0.4, at.z, 6, 0.2, 0.2, 0.2, 0.05);
		ZFighterGrowth.guarded(player, false);
		ZFighterBracers.soak(player, blocked);
		return damage - blocked;
	}

	/** {@code core}: the core's guard made it, which throws the attacker back itself and makes the next stroke the harder. */
	private static void parry(ServerPlayer player, ZFighterPower.Live live, LivingEntity attacker, boolean core) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		live.parryReadyAt = now + PARRY_COOLDOWN;
		com.jaymospowers.core.trials.PowerTrials.count(player, "zfighter.parry", 1);
		if (!core) {
			live.counterUntil = now + COUNTER_TICKS;
			com.jaymospowers.fight.Guard.cue(player, attacker, false);
		}
		// the next blow is a riposte, and a technique started now keeps half its wind-up (the special cancel)
		live.ki = Math.min(ZFighterPower.maxKi(player), live.ki + PARRY_KI);
		Mastery.used(player);
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.8));
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y - 0.3, at.z, 14, 0.2, 0.2, 0.2, 0.4);
		level.sendParticles(ZFighterPower.dust(live), true, false, at.x, at.y - 0.3, at.z, 12, 0.25, 0.25, 0.25, 0.1);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35F, 2.0F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 1.4F);
		if (attacker != null && attacker.isAlive()) {
			if (!core) {
				ZFighterKi.push(attacker, attacker.position().subtract(player.position()), PARRY_KNOCKBACK, 0.25);
				attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, STAGGER_TICKS, 3, false, false), player);
			}
			attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, STAGGER_TICKS, 1, false, false), player);
			ZFighterPoise.wear(attacker, ZFighterPoise.PARRY_WEAR);
		}
	}

	/** The attacker side: a counter punch after a parry hits harder (once). */
	static float counter(ServerPlayer player, DamageSource source, float damage) {
		ZFighterPower.Live live = ZFighterPower.live(player);
		long now = player.level().getGameTime();
		if (live.counterUntil < now || source.getDirectEntity() != player) {
			return damage;
		}
		live.counterUntil = 0L;
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.7F);
		return damage * (1.0F + COUNTER_BONUS);
	}

	static boolean inFront(ServerPlayer player, Vec3 from) {
		if (from == null) {
			return false;
		}
		Vec3 to = from.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-4) {
			return true;
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		return to.normalize().dot(look) >= Math.cos(Math.toRadians(FRONT_DEGREES / 2.0));
	}
}
