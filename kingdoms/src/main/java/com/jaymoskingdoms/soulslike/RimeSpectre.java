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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Rime Spectre, a floating ghost of frost: Soulslike Weaponry's {@code RimeSpectre}, rewritten. It drifts through walls
 * and the ground, chills everyone within six blocks of it, and now and then hangs still and breathes a beam of frost at its
 * foe that chills and nicks all along it, then drifts about near them till it can breathe again. Only magic hurts it in
 * full; any other blow does a tenth. Here it's always hostile, and comes out as a guard of the frost giant's holds
 * ({@code FrostArenas}); the original's taming, sitting and following came with Frostmourne, a weapon not ported.
 */
public class RimeSpectre extends Monster implements GeoEntity {
	static final double HEALTH = 10.0, ARMOR = 0.0, DAMAGE = 10.0, SPEED = 0.5, FOLLOW = 20.0;
	/** How far round it its cold reaches (blocks), and how long each touch of it lasts (ticks). */
	static final double COLD_REACH = 6.0;
	static final int COLD = 20;
	/** Its frost beam: when it starts to hurt, when it ends, its rest after (ticks), its damage, its chill and its strength. */
	static final int BEAM_FROM = 15, BEAM_END = 40, BEAM_REST = 40, BEAM_CHILL = 40, BEAM_STRENGTH = 2;
	static final float BEAM_DAMAGE = 2.0F;
	/** What share of a blow other than magic it takes. */
	static final float WARDED = 0.1F;
	/** How long it fades after dying (ticks). */
	static final int DEATH_TICKS = 15;
	/** How far it wanders when it has no one (blocks each way). */
	static final int WANDER = 7;

	private static final EntityDataAccessor<Boolean> SHOOTING = SynchedEntityData.defineId(RimeSpectre.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> BEAMING = SynchedEntityData.defineId(RimeSpectre.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<BlockPos> AIM = SynchedEntityData.defineId(RimeSpectre.class, EntityDataSerializers.BLOCK_POS);
	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), ATTACK = RawAnimation.begin().thenPlay("attack"),
		DEATH = RawAnimation.begin().thenPlayAndHold("death");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public RimeSpectre(EntityType<? extends RimeSpectre> type, Level level) {
		super(type, level);
		this.moveControl = new DriftControl(this);
		this.xpReward = 10;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createMonsterAttributes().add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR)
			.add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, DAMAGE);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(3, new BeamGoal(this));
		this.goalSelector.addGoal(7, new Emerge());
		this.goalSelector.addGoal(8, new Drift());
		this.goalSelector.addGoal(10, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(10, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SHOOTING, false);
		builder.define(BEAMING, false);
		builder.define(AIM, BlockPos.ZERO);
	}

	public boolean shooting() {
		return this.entityData.get(SHOOTING);
	}

	void setShooting(boolean shooting) {
		this.entityData.set(SHOOTING, shooting);
	}

	/** Whether its frost beam pours out now, and where. */
	public boolean beaming() {
		return this.entityData.get(BEAMING);
	}

	void setBeaming(boolean beaming) {
		this.entityData.set(BEAMING, beaming);
	}

	void aim(BlockPos at) {
		this.entityData.set(AIM, at);
	}

