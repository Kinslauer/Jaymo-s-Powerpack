package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Soulmass, a hulking cage of bone and grasping claws that the souls of the dead have heaped together: Soulslike Weaponry's
 * {@code Soulmass}, rewritten. It doesn't chase its foe but stands and works on it from where it is: claps up lines and rings
 * of fangs, drinks the life out of it down a beam of souls, and smashes the ground to raise four Familiar Ghosts
 * ({@link SoulReaperGhost}) round it. Dying, it gives itself up: it bursts, and the monsters round it are weakened, slowed and
 * hurt. Here it's always hostile (the original's taming and sitting come with the Soul Reaper, a Powers weapon, that calls it
 * up).
 */
public class Soulmass extends Remnant implements GeoEntity {
	static final double HEALTH = 75.0, ARMOR = 10.0, DAMAGE = 8.0, SPEED = 0.28, FOLLOW = 20.0;
	/** How long it takes giving itself up (ticks), and how far round it the monsters feel it (blocks). */
	static final int SACRIFICE_TICKS = 60;
	static final double SACRIFICE_REACH = 16.0;
	/** The sacrifice's slowness and weakness (ticks, level from 0). */
	static final int SACRIFICE_EFFECT = 80, SACRIFICE_LEVEL = 1;
	/** The beam: how far it reaches (squared, and squared for its hits), its damage (of its attack), its heal per hit. */
	static final double BEAM_REACH_SQR = 140.0, BEAM_HIT_SQR = 130.0;
	static final float BEAM_DAMAGE = 0.8F, BEAM_HEAL = 2.0F;

