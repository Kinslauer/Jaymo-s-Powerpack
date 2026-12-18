package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.EnumSet;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * The Rime Giant, a hulking giant of ice: Soulslike Weaponry's {@code FrostGiant}, rewritten (and renamed, as Kingdoms has a
 * frost giant of its own). It lumbers at its foe and brings both fists down on the ground, striking everyone round it and
 * chilling whoever it hits. Fire hurts it twice over and frost not at all; at its death it shatters in a burst of ice. Here
 * it's always hostile, and comes out as a guard of the frost giant's holds ({@code FrostArenas}); the original's taming,
 * sitting and following came with Frostmourne, a weapon not ported.
 */
public class RimeGiant extends Monster implements GeoEntity {
	static final double HEALTH = 50.0, ARMOR = 8.0, DAMAGE = 14.0, SPEED = 0.2, FOLLOW = 30.0;
	/** The smash: when it lands, when it ends, its reach round the giant (blocks), its chill (ticks), the rest after it (ticks). */
	static final int SMASH_HIT = 32, SMASH_END = 51, CHILL = 60, REST = 20;
	static final double SMASH_REACH = 3.5;
	/** How long it shatters after dying (ticks), and its death burst's damage and reach. */
	static final int DEATH_TICKS = 30;
	static final float BURST_DAMAGE = 3.0F;
	static final double BURST_REACH = 1.25;

	private static final EntityDataAccessor<Boolean> SMASH = SynchedEntityData.defineId(RimeGiant.class, EntityDataSerializers.BOOLEAN);
	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), WALK = RawAnimation.begin().thenLoop("walk"),
		ATTACK = RawAnimation.begin().thenPlay("attack"), DEATH = RawAnimation.begin().thenPlayAndHold("death");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public RimeGiant(EntityType<? extends RimeGiant> type, Level level) {
		super(type, level);
		this.xpReward = 10;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.ATTACK_KNOCKBACK, 1.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new FloatGoal(this));
		this.goalSelector.addGoal(3, new SmashGoal(this));
		this.goalSelector.addGoal(8, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(10, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(10, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SMASH, false);
	}

	public boolean smashing() {
		return this.entityData.get(SMASH);
	}

	void setSmashing(boolean smashing) {
		this.entityData.set(SMASH, smashing);
	}

	/** Fire hurts it twice over; frost never. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypes.FREEZE)) {
			return false;
		}
		// (flames, burning and fireballs; not lava, as the old mod had it)
		boolean fire = source.is(DamageTypeTags.IS_FIRE) && !source.is(DamageTypes.LAVA);
		return super.hurtServer(level, source, fire ? amount * 2.0F : amount);
	}

	@Override
	public boolean canFreeze() {
		return false;
	}

	@Override
	public void die(DamageSource source) {
		if (this.level() instanceof ServerLevel level && !this.isRemoved() && !this.dead) {
			Frost.burst(level, this.blockPosition(), this, BURST_DAMAGE, 1, BURST_REACH);
		}
		super.die(source);
	}

	/** It stands through its death animation, then shatters. */
	@Override
	protected void tickDeath() {
		this.deathTime++;
		if (this.deathTime >= DEATH_TICKS && this.level() instanceof ServerLevel level && !this.isRemoved()) {
			level.broadcastEntityEvent(this, (byte) 60);
			Frost.shatter(level, this.getX(), this.getY() + 0.5, this.getZ(), 600);
			this.remove(RemovalReason.KILLED);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<RimeGiant>("main", 0, test -> {
			RimeGiant me = test.animatable();
			if (me.isDeadOrDying()) {
				return test.setAndContinue(DEATH);
			}
			if (me.smashing()) {
				return test.setAndContinue(ATTACK);
			}
			return test.setAndContinue(test.isMoving() ? WALK : IDLE);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.HUSK_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.HUSK_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.DROWNED_DEATH;
	}

	/** Walks at its foe and, close enough, smashes the ground round it. */
	static final class SmashGoal extends Goal {
		private final RimeGiant giant;
		private int status, rest, repath;

		SmashGoal(RimeGiant giant) {
			this.giant = giant;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.giant.getTarget();
			return target != null && target.isAlive() && this.giant.canAttack(target);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			this.giant.setSmashing(false);
			this.status = 0;
			this.giant.setAggressive(false);
			this.giant.getNavigation().stop();
		}

		@Override
		public void tick() {
			LivingEntity target = this.giant.getTarget();
			if (target == null || !(this.giant.level() instanceof ServerLevel level)) {
				return;
			}
			this.giant.setAggressive(true);
			this.giant.getLookControl().setLookAt(target, 30.0F, 30.0F);
			this.rest = Math.max(this.rest - 1, 0);
			float reach = this.giant.getBbWidth() * 2.0F;
			if (!this.giant.smashing()) {
				if (--this.repath <= 0) {
					this.repath = 4 + this.giant.getRandom().nextInt(7);
					this.giant.getNavigation().moveTo(target, 1.0);
				}
				if (this.giant.distanceToSqr(target) <= reach * reach + target.getBbWidth() && this.rest <= 0) {
					this.giant.setSmashing(true);
				}
				return;
			}
			this.status++;
			this.giant.getNavigation().stop();
			this.giant.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 2, 20, false, false));
			if (this.status == SMASH_HIT) {
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.giant.getBoundingBox().inflate(SMASH_REACH),
					e -> e != this.giant && e.isAlive())) {
					if (this.giant.doHurtTarget(level, e)) {
						Frost.chill(e, CHILL, 0);
					}
				}
				Frost.shatter(level, this.giant.getX(), this.giant.getY() + 0.2, this.giant.getZ(), 150);
				level.playSound(null, this.giant.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.status >= SMASH_END) {
				this.giant.setSmashing(false);
				this.status = 0;
				this.rest = REST;
			}
		}
	}
}
