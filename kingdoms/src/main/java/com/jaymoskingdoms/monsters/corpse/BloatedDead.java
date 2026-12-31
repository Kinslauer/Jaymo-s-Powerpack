package com.jaymoskingdoms.monsters.corpse;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.PowersCompat;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * The bloated dead (Hunter's Road 3, row B5), and with its own type the spined bloated dead: a gas-swollen corpse that
 * staggers after the living. Close in it swells (a red glint and the incoming-blow cue: it can't be parried, only blocked or
 * stepped away from) and slams its whole bulk forward. When it dies it bursts: gore all round that hurts whoever is near and
 * turns their stomach (nausea and hunger), and a spined one throws out its splinters of bone, which cut whoever they hit.
 * It walks in the swamps and the caves, and with a grave-brute's band ({@link GraveBrute}).
 */
public class BloatedDead extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 26.0, SPEED = 0.18, DAMAGE = 4.0, ARMOR = 0.0, FOLLOW = 24.0;
	/** The swell: begun this close (blocks); its wind-up (ticks), and then the slam's harm and its reach. */
	static final double SWELL_REACH = 2.6;
	static final int SWELL_TICKS = 24, SWELL_COOLDOWN = 70;
	static final float SLAM_DAMAGE = 7.0F;
	static final double SLAM_REACH = 3.0, SLAM_PUSH = 0.7;
	/** The burst: how far it reaches (blocks), its harm at the heart of it, and the sickness (ticks). */
	static final double BURST_REACH = 3.5;
	static final float BURST_DAMAGE = 6.0F;
	static final int BURST_NAUSEA = 160, BURST_HUNGER = 300;
	/** A spined one's splinters: how far they fly, and the harm of each that strikes. */
	static final double SPINE_REACH = 5.0;
	static final float SPINE_DAMAGE = 3.0F;

	static final EntityDataAccessor<Boolean> SWELLING = SynchedEntityData.defineId(BloatedDead.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final RawAnimation idle, walk, run, attack, swell, burst;
	private long swellReady;

	public BloatedDead(EntityType<? extends BloatedDead> type, Level level) {
		super(type, level);
		this.xpReward = 8;
		String a = "animation." + (this.spined() ? "bloated_dead_spined" : "bloated_dead") + ".";
		this.idle = RawAnimation.begin().thenLoop(a + "idle");
		this.walk = RawAnimation.begin().thenLoop(a + "walk");
		this.run = RawAnimation.begin().thenLoop(a + "run");
		this.attack = RawAnimation.begin().thenPlay(a + "attack");
		this.swell = RawAnimation.begin().thenPlayAndHold(a + "swell");
		this.burst = RawAnimation.begin().thenPlayAndHold(a + "burst");
	}

	public static AttributeSupplier.Builder createAttributes(boolean spined) {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, spined ? HEALTH + 6.0 : HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.ARMOR, spined ? 3.0 : ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.KNOCKBACK_RESISTANCE, 0.5);
	}

	/** In the swamps after dark, or down in the dark of the caves. */
	public static boolean checkSpawn(EntityType<BloatedDead> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return Monster.checkMonsterSpawnRules(type, level, reason, pos, random)
			&& (level.canSeeSky(pos) ? level.getLevel().isDarkOutside() : pos.getY() < CorpseEaters.CAVE_TOP);
	}

	public boolean spined() {
		return this.getType() == CorpseEaters.BLOATED_DEAD_SPINED;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SWELLING, false);
	}

	public boolean swelling() {
		return this.entityData.get(SWELLING);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Swell());
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, false));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
		}
		return hit;
	}

	@Override
	public void die(DamageSource source) {
		if (this.level() instanceof ServerLevel level && !this.isRemoved() && !this.dead) {
			this.triggerAnim("action", "burst");
			this.burst(level);
		}
		super.die(source);
	}

	/** It bursts: gore all round, harm and a turned stomach for whoever is near, and a spined one's splinters fly. */
	private void burst(ServerLevel level) {
		Vec3 at = this.position().add(0.0, this.getBbHeight() * 0.5, 0.0);
		level.playSound(null, this.blockPosition(), SoundEvents.SLIME_DEATH, SoundSource.HOSTILE, 1.6F, 0.5F);
		level.playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.5F, 1.6F);
		level.sendParticles(PowersCompat.blood(0x5C2A18, 1.6F), at.x, at.y, at.z, 60, 0.9, 0.7, 0.9, 0.15);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.ROTTEN_FLESH), at.x, at.y, at.z, 24, 0.5, 0.4, 0.5, 0.25);
		level.sendParticles(ParticleTypes.SNEEZE, at.x, at.y, at.z, 30, 1.2, 0.6, 1.2, 0.02);
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(this.spined() ? SPINE_REACH : BURST_REACH),
			e -> e != this && e.isAlive() && !(e instanceof BloatedDead))) {
			double d = near.distanceTo(this);
			if (d <= BURST_REACH && this.hasLineOfSight(near)) {
				float share = (float) Math.max(0.25, 1.0 - d / BURST_REACH);
				near.hurtServer(level, this.damageSources().mobAttack(this), BURST_DAMAGE * share);
				near.addEffect(new MobEffectInstance(MobEffects.NAUSEA, BURST_NAUSEA, 0), this);
				near.addEffect(new MobEffectInstance(MobEffects.HUNGER, BURST_HUNGER, 1), this);
			}
			if (this.spined() && this.hasLineOfSight(near) && this.random.nextFloat() < 0.75F) {
				// a splinter of bone strikes them: a cut (Powers' wounds bleed a cut)
				near.hurtServer(level, this.damageSources().sting(this), SPINE_DAMAGE);
				level.sendParticles(PowersCompat.blood(0x8A0E0E, 1.0F), near.getX(), near.getY() + near.getBbHeight() * 0.6, near.getZ(), 8, 0.2, 0.3, 0.2, 0.05);
			}
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<BloatedDead>("move", 4, test -> {
			BloatedDead b = test.animatable();
			if (b.swelling()) {
				return test.setAndContinue(b.swell);
			}
			return test.setAndContinue(!test.isMoving() ? b.idle : b.isAggressive() ? b.run : b.walk);
		}));
		controllers.add(new AnimationController<BloatedDead>("action", test -> PlayState.STOP).triggerableAnim("attack", this.attack)
			.triggerableAnim("burst", this.burst));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.ZOMBIE_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.SLIME_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.ZOMBIE_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.55F;
	}

	/** The swell and slam: a red glint, the belly swelling, then its whole weight thrown forward. */
	class Swell extends Goal {
		private int ticks;

		Swell() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = BloatedDead.this.getTarget();
			return foe != null && foe.isAlive() && BloatedDead.this.level().getGameTime() >= BloatedDead.this.swellReady
				&& BloatedDead.this.distanceToSqr(foe) <= SWELL_REACH * SWELL_REACH && BloatedDead.this.hasLineOfSight(foe);
		}

		@Override
		public boolean canContinueToUse() {
			return this.ticks < SWELL_TICKS && BloatedDead.this.getTarget() != null;
		}

		@Override
		public void start() {
			this.ticks = 0;
			BloatedDead.this.getNavigation().stop();
			BloatedDead.this.entityData.set(SWELLING, true);
			BloatedDead.this.playSound(SoundEvents.PUFFER_FISH_BLOW_UP, 1.0F, 0.5F);
			if (BloatedDead.this.level() instanceof ServerLevel level) {
				PowersCompat.tellGlint(level, BloatedDead.this.getEyePosition(), true, SWELL_TICKS, BloatedDead.this);
				PowersCompat.tellIncoming(BloatedDead.this, BloatedDead.this.getTarget(), SWELL_TICKS, true);
			}
		}

		@Override
		public void stop() {
			BloatedDead.this.entityData.set(SWELLING, false);
			BloatedDead.this.swellReady = BloatedDead.this.level().getGameTime() + SWELL_COOLDOWN;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity foe = BloatedDead.this.getTarget();
			if (foe == null || !(BloatedDead.this.level() instanceof ServerLevel level)) {
				return;
			}
			BloatedDead.this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
			if (++this.ticks != SWELL_TICKS) {
				return;
			}
			BloatedDead.this.playSound(SoundEvents.SLIME_SQUISH, 1.4F, 0.4F);
			if (BloatedDead.this.distanceToSqr(foe) > SLAM_REACH * SLAM_REACH) {
				return;
			}
			BloatedDead.this.addTag(MobCombat.UNPARRYABLE_TAG);
			try {
				if (foe.hurtServer(level, BloatedDead.this.damageSources().mobAttack(BloatedDead.this), SLAM_DAMAGE)) {
					Vec3 push = foe.position().subtract(BloatedDead.this.position());
					Vec3 flat = new Vec3(push.x, 0.0, push.z);
					if (flat.lengthSqr() > 1.0e-4) {
						flat = flat.normalize().scale(SLAM_PUSH);
						foe.setDeltaMovement(foe.getDeltaMovement().add(flat.x, 0.25, flat.z));
						foe.syncVelocity = true;
					}
				}
			} finally {
				BloatedDead.this.removeTag(MobCombat.UNPARRYABLE_TAG);
			}
		}
	}
}
