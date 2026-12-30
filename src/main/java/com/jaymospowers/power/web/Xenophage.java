package com.jaymospowers.power.web;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The Xenophage: a relentless symbiote-hunting predator of the Black Reef (model and animations ported from Symbiotes
 * Unleashed by Sev Champion / AiroSheanX64, with author permission, driven via GeckoLib 5). It smells out bonded
 * symbiote hosts and symbiote-inhabited creatures from afar, lunges in with alternating slashes and bone-crushing bites,
 * and deals extra damage while siphoning satiety from bonded hosts.
 */
public class Xenophage extends Monster implements GeoEntity {
	private static final double HEALTH = 110.0;
	private static final double ARMOR = 6.0;
	private static final double DAMAGE = 9.0;
	private static final double SPEED = 0.34;
	private static final double FOLLOW = 44.0;
	private static final float SYMBIOTE_BONUS_MULT = 1.35F;

	private static final int ACTION_NONE = 0;
	private static final int ACTION_EMERGE = 1;
	private static final int ACTION_SNIFF = 2;
	private static final int ACTION_ATTACK1 = 3;
	private static final int ACTION_ATTACK2 = 4;
	private static final int ACTION_BITE1 = 5;
	private static final int ACTION_BITE2 = 6;

	private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(Xenophage.class, EntityDataSerializers.INT);

	private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("Idle");
	private static final RawAnimation ANIM_WALK = RawAnimation.begin().thenLoop("Walk");
	private static final RawAnimation ANIM_RUN = RawAnimation.begin().thenLoop("Run");
	private static final RawAnimation ANIM_EMERGE = RawAnimation.begin().thenPlay("Emerge").thenLoop("Idle");
	private static final RawAnimation ANIM_SNIFF = RawAnimation.begin().thenPlay("Sniff").thenLoop("Idle");
	private static final RawAnimation ANIM_ATTACK1 = RawAnimation.begin().thenPlay("Attack1").thenLoop("Idle");
	private static final RawAnimation ANIM_ATTACK2 = RawAnimation.begin().thenPlay("Attack2").thenLoop("Idle");
	private static final RawAnimation ANIM_BITE1 = RawAnimation.begin().thenPlay("Bite1").thenLoop("Idle");
	private static final RawAnimation ANIM_BITE2 = RawAnimation.begin().thenPlay("Bite2").thenLoop("Idle");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int actionTicks;
	private int sniffCooldown = 120;

	public Xenophage(EntityType<? extends Xenophage> type, Level level) {
		super(type, level);
		this.xpReward = 28;
		this.setAction(ACTION_EMERGE, 32);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ARMOR, ARMOR)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.KNOCKBACK_RESISTANCE, 0.7);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ACTION, ACTION_NONE);
	}

	private void setAction(int action, int ticks) {
		this.entityData.set(ACTION, action);
		this.actionTicks = ticks;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		// (on the Reef it runs from the red one, unless that one has hit it: ReefHosts)
		this.goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(this, Player.class, (float) ReefHosts.SHY, 1.1D, 1.35D,
			target -> ReefWorld.is(this.level()) && ReefHosts.shuns(target) && target != this.getLastHurtByMob()));
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.25D, true));
		this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.85D));
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		// Hunts bonded symbiote hosts first from a long distance
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 5, true, false,
			(target, level) -> target instanceof Player p && WebSymbiote.isBonded(p) && !(ReefWorld.is(level) && ReefHosts.shuns(p))));
		// Also hunts symbiote-inhabited mobs
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
			(target, level) -> !(target instanceof Xenophage) && WebInhabit.isHost(target) && !Taken.is(target) && !ReefWorld.lives(target)));
		// Attacks any player who steps too close
		this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
			(target, level) -> !(ReefWorld.is(level) && ReefHosts.shuns(target))));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			return;
		}
		if (this.actionTicks > 0) {
			this.actionTicks--;
			if (this.actionTicks == 0) {
				this.entityData.set(ACTION, ACTION_NONE);
			}
		} else if (this.getTarget() == null) {
			this.sniffCooldown--;
			if (this.sniffCooldown <= 0) {
				this.sniffCooldown = 140 + this.random.nextInt(120);
				this.setAction(ACTION_SNIFF, 30);
				this.playSound(SoundEvents.WARDEN_SNIFF, 0.85F, 0.75F);
			}
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		int move = switch (this.random.nextInt(4)) {
			case 0 -> ACTION_ATTACK1;
			case 1 -> ACTION_ATTACK2;
			case 2 -> ACTION_BITE1;
			default -> ACTION_BITE2;
		};
		this.setAction(move, 16);
		boolean hit = super.doHurtTarget(level, target);
		if (hit && target instanceof ServerPlayer player && WebSymbiote.isBonded(player)) {
			// Symbiote hunter: deals bonus bite damage and drains a sliver of the symbiote's satiety
			float extra = (float)(DAMAGE * (SYMBIOTE_BONUS_MULT - 1.0F));
			player.hurtServer(level, this.damageSources().mobAttack(this), extra);
			WebSymbioteState st = WebSymbiote.state(player);
			if (st.satiety() > 0) {
				WebSymbiote.set(player, st.withSatiety(Math.max(0, st.satiety() - 8)));
			}
		}
		return hit;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return SoundEvents.RAVAGER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.RAVAGER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.RAVAGER_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.65F;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Xenophage>("main", 4, test -> {
			Xenophage self = test.animatable();
			int act = self.entityData.get(ACTION);
			if (act == ACTION_EMERGE) {
				return test.setAndContinue(ANIM_EMERGE);
			}
			if (act == ACTION_SNIFF) {
				return test.setAndContinue(ANIM_SNIFF);
			}
			if (act == ACTION_ATTACK1) {
				return test.setAndContinue(ANIM_ATTACK1);
			}
			if (act == ACTION_ATTACK2) {
				return test.setAndContinue(ANIM_ATTACK2);
			}
			if (act == ACTION_BITE1) {
				return test.setAndContinue(ANIM_BITE1);
			}
			if (act == ACTION_BITE2) {
				return test.setAndContinue(ANIM_BITE2);
			}
			if (test.isMoving()) {
				return test.setAndContinue(self.getTarget() != null ? ANIM_RUN : ANIM_WALK);
			}
			return test.setAndContinue(ANIM_IDLE);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
