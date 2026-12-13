package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Withered Demon (Soulslike Weaponry): a burnt, horned brute of the crimson forests. It hunts players and wither
 * skeletons, swings a heavy blow that throws its foe upward, and calls its kind when struck. Fire can't touch it; healing
 * harms it and harm heals.
 */
public class WitheredDemon extends Monster implements GeoEntity {
	static final double HEALTH = 80.0, ARMOR = 2.0, DAMAGE = 12.0, SPEED = 0.12, FOLLOW = 35.0, CHASE = 1.7;
	static final int XP = 20, DEATH_TICKS = 40;
	/** Its swing: the tick its blow lands, how long it lasts, and its rest after. */
	static final int SWING_HIT = 10, SWING_TICKS = 30, SWING_REST = 20;
	/** How hard its blow throws a foe upward (less for those who stand firm). */
	static final double THROW_UP = 0.4;

	private static final EntityDataAccessor<Boolean> SWINGING = SynchedEntityData.defineId(WitheredDemon.class, EntityDataSerializers.BOOLEAN);
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), WALK = RawAnimation.begin().thenLoop("walk"),
		ATTACK = RawAnimation.begin().thenPlay("attack"), DEATH = RawAnimation.begin().thenPlayAndHold("death");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public WitheredDemon(EntityType<? extends WitheredDemon> type, Level level) {
		super(type, level);
		this.xpReward = XP;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
			.add(Attributes.ATTACK_KNOCKBACK, 2.0);
	}

	/** Spawns only on crimson nylium (not wart), never on peaceful. */
	public static boolean canSpawn(EntityType<WitheredDemon> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		return level.getDifficulty() != Difficulty.PEACEFUL && level.getBlockState(pos.below()).is(Blocks.CRIMSON_NYLIUM)
			&& Mob.checkMobSpawnRules(type, level, reason, pos, random);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new SwingGoal(this));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, WitherSkeleton.class, true));
		this.targetSelector.addGoal(3, new HurtByTargetGoal(this).setAlertOthers());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SWINGING, false);
	}

	boolean swinging() {
		return this.entityData.get(SWINGING);
	}

	void setSwinging(boolean swinging) {
		this.entityData.set(SWINGING, swinging);
	}

	/** Its blow: half its strength plus up to its whole strength again, and a throw upward. */
	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		float f = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
		float amount = (int) f > 0 ? f / 2.0F + this.random.nextInt((int) f) : f;
		boolean hit = target.hurtServer(level, this.damageSources().mobAttack(this), amount);
		if (hit) {
			double firm = target instanceof LivingEntity living ? living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0.0;
			target.setDeltaMovement(target.getDeltaMovement().add(0.0, THROW_UP * Math.max(0.0, 1.0 - firm), 0.0));
			target.needsSync = true;
		}
		return hit;
	}

	@Override
	public float getSecondsToDisableBlocking() {
		return 5.0F;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide() && this.random.nextFloat() < 0.05F) {
			this.level().addParticle(ParticleTypes.FLAME, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
		}
	}

	@Override
	protected void tickDeath() {
		this.deathTime++;
		if (this.level() instanceof ServerLevel level && this.deathTime >= DEATH_TICKS && !this.isRemoved()) {
			level.broadcastEntityEvent(this, (byte) 60);
			this.remove(Entity.RemovalReason.KILLED);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<WitheredDemon>("move", 0, test -> {
			WitheredDemon demon = test.animatable();
			return test.setAndContinue(demon.isDeadOrDying() ? DEATH : demon.swinging() ? ATTACK : test.isMoving() ? WALK : IDLE);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return Souls.DEMON_IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Souls.DEMON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Souls.DEMON_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(Souls.DEMON_WALK, 0.15F, 1.0F);
	}

	/** Runs at its foe and swings once close: the blow lands partway through, if it's still in reach. */
	static final class SwingGoal extends Goal {
		private final WitheredDemon demon;
		private int status, rest, repath;

		SwingGoal(WitheredDemon demon) {
			this.demon = demon;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.demon.getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.demon.setAggressive(true);
			this.repath = 0;
		}

		@Override
		public void stop() {
			this.demon.setAggressive(false);
			this.demon.setSwinging(false);
			this.status = 0;
			this.demon.getNavigation().stop();
		}

		private double reach(LivingEntity target) {
			double r = this.demon.getBbWidth() * 2.0;
			return r * r + target.getBbWidth();
		}

		@Override
		public void tick() {
			LivingEntity target = this.demon.getTarget();
			if (target == null) {
				return;
			}
			this.demon.getLookControl().setLookAt(target, 30.0F, 30.0F);
			double dist = this.demon.distanceToSqr(target);
			if (--this.repath <= 0) {
				this.repath = 4 + this.demon.getRandom().nextInt(7);
				this.demon.getNavigation().moveTo(target, CHASE);
			}
			this.rest--;
			if (!this.demon.swinging() && dist <= this.reach(target) && this.rest <= 0) {
				this.demon.setSwinging(true);
				this.status = 0;
			}
			if (this.demon.swinging()) {
				this.status++;
				if (this.status == SWING_HIT && dist <= this.reach(target) && this.demon.level() instanceof ServerLevel level) {
					this.demon.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					this.demon.doHurtTarget(level, target);
				}
				if (this.status >= SWING_TICKS) {
					this.demon.setSwinging(false);
					this.status = 0;
					this.rest = SWING_REST;
				}
			}
		}
	}
}