	@Override
	public void tick() {
		// through walls and the ground, like a vex
		this.noPhysics = true;
		super.tick();
		this.noPhysics = false;
		this.setNoGravity(true);
		if (this.level() instanceof ServerLevel level && this.isAlive()) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(COLD_REACH), e -> e != this && e.isAlive())) {
				Frost.chill(e, COLD, 0);
			}
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!this.level().isClientSide()) {
			return;
		}
		this.level().addParticle(ParticleTypes.SNOWFLAKE, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
		if (this.beaming() && this.isAlive()) {
			BlockPos at = this.entityData.get(AIM);
			double dx = at.getX() - this.getX(), dy = at.getY() + 0.5 - this.getY(0.5), dz = at.getZ() - this.getZ();
			double spread = Math.sqrt(Math.sqrt(dx * dx + dy * dy + dz * dz)) * 0.5;
			for (int i = 0; i < 20; i++) {
				this.level().addParticle(ParticleTypes.SNOWFLAKE, this.getX(), this.getEyeY(), this.getZ(), (dx + this.random.nextGaussian() * spread) / 4.0,
					(dy + this.random.nextGaussian()) / 4.0, (dz + this.random.nextGaussian() * spread) / 4.0);
			}
		}
	}

	@Override
	protected boolean isAffectedByBlocks() {
		return !this.isRemoved();
	}

	/** Only magic hurts it in full; frost never. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypes.FREEZE)) {
			return false;
		}
		boolean magic = source.is(DamageTypes.MAGIC) || source.is(DamageTypes.INDIRECT_MAGIC);
		return super.hurtServer(level, source, magic ? amount : amount * WARDED);
	}

	@Override
	public boolean canFreeze() {
		return false;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float damageModifier, DamageSource damageSource) {
		return false;
	}

	@Override
	protected void checkFallDamage(double ya, boolean onGround, BlockState onState, BlockPos pos) {
	}

	/** It fades through its death animation, then shatters. */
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
		controllers.add(new AnimationController<RimeSpectre>("idle", 0, test -> test.setAndContinue(IDLE)));
		controllers.add(new AnimationController<RimeSpectre>("main", 0, test -> {
			RimeSpectre me = test.animatable();
			if (me.isDeadOrDying()) {
				return test.setAndContinue(DEATH);
			}
			return test.setAndContinue(me.shooting() ? ATTACK : IDLE);
		}));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WITHER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WITHER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WITHER_HURT;
	}

	/** Whether its head is inside a solid block. */
	boolean inWall() {
		float w = this.getBbWidth() * 0.8F;
		AABB box = AABB.ofSize(this.getEyePosition(), w, 1.0E-6, w);
		return BlockPos.betweenClosedStream(box).anyMatch(pos -> {
			BlockState state = this.level().getBlockState(pos);
			return !state.isAir() && state.isSuffocating(this.level(), pos);
		});
	}

	/** Flies straight at where it wants to be, through anything, facing its foe. */
	private static final class DriftControl extends MoveControl<RimeSpectre> {
		DriftControl(RimeSpectre spectre) {
			super(spectre);
		}

		@Override
		public void tick() {
			if (this.operation != MoveControl.Operation.MOVE_TO) {
				return;
			}
			Vec3 delta = new Vec3(this.wantedX - this.mob.getX(), this.wantedY - this.mob.getY(), this.wantedZ - this.mob.getZ());
			double length = delta.length();
			if (length < this.mob.getBoundingBox().getSize()) {
				this.operation = MoveControl.Operation.WAIT;
				this.mob.setDeltaMovement(this.mob.getDeltaMovement().scale(0.5));
				return;
			}
			this.mob.setDeltaMovement(this.mob.getDeltaMovement().add(delta.scale(this.speedModifier * 0.05 / length)));
			LivingEntity target = this.mob.getTarget();
			Vec3 facing = target != null ? target.position().subtract(this.mob.position()) : this.mob.getDeltaMovement();
			this.mob.setYRot(-((float) Mth.atan2(facing.x, facing.z)) * Mth.RAD_TO_DEG);
			this.mob.yBodyRot = this.mob.getYRot();
		}
	}

	/** Now and then flies at its foe's eyes; drifting about near them, it breathes its beam of frost whenever it's rested. */
	static final class BeamGoal extends Goal {
		/** Its chance of taking up the fight each tick it has a foe: one in this. */
		static final int CHANCE = 7;

		private final RimeSpectre spectre;
		private int status, rest;

		BeamGoal(RimeSpectre spectre) {
			this.spectre = spectre;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.spectre.getTarget();
			return target != null && target.isAlive() && this.spectre.canAttack(target) && this.spectre.getRandom().nextInt(CHANCE) == 0;
		}

		@Override
		public boolean canContinueToUse() {
			LivingEntity target = this.spectre.getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			LivingEntity target = this.spectre.getTarget();
			if (target != null) {
				Vec3 eyes = target.getEyePosition();
				this.spectre.getMoveControl().setWantedPosition(eyes.x, eyes.y, eyes.z, 1.0);
			}
		}

		@Override
		public void stop() {
			this.status = 0;
			this.spectre.setShooting(false);
			this.spectre.setBeaming(false);
		}

		@Override
		public void tick() {
			this.rest = Math.max(this.rest - 1, 0);
			LivingEntity target = this.spectre.getTarget();
			if (target == null || !(this.spectre.level() instanceof ServerLevel level)) {
				return;
			}
			Vec3 eyes = target.getEyePosition();
			if (this.rest > 0) {
				this.spectre.getMoveControl().setWantedPosition(eyes.x + this.spectre.getRandom().nextInt(8) - 4, eyes.y + this.spectre.getRandom().nextInt(3),
					eyes.z + this.spectre.getRandom().nextInt(8) - 4, 1.0);
				return;
			}
			if (this.spectre.inWall()) {
				return;
			}
			this.spectre.setShooting(true);
			this.beam(level, target);
		}

		/** Its beam of frost: a breath held, then frost pouring at its foe that chills and nicks everyone along it. */
		private void beam(ServerLevel level, LivingEntity target) {
			this.status++;
			this.spectre.aim(target.blockPosition());
			this.spectre.getLookControl().setLookAt(target);
			this.spectre.getNavigation().stop();
			if (this.status >= BEAM_FROM) {
				this.spectre.setBeaming(true);
				if (this.status % 2 == 0) {
					AABB along = new AABB(target.position(), this.spectre.position().add(0.0, 1.0, 0.0)).inflate(1.0);
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, along, e -> e != this.spectre && e.isAlive())) {
						Frost.chill(e, BEAM_CHILL, BEAM_STRENGTH);
						e.hurtServer(level, this.spectre.damageSources().mobAttack(this.spectre), BEAM_DAMAGE);
					}
				}
			}
			if (this.status >= BEAM_END) {
				this.status = 0;
				this.rest = BEAM_REST;
				this.spectre.setBeaming(false);
				this.spectre.setShooting(false);
			}
		}
	}

	/** With no foe, it rises out of whatever it's sunk in. */
	private final class Emerge extends Goal {
		@Override
		public boolean canUse() {
			return RimeSpectre.this.getTarget() == null && RimeSpectre.this.inWall();
		}

		@Override
		public void tick() {
			if (RimeSpectre.this.getTarget() == null && RimeSpectre.this.inWall()) {
				RimeSpectre.this.setDeltaMovement(0.0, 0.1, 0.0);
			}
		}
	}

	/** Wanders about where it is. */
	private final class Drift extends Goal {
		Drift() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return RimeSpectre.this.getTarget() == null && !RimeSpectre.this.getMoveControl().hasWanted()
				&& RimeSpectre.this.random.nextInt(reducedTickDelay(7)) == 0;
		}

		@Override
		public boolean canContinueToUse() {
			return false;
		}

		@Override
		public void tick() {
			BlockPos home = RimeSpectre.this.blockPosition();
			for (int tries = 0; tries < 3; tries++) {
				BlockPos to = home.offset(RimeSpectre.this.random.nextInt(WANDER * 2 + 1) - WANDER, RimeSpectre.this.random.nextInt(7) - 3,
					RimeSpectre.this.random.nextInt(WANDER * 2 + 1) - WANDER);
				if (RimeSpectre.this.level().isEmptyBlock(to)) {
					RimeSpectre.this.moveControl.setWantedPosition(to.getX() + 0.5, to.getY() + 0.5, to.getZ() + 0.5, 0.3);
					break;
				}
			}
		}
	}
}