	private static final EntityDataAccessor<Boolean> CLAP = SynchedEntityData.defineId(Soulmass.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> SMASH = SynchedEntityData.defineId(Soulmass.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> START_BEAM = SynchedEntityData.defineId(Soulmass.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> STOP_BEAM = SynchedEntityData.defineId(Soulmass.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> BEAMING = SynchedEntityData.defineId(Soulmass.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> SACRIFICE = SynchedEntityData.defineId(Soulmass.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<BlockPos> BEAM_AT = SynchedEntityData.defineId(Soulmass.class, EntityDataSerializers.BLOCK_POS);
	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), SACRIFICING = RawAnimation.begin().thenPlayAndHold("sacrifice"),
		STARTING_BEAM = RawAnimation.begin().thenPlay("start_beam"), STOPPING_BEAM = RawAnimation.begin().thenPlay("stop_beam"),
		BEAM = RawAnimation.begin().thenLoop("beaming"), CLAPPING = RawAnimation.begin().thenPlay("clap"),
		SMASHING = RawAnimation.begin().thenPlay("smash_ground");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** The ghosts it raised (it raises no more while any stand). */
	private final List<UUID> summons = new ArrayList<>();

	public Soulmass(EntityType<? extends Soulmass> type, Level level) {
		super(type, level);
		this.xpReward = 30;
	}

	public static AttributeSupplier.Builder createSoulmassAttributes() {
		return Remnant.createAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.ARMOR, ARMOR);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(2, new SoulmassGoal(this));
		super.registerGoals();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(CLAP, false);
		builder.define(SMASH, false);
		builder.define(START_BEAM, false);
		builder.define(STOP_BEAM, false);
		builder.define(BEAMING, false);
		builder.define(SACRIFICE, false);
		builder.define(BEAM_AT, BlockPos.ZERO);
	}

	boolean clapping() {
		return this.entityData.get(CLAP);
	}

	boolean smashing() {
		return this.entityData.get(SMASH);
	}

	boolean startingBeam() {
		return this.entityData.get(START_BEAM);
	}

	boolean stoppingBeam() {
		return this.entityData.get(STOP_BEAM);
	}

	boolean beaming() {
		return this.entityData.get(BEAMING);
	}

	boolean sacrificing() {
		return this.entityData.get(SACRIFICE);
	}

	/** Whether it's in the middle of any of its attacks. */
	boolean busy() {
		return this.clapping() || this.smashing() || this.startingBeam() || this.beaming() || this.stoppingBeam();
	}

	void setClapping(boolean on) {
		this.entityData.set(CLAP, on);
	}

	void setSmashing(boolean on) {
		this.entityData.set(SMASH, on);
	}

	void setStartingBeam(boolean on) {
		this.entityData.set(START_BEAM, on);
	}

	void setStoppingBeam(boolean on) {
		this.entityData.set(STOP_BEAM, on);
	}

	void setBeaming(boolean on) {
		this.entityData.set(BEAMING, on);
	}

	void aimBeam(double x, double y, double z) {
		this.entityData.set(BEAM_AT, BlockPos.containing(x, y, z));
	}

	void resetAttacks() {
		this.setClapping(false);
		this.setSmashing(false);
		this.setBeaming(false);
		this.setStartingBeam(false);
		this.setStoppingBeam(false);
	}

	/** Whether any ghost it raised still stands; forgets them once none does. */
	boolean summonsAlive(ServerLevel level) {
		for (UUID id : this.summons) {
			Entity e = level.getEntity(id);
			if (e != null && e.isAlive()) {
				return true;
			}
		}
		this.summons.clear();
		return false;
	}

	@Override
	protected boolean mayCarryShield() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			this.level().addParticle(ParticleTypes.LARGE_SMOKE, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide() || !this.beaming() || this.isDeadOrDying()) {
			return;
		}
		// the beam of souls, from over its head to its foe
		BlockPos at = this.entityData.get(BEAM_AT);
		double dx = at.getX() - this.getX(), dy = at.getY() - this.getEyeY(), dz = at.getZ() - this.getZ();
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len > 0.0) {
			dx /= len;
			dy /= len;
			dz /= len;
		}
		double j = this.random.nextDouble();
		for (int i = 0; i < 10; i++) {
			j += 0.5 + this.random.nextDouble();
			double x = this.getX() + dx * j, y = this.getEyeY() + 1.0 + dy * j, z = this.getZ() + dz * j;
			this.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, x, y, z, 0.0, 0.0, 0.0);
			this.level().addParticle(ParticleTypes.SOUL, x, y, z, 0.0, 0.0, 0.0);
		}
		this.soulCircle(this.getX(), this.getEyeY() + 1.0, this.getZ());
	}

	/** A small ball of soul fire (a Fibonacci sphere of 30 points). */
	private void soulCircle(double x, double y, double z) {
		double points = 30.0;
		double phi = Math.PI * (3.0 - Math.sqrt(5.0));
		for (int i = 0; i < points; i++) {
			double vy = 1.0 - (i / (points - 1.0)) * 2.0;
			double radius = Math.sqrt(1.0 - vy * vy);
			double theta = phi * i;
			this.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, true, false, x + Math.cos(theta) * radius / 2.0, y + vy / 2.0,
				z + Math.sin(theta) * radius / 2.0, 0.0, 0.0, 0.0);
		}
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		this.resetAttacks();
		this.entityData.set(SACRIFICE, true);
	}

