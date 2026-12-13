package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.soulslike.OldChampion.Move;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.AABB;

/**
 * Old Champion's Remains fighting: picks his moves and plays them out, as Soulslike Weaponry's {@code DraugrBossGoal}
 * does. Behind his shield he counters, bashes, vaults, slams the ground, parries and leaps; sword alone he swipes, steps
 * back, swings his heavy blow, cries out (slowing and weakening all near him) and runs in with a thrust. A foe who stops
 * to eat or drink is leapt on. Below half his health his posture breaks once and he stands dazed a moment.
 */
class OldChampionGoal extends Goal {
	/** His rest between moves (ticks; halved below half his health), and after his battle cry. */
	static final int ATTACK_COOLDOWN = 10, SPECIAL_COOLDOWN = 300;
	/** How long his posture break leaves him dazed (ticks). */
	static final int POSTURE_BREAK_TICKS = 50;
	/** Squared reaches for the leaps and the run, and for the battle cry. */
	static final double LEAP_REACH_SQ = 100.0, CRY_REACH_SQ = 240.0;
	/** How often he looks for a new path to his foe (ticks). */
	static final int REPATH = 10;

	private final OldChampion boss;
	private int attackCooldown, specialCooldown, status, postureTimer, repath;
	private boolean postureWasBroken;
	private BlockPos heavyAt;

