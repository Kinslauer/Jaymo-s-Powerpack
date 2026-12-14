package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.EnumSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A Warmth, a little sun the Day Stalker calls up in his second phase (Soulslike Weaponry's {@code WarmthEntity}, as his: its
 * tamed kind comes with Powers' weapons). It hangs in the air and never moves; it throws fire at its foe three shots at a time,
 * and now and then warms every monster within sixteen blocks, itself too, with fire resistance, regeneration, resistance and
 * strength for ten seconds. Water hurts it, and it burns out after a minute.
 */
public class Warmth extends Monster implements GeoEntity {
	static final double HEALTH = 20.0, ARMOR = 0.0, DAMAGE = 6.0, SPEED = 0.23, FOLLOW = 48.0;
	static final int XP = 10;
	/** How long it lasts (ticks), how far its warming reaches (blocks), and how long the warming lasts (ticks). */
	static final int LIFE = 1200, WARM_REACH = 16, WARM_TICKS = 200;

	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(Warmth.class, EntityDataSerializers.INT);
	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), ATTACK = RawAnimation.begin().thenLoop("attack"),
		BUFF = RawAnimation.begin().thenLoop("buff");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public Warmth(EntityType<? extends Warmth> type, Level level) {
		super(type, level);
		this.xpReward = XP;
		this.setNoGravity(true);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(4, new FireGoal(this));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, 0);
	}

	/** 0 idle, 1 throwing fire, 2 warming. */
	int state() {
		return this.entityData.get(STATE);
	}

	void setState(int state) {
		this.entityData.set(STATE, state);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.level().addParticle(ParticleTypes.FLAME, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
		} else if (this.tickCount > LIFE && this.level() instanceof ServerLevel level) {
			this.kill(level);
		}
		if (this.tickCount == 1 && this.level() instanceof ServerLevel level) {
			this.flare(level);
		}
	}

	/** Its burst of sparks as it comes and goes. */
	private void flare(ServerLevel level) {
		level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY(0.5), this.getZ(), 60, 0.1, 0.1, 0.1, 0.25);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (this.level() instanceof ServerLevel level) {
			this.flare(level);
		}
	}

	@Override
	protected void tickDeath() {
		if (!this.level().isClientSide() && !this.isRemoved()) {
			this.level().broadcastEntityEvent(this, (byte) 60);
			this.remove(RemovalReason.KILLED);
		}
	}

	@Override
	public boolean isSensitiveToWater() {
		return true;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.LAVA_POP;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Souls.WARMTH_DIE;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Warmth>("attacks", 0, test -> switch (test.animatable().state()) {
			case 1 -> test.setAndContinue(ATTACK);
			case 2 -> test.setAndContinue(BUFF);
			default -> test.setAndContinue(IDLE);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	/** Throws fire at its foe, or warms the monsters round it. */
	static final class FireGoal extends Goal {
		private final Warmth warmth;
		private int cooldown, status;

		FireGoal(Warmth warmth) {
			this.warmth = warmth;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.warmth.getTarget();
			return target != null && target.isAlive() && this.warmth.canAttack(target);
		}

		@Override
		public void stop() {
			this.reset();
		}

		private void reset() {
			this.warmth.setState(0);
			this.cooldown = 60;
			this.status = 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			this.cooldown--;
			LivingEntity target = this.warmth.getTarget();
			if (target == null || !(this.warmth.level() instanceof ServerLevel level)) {
				return;
			}
			this.warmth.getLookControl().setLookAt(target, 10.0F, 10.0F);
			if (this.cooldown < 0 && this.warmth.state() == 0) {
				this.warmth.setState(this.warmth.getRandom().nextInt(5) == 1 ? 2 : 1);
			}
			switch (this.warmth.state()) {
				case 1 -> this.shoot(level, target);
				case 2 -> this.warm(level);
				default -> {
				}
			}
		}

		private void shoot(ServerLevel level, LivingEntity target) {
			this.status++;
			if (this.status == 7 || this.status == 15 || this.status == 21) {
				level.playSound(null, this.warmth.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.0F, 1.0F);
				Vec3 to = new Vec3(target.getX() - this.warmth.getX(), target.getY(0.5) - this.warmth.getY(0.5), target.getZ() - this.warmth.getZ());
				SmallFireball ball = new SmallFireball(level, this.warmth, to.normalize());
				ball.setPos(ball.getX(), this.warmth.getY(0.5), ball.getZ());
				level.addFreshEntity(ball);
			}
			if (this.status >= 28) {
				this.reset();
			}
		}

		private void warm(ServerLevel level) {
			this.status++;
			if (this.status == 1) {
				level.playSound(null, this.warmth.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.status == 30) {
				level.playSound(null, this.warmth.blockPosition(), Souls.WARMTH_BUFF, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
			if (this.status == 35) {
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.warmth.getBoundingBox().inflate(WARM_REACH), e -> e instanceof Enemy)) {
					warmUp(e);
				}
			}
			if (this.status >= 40) {
				this.reset();
			}
		}

		private static void warmUp(LivingEntity e) {
			e.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, WARM_TICKS, 0));
			e.addEffect(new MobEffectInstance(MobEffects.REGENERATION, WARM_TICKS, 0));
			e.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, WARM_TICKS, 0));
			e.addEffect(new MobEffectInstance(MobEffects.STRENGTH, WARM_TICKS, 0));
		}
	}
}