	/** It gives itself up through its death animation, then bursts. */
	@Override
	protected void tickDeath() {
		this.deathTime++;
		if (this.deathTime >= SACRIFICE_TICKS && this.level() instanceof ServerLevel level && !this.isRemoved()) {
			level.broadcastEntityEvent(this, (byte) 60);
			double y = this.getY() + this.getBbHeight() / 2.0;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), y, this.getZ(), 400, 1.5, 1.5, 1.5, 0.15);
			level.sendParticles(ParticleTypes.WITCH, this.getX(), y, this.getZ(), 300, 1.5, 1.5, 1.5, 0.15);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), y, this.getZ(), 300, 1.5, 1.5, 1.5, 0.15);
			level.playSound(null, this.blockPosition(), Souls.DAWNBREAKER, SoundSource.HOSTILE, 1.0F, 1.0F);
			this.sacrifice(level);
			this.remove(RemovalReason.KILLED);
		}
	}

	/** The monsters round it (not the dead it's kin to) are slowed, weakened and hurt for twice its attack. */
	private void sacrifice(ServerLevel level) {
		float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 2.0F;
		for (Monster m : level.getEntitiesOfClass(Monster.class, new AABB(this.blockPosition()).inflate(SACRIFICE_REACH),
			e -> e != this && e.isAlive() && !(e instanceof Remnant))) {
			m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SACRIFICE_EFFECT, SACRIFICE_LEVEL));
			m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, SACRIFICE_EFFECT, SACRIFICE_LEVEL));
			m.hurtServer(level, this.damageSources().magic(), damage);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Soulmass>("main", 0, test -> {
			Soulmass me = test.animatable();
			if (me.sacrificing()) {
				return test.setAndContinue(SACRIFICING);
			}
			if (me.startingBeam()) {
				return test.setAndContinue(STARTING_BEAM);
			}
			if (me.stoppingBeam()) {
				return test.setAndContinue(STOPPING_BEAM);
			}
			if (me.beaming()) {
				return test.setAndContinue(BEAM);
			}
			if (me.clapping()) {
				return test.setAndContinue(CLAPPING);
			}
			if (me.smashing()) {
				return test.setAndContinue(SMASHING);
			}
			return test.setAndContinue(IDLE);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return Souls.SOULMASS_IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WITHER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.TOTEM_USE;
	}

	/**
	 * Its fight, standing where it is: claps (fangs at its foe), and now and then a beam of souls that drinks its foe's life,
	 * or a smash that raises four ghosts when none of its last are left.
	 */
	static final class SoulmassGoal extends Goal {
		/** Where round it the smash raises its ghosts. */
		private static final int[][] CORNERS = {{4, 4}, {-4, 4}, {4, -4}, {-4, -4}};
		private final Soulmass mass;
		private int cooldown, uniqueCooldown, status, next;

		SoulmassGoal(Soulmass mass) {
			this.mass = mass;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.mass.getTarget();
			return target != null && target.isAlive() && this.mass.canAttack(target);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			this.mass.resetAttacks();
			this.mass.setAggressive(false);
			this.reset(10, 10);
		}

		private void newAttack() {
			this.next = this.mass.getRandom().nextInt(5);
		}

		private void reset(int unique, int cooldown) {
			this.cooldown = cooldown;
			this.uniqueCooldown = unique;
			this.status = 0;
			this.newAttack();
		}

		@Override
		public void tick() {
			if (this.cooldown > -1) {
				this.cooldown--;
			}
			if (this.uniqueCooldown > -1) {
				this.uniqueCooldown--;
			}
			LivingEntity target = this.mass.getTarget();
			if (target == null || !(this.mass.level() instanceof ServerLevel level)) {
				return;
			}
			double dist = this.mass.distanceToSqr(target);
			this.mass.setAggressive(true);
			this.mass.getLookControl().setLookAt(target.getX(), target.getEyeY(), target.getZ());

			if (this.cooldown < 0 && !this.mass.busy()) {
				if (this.next > 1) {
					this.mass.setClapping(true);
				} else if (this.uniqueCooldown > 10) {
					this.newAttack();
				}
				if (this.uniqueCooldown < 0) {
					if (this.next == 0) {
						this.mass.setStartingBeam(true);
						this.reset(80, 50);
					} else if (this.next == 1) {
						if (!this.mass.summonsAlive(level)) {
							this.mass.setSmashing(true);
						} else {
							this.newAttack();
						}
					}
				}
			}

			if (this.mass.clapping()) {
				this.status++;
				if (this.status == 5) {
					this.castFangs(level, target);
				} else if (this.status >= 20) {
					this.mass.setClapping(false);
					this.reset(0, 10);
				}
			}
			if (this.mass.smashing()) {
				this.status++;
				if (this.status == 10) {
					this.raiseGhosts(level, target);
				} else if (this.status >= 20) {
					this.mass.setSmashing(false);
					this.reset(100, 10);
				}
			}
			if (this.mass.startingBeam()) {
				this.status++;
				if (this.status == 12) {
					this.mass.setBeaming(true);
					this.status = 0;
					this.mass.setStartingBeam(false);
				}
			}
			if (this.mass.beaming()) {
				this.status++;
				if (this.status > 30 || !target.isAlive() || dist > BEAM_REACH_SQR) {
					this.mass.setBeaming(false);
					this.mass.setStoppingBeam(true);
					this.status = 0;
				}
				this.mass.aimBeam(target.getX(), target.getEyeY(), target.getZ());
				if (this.status % 5 == 0 && dist < BEAM_HIT_SQR) {
					float damage = (float) this.mass.getAttributeValue(Attributes.ATTACK_DAMAGE) * BEAM_DAMAGE;
					target.hurtServer(level, this.mass.damageSources().mobAttack(this.mass), damage);
					this.mass.heal(BEAM_HEAL);
					level.playSound(null, target.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.0F, 1.0F);
				}
			}
			if (this.mass.stoppingBeam()) {
				this.status++;
				if (this.status == 12) {
					this.mass.setStoppingBeam(false);
					this.reset(150, 10);
				}
			}
		}

		/** Four Familiar Ghosts, one at each corner round it, set on its foe. */
		private void raiseGhosts(ServerLevel level, LivingEntity target) {
			for (int[] c : CORNERS) {
				double x = this.mass.getX() + c[0], y = this.mass.getY() + 0.1, z = this.mass.getZ() + c[1];
				level.sendParticles(ParticleTypes.SOUL, x, y + 1.0, z, 50, 0.3, 0.8, 0.3, 0.05);
				level.playSound(null, target.blockPosition(), Souls.NIGHTFALL_SPAWN, SoundSource.HOSTILE, 0.6F, 1.0F);
				Mob ghost = Souls.SOUL_REAPER_GHOST.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (ghost == null) {
					continue;
				}
				ghost.snapTo(x, y, z, this.mass.getYRot(), 0.0F);
				ghost.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(x, y, z)), EntitySpawnReason.MOB_SUMMONED, null);
				ghost.setTarget(target);
				level.addFreshEntity(ghost);
				this.mass.summons.add(ghost.getUUID());
			}
		}

		/** The evoker's spell: close in, two rings of fangs round it; further off, a line of sixteen out to its foe. */
		private void castFangs(ServerLevel level, LivingEntity target) {
			double minY = Math.min(target.getY(), this.mass.getY());
			double maxY = Math.max(target.getY(), this.mass.getY()) + 1.0;
			float f = (float) Mth.atan2(target.getZ() - this.mass.getZ(), target.getX() - this.mass.getX());
			if (this.mass.distanceToSqr(target) < 9.0) {
				for (int i = 0; i < 5; i++) {
					float g = f + i * (float) Math.PI * 0.4F;
					this.fang(level, this.mass.getX() + Mth.cos(g) * 1.5, this.mass.getZ() + Mth.sin(g) * 1.5, minY, maxY, g, 0);
				}
				for (int i = 0; i < 8; i++) {
					float g = f + i * (float) Math.PI * 2.0F / 8.0F + 1.2566371F;
					this.fang(level, this.mass.getX() + Mth.cos(g) * 2.5, this.mass.getZ() + Mth.sin(g) * 2.5, minY, maxY, g, 3);
				}
			} else {
				for (int i = 0; i < 16; i++) {
					double h = 1.25 * (i + 1);
					this.fang(level, this.mass.getX() + Mth.cos(f) * h, this.mass.getZ() + Mth.sin(f) * h, minY, maxY, f, i);
				}
			}
		}

		private void fang(ServerLevel level, double x, double z, double minY, double maxY, float yaw, int warmup) {
			Spots.ground(level, x, z, minY, maxY, warmup, yaw, (pos, delay, facing) ->
				level.addFreshEntity(new EvokerFangs(level, pos.x, pos.y, pos.z, facing, delay, this.mass)));
		}
	}
}
