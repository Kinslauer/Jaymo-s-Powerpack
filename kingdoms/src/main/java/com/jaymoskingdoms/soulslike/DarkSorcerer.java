package com.jaymoskingdoms.soulslike;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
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
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * A Dark Sorcerer, the Returning Knight's healer: Soulslike Weaponry's {@code DarkSorcerer}, rewritten. With the knight
 * near it beams its life into him (half a heart a tick, more for each foe on him); with no knight near it beams its foe
 * instead, a heart every half second. It keeps its distance while it beams.
 */
public class DarkSorcerer extends Monster {
	static final double HEALTH = 10.0, DAMAGE = 2.0, SPEED = 0.3, FOLLOW = 25.0;
	/** How far its beam reaches (squared), and how near it comes before it stands to beam (squared). */
	static final double BEAM_REACH_SQ = 150.0, STAND_SQ = 100.0;
	/** What its beam heals the knight each tick, and more for each foe on him. */
	static final float HEAL = 0.5F, HEAL_PER_FOE = 0.5F;
	/** What its beam does to a foe, and how often (ticks). */
	static final float BEAM_DAMAGE = 2.0F;
	static final int BEAM_EVERY = 10;
	/** Its two colours of soul smoke while it beams. */
	static final int TEAL = 0xFF4EFCDF, VIOLET = 0xFF4B2080;

	private static final EntityDataAccessor<Integer> BEAMING = SynchedEntityData.defineId(DarkSorcerer.class, EntityDataSerializers.INT);

	public DarkSorcerer(EntityType<? extends DarkSorcerer> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE);
	}

	/**
	 * They spawn only where the Cathedral of Resurrection calls them (its spawn overrides; no biome adds them), lit lamps or
	 * not, and never on peaceful.
	 */
	public static boolean canSpawn(EntityType<DarkSorcerer> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		return level.getDifficulty() != Difficulty.PEACEFUL && Mob.checkMobSpawnRules(type, level, reason, pos, random);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new BeamGoal(this));
		this.goalSelector.addGoal(8, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(10, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(10, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, ReturningKnight.class, Remnant.class, DarkSorcerer.class));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(BEAMING, -1);
	}

	/** What it beams now, if anything. */
	public Entity beaming() {
		int id = this.entityData.get(BEAMING);
		return id < 0 ? null : this.level().getEntity(id);
	}

	void beam(Entity at) {
		this.entityData.set(BEAMING, at == null ? -1 : at.getId());
	}

	/** The nearest living Returning Knight in its sight range, the one it serves. */
	ReturningKnight knight() {
		List<ReturningKnight> near = this.level().getEntitiesOfClass(ReturningKnight.class, this.getBoundingBox().inflate(FOLLOW),
			k -> k.isAlive() && !k.isDeadOrDying());
		ReturningKnight best = null;
		for (ReturningKnight k : near) {
			if (best == null || this.distanceToSqr(k) < this.distanceToSqr(best)) {
				best = k;
			}
		}
		return best;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		Entity at = this.level().isClientSide() ? this.beaming() : null;
		if (at == null) {
			return;
		}
		Vec3 from = this.getEyePosition(), to = at.getEyePosition();
		Vec3 dir = to.subtract(from);
		double len = dir.length();
		if (len < 1.0E-3) {
			return;
		}
		dir = dir.scale(1.0 / len);
		double d = this.random.nextDouble();
		for (int i = 0; i < 10 && d < len; i++) {
			d += 0.5 + this.random.nextDouble();
			this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, from.x + dir.x * d, from.y + dir.y * d, from.z + dir.z * d, 0.0, 0.0, 0.0);
			this.level().addParticle(ParticleTypes.GLOW, from.x + dir.x * d, from.y + dir.y * d, from.z + dir.z * d, 0.0, 0.0, 0.0);
		}
		float body = this.yBodyRot * Mth.DEG_TO_RAD + Mth.cos(this.tickCount * 0.6662F) * 0.25F;
		double c = Mth.cos(body) * 0.5, s = Mth.sin(body) * 0.5;
		double vx = this.random.nextDouble() - 0.5 + this.random.nextGaussian() * 0.15, vz = this.random.nextDouble() - 0.5
			+ this.random.nextGaussian() * 0.15, vy = this.random.nextDouble() - 0.5 + this.random.nextDouble() * 0.5;
		this.level().addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, TEAL), this.getX() + c, this.getY() + 1.8, this.getZ() + s, vx, vy, vz);
		this.level().addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, VIOLET), this.getX() - c, this.getY() + 1.8, this.getZ() - s, vx, vy, vz);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.EVOKER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.EVOKER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.EVOKER_DEATH;
	}

	/** Beams the knight's life back to him, or beams its foe; walks in till it's near enough. */
	static final class BeamGoal extends Goal {
		/** How often it looks for a new path (ticks). */
		static final int REPATH = 10;

		private final DarkSorcerer me;
		private int attackTicks, repath;

		BeamGoal(DarkSorcerer me) {
			this.me = me;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		private LivingEntity subject() {
			ReturningKnight knight = this.me.knight();
			if (knight != null) {
				return knight;
			}
			LivingEntity target = this.me.getTarget();
			return target != null && target.isAlive() && this.me.canAttack(target) ? target : null;
		}

		@Override
		public boolean canUse() {
			return this.subject() != null;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void stop() {
			this.me.beam(null);
			this.me.getNavigation().stop();
		}

		@Override
		public void tick() {
			LivingEntity at = this.subject();
			if (at == null || !(this.me.level() instanceof ServerLevel level)) {
				this.me.beam(null);
				return;
			}
			this.attackTicks--;
			this.me.getLookControl().setLookAt(at.getX(), at.getEyeY(), at.getZ());
			double dist = this.me.distanceToSqr(at);
			if (dist < BEAM_REACH_SQ) {
				this.me.beam(at);
				if (at instanceof ReturningKnight knight) {
					if (knight.getHealth() < knight.getMaxHealth()) {
						knight.heal(HEAL + knight.attackers().size() * HEAL_PER_FOE);
					}
				} else if (this.attackTicks < 0) {
					at.hurtServer(level, this.me.damageSources().mobAttack(this.me), BEAM_DAMAGE);
					this.attackTicks = BEAM_EVERY;
				}
			} else {
				this.me.beam(null);
				this.attackTicks = BEAM_EVERY;
			}
			if (dist < STAND_SQ) {
				this.me.getNavigation().stop();
			} else if (--this.repath <= 0) {
				this.repath = REPATH;
				this.me.getNavigation().moveTo(at, 1.0);
			}
		}
	}
}