	OldChampionGoal(OldChampion boss) {
		this.boss = boss;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		LivingEntity target = this.boss.getTarget();
		return !this.boss.rising() && target != null && target.isAlive() && this.boss.canAttack(target);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void stop() {
		this.boss.setAggressive(false);
		this.boss.getNavigation().stop();
		this.reset(0.0F, false);
	}

	private void reset(float scale, boolean shieldUp) {
		this.status = 0;
		this.heavyAt = null;
		this.attackCooldown = (int) Math.floor(ATTACK_COOLDOWN * scale / (this.boss.getHealth() <= this.boss.getMaxHealth() / 2.0F ? 2 : 1));
		this.boss.setMove(Move.IDLE);
		this.boss.breaksShields = false;
		this.boss.setShielding(shieldUp);
	}

	/** Strikes one foe, harder while he's strengthened. */
	private boolean strike(ServerLevel level, LivingEntity target, float damage) {
		MobEffectInstance strength = this.boss.getEffect(MobEffects.STRENGTH);
		if (strength != null) {
			damage += 4 + strength.getAmplifier() * 4;
		}
		return target.hurtServer(level, this.boss.damageSources().mobAttack(this.boss), damage);
	}

	private double reachSq(LivingEntity target) {
		float reach = this.boss.getBbWidth() * 2.0F;
		return reach * reach + target.getBbWidth();
	}

	private boolean close(LivingEntity target) {
		return this.boss.distanceToSqr(target) <= this.reachSq(target) * 2;
	}

	private static boolean ranged(LivingEntity target) {
		return target.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
	}

	private static boolean healing(LivingEntity target) {
		ItemStack stack = target.getUseItem();
		if (!target.isUsingItem()) {
			return false;
		}
		ItemUseAnimation use = stack.getUseAnimation();
		return use == ItemUseAnimation.EAT || use == ItemUseAnimation.DRINK;
	}

	/** Picks a move (or the one asked for); one that doesn't suit his stance or the distance leaves him idle. */
	private void pick(Move asked, LivingEntity target, boolean force) {
		Move move = asked != null ? asked : Move.values()[this.boss.getRandom().nextInt(Move.values().length)];
		double dist = this.boss.distanceToSqr(target);
		boolean close = this.close(target);
		Move set = Move.IDLE;
		if (this.boss.shielding()) {
			switch (move) {
				case COUNTER, SHIELD_BASH, GROUND_SLAM, PARRY -> set = close ? move : Move.IDLE;
				case SHIELD_VAULT, LEAP -> set = dist < LEAP_REACH_SQ && !close || force ? move : Move.IDLE;
				default -> {
				}
			}
		} else {
			switch (move) {
				case SWIPES, HEAVY -> set = close ? move : Move.IDLE;
				case BACKSTEP -> set = ranged(target) || close ? move : Move.IDLE;
				case BATTLE_CRY -> set = dist < CRY_REACH_SQ && this.specialCooldown < 0 ? move : Move.IDLE;
				case RUN_THRUST -> set = dist < LEAP_REACH_SQ && !close || force ? move : Move.IDLE;
				default -> {
				}
			}
		}
		this.boss.setMove(set);
	}

	@Override
	public void tick() {
		if (this.boss.rising() || this.boss.isDeadOrDying() || !(this.boss.level() instanceof ServerLevel level)) {
			return;
		}
		this.attackCooldown--;
		this.specialCooldown--;
		if (--this.postureTimer < -25) {
			this.postureTimer = -5;
		}
		LivingEntity target = this.boss.getTarget();
		if (target == null) {
			return;
		}
		this.boss.setAggressive(true);
		this.boss.getLookControl().setLookAt(target, 30.0F, 30.0F);
		if (this.boss.move() == Move.IDLE && !this.close(target) && --this.repath <= 0) {
			this.repath = REPATH;
			this.boss.getNavigation().moveTo(target, 1.0);
		}
		if (this.boss.getHealth() <= this.boss.getMaxHealth() / 2.0F && !this.postureWasBroken) {
			this.postureWasBroken = true;
			this.postureTimer = POSTURE_BREAK_TICKS;
			this.boss.setPostureBroken(true);
			this.boss.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, POSTURE_BREAK_TICKS, 20));
		}
		if (this.postureTimer < 0) {
			this.boss.setPostureBroken(false);
		}
		if (this.boss.postureBroken()) {
			return;
		}
		if (healing(target) && this.boss.move() == Move.IDLE) {
			if (this.boss.shielding()) {
				this.pick(this.boss.getRandom().nextBoolean() ? Move.LEAP : Move.SHIELD_VAULT, target, true);
			} else {
				this.pick(Move.RUN_THRUST, target, true);
			}
		}
		if (this.attackCooldown > 0) {
			this.boss.setMove(Move.IDLE);
		}
		if (this.attackCooldown < 0 && this.boss.move() == Move.IDLE) {
			this.pick(null, target, false);
		}
		if (this.boss.move() != Move.IDLE) {
			this.boss.getNavigation().stop();
		}
		switch (this.boss.move()) {
			case COUNTER -> this.single(level, target, 30, new int[] {18}, 20.0F, 0.0F, true, true);
			case SHIELD_BASH -> this.single(level, target, 30, new int[] {18}, 10.0F, 4.0F, false, true);
			case SHIELD_VAULT -> this.leap(level, target, 10.0F, true);
			case SWIPES -> this.single(level, target, 33, new int[] {10, 18, 26}, 16.0F, 0.0F, false, false);
			case BACKSTEP -> this.backstep(target);
			case HEAVY -> this.heavy(level, target);
			case GROUND_SLAM -> this.around(level, 30, 14, 8.0F, 3.0F, List.of(), 4.0, false);
			case PARRY -> this.parry(level, target);
			case BATTLE_CRY -> this.around(level, 50, 30, 0.0F, 0.0F, List.of(MobEffects.SLOWNESS, MobEffects.WEAKNESS), 10.0, true);
			case LEAP -> this.leap(level, target, 18.0F, false);
			case RUN_THRUST -> this.runThrust(level, target);
			default -> this.boss.setMove(Move.IDLE);
		}
	}

	private void hold() {
		this.boss.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 20, false, true));
	}

	/** A blow (or several) at one foe on the given ticks of the move. */
	private void single(ServerLevel level, LivingEntity target, int length, int[] frames, float damage, float knockback, boolean breakShield,
		boolean shieldAfter) {
		this.status++;
		this.hold();
		if (breakShield) {
			this.boss.breaksShields = true;
		}
		for (int frame : frames) {
			if (this.status == frame && this.close(target) && this.strike(level, target, damage)) {
				level.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.0F, 1.0F);
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getEyeY(), target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
				if (knockback > 0) {
					target.knockback(knockback, this.boss.getX() - target.getX(), this.boss.getZ() - target.getZ(), this.boss.damageSources().mobAttack(this.boss), 0.0F);
				}
			}
		}
		if (this.status >= length) {
			this.reset(1.0F, shieldAfter);
		}
	}

	/** Leaps at his foe and comes down on them; behind his shield the landing stuns. */
	private void leap(ServerLevel level, LivingEntity target, float damage, boolean stun) {
		this.status++;
		this.boss.breaksShields = true;
		this.hold();
		if (this.status == 18) {
			this.boss.push((target.getX() - this.boss.getX()) / 4, 0.35, (target.getZ() - this.boss.getZ()) / 4);
		}
		if (this.status == 26) {
			level.playSound(null, target.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.0F, 1.0F);
			if (this.close(target) && this.strike(level, target, damage)) {
				if (stun) {
					target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 10), this.boss);
				}
				level.sendParticles(ParticleTypes.LARGE_SMOKE, target.getX(), target.getY(), target.getZ(), 30, 0.4, 0.4, 0.4, 0.1);
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(), target.getY(), target.getZ(), 20, 0.4, 0.4, 0.4, 0.1);
			}
		}
		if (this.status >= 35) {
			this.reset(0.0F, false);
		}
	}

	/** Turns his foe's blow aside, then cuts. */
	private void parry(ServerLevel level, LivingEntity target) {
		if (this.status + 1 == 8 && this.close(target)) {
			level.playSound(null, target.blockPosition(), Souls.POSTURE_BREAK, SoundSource.HOSTILE, 0.5F, 1.0F);
		}
		this.single(level, target, 40, new int[] {26}, 18.0F, 0.0F, true, false);
	}

	/** A blow at all round him, or a cry that slows and weakens them. */
	private void around(ServerLevel level, int length, int frame, float damage, float knockback, List<Holder<MobEffect>> effects, double reach,
		boolean shieldAfter) {
		this.status++;
		this.hold();
		if (!effects.isEmpty() && (this.status == 12 || this.status == 20)) {
			level.playSound(null, this.boss.blockPosition(), Souls.SWORD_HIT_SHIELD, SoundSource.HOSTILE, 1.0F, 1.0F);
		}
		if (this.status == frame) {
			if (damage > 0) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, this.boss.getX(), this.boss.getY() + 0.2, this.boss.getZ(), 150, 2.0, 0.2, 2.0, 0.1);
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.boss.getX(), this.boss.getY() + 0.2, this.boss.getZ(), 150, 2.0, 0.2, 2.0, 0.1);
				level.playSound(null, this.boss.blockPosition(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.8F, 1.0F);
			}
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.boss.getBoundingBox().inflate(reach), e -> e != this.boss)) {
				for (Holder<MobEffect> effect : effects) {
					e.addEffect(new MobEffectInstance(effect, 200, 0), this.boss);
				}
				if (damage > 0) {
					this.strike(level, e, damage);
					e.knockback(knockback, this.boss.getX() - e.getX(), this.boss.getZ() - e.getZ(), this.boss.damageSources().mobAttack(this.boss), 0.0F);
				}
			}
		}
		if (this.status >= length) {
			this.reset(2.0F, shieldAfter);
			if (!effects.isEmpty()) {
				this.specialCooldown = SPECIAL_COOLDOWN;
			}
		}
	}

	/** Steps back out of reach, shield up. */
	private void backstep(LivingEntity target) {
		this.status++;
		this.hold();
		if (this.status == 6) {
			this.boss.push(-(target.getX() - this.boss.getX()) / 4, 0.35, -(target.getZ() - this.boss.getZ()) / 4);
		}
		if (this.status >= 30) {
			this.reset(0.0F, true);
		}
	}

	/** Runs in and thrusts. */
	private void runThrust(ServerLevel level, LivingEntity target) {
		this.status++;
		if (this.status <= 10) {
			this.boss.addEffect(new MobEffectInstance(MobEffects.SPEED, 5, 3));
			this.boss.getNavigation().moveTo(target, 1.0);
		} else {
			this.hold();
		}
		if (this.status == 13 && this.close(target) && this.strike(level, target, 16.0F)) {
			level.playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.0F, 1.0F);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getEyeY(), target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (this.status >= 23) {
			this.reset(1.0F, false);
		}
	}

	/** Raises his sword over where his foe stood and brings it down there. */
	private void heavy(ServerLevel level, LivingEntity target) {
		this.status++;
		this.hold();
		if (this.status == 1) {
			this.heavyAt = target.blockPosition();
		}
		if (OldChampion.set(this.heavyAt)) {
			this.boss.getLookControl().setLookAt(this.heavyAt.getX(), this.heavyAt.getY(), this.heavyAt.getZ());
			if (this.status == 24) {
				level.playSound(null, this.heavyAt, SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 1.0F, 1.0F);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, this.heavyAt.getX() + 0.5, this.heavyAt.getY(), this.heavyAt.getZ() + 0.5, 60, 0.6, 0.6, 0.6, 0.1);
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.heavyAt.getX() + 0.5, this.heavyAt.getY(), this.heavyAt.getZ() + 0.5, 40, 0.6, 0.6, 0.6, 0.1);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(this.heavyAt).inflate(1.0), e -> e != this.boss)) {
					this.strike(level, e, 25.0F);
					e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 80, 1), this.boss);
				}
			}
		}
		if (this.status >= 40) {
			this.reset(1.0F, false);
		}
	}
}
