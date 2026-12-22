package com.jaymospowers.power.nanite.nest;

import java.util.EnumSet;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.wild.NaniteCold;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Shardling (Nanotech Body's): a spiky star of crystal shards round a dark core, that hangs in the air at night round a
 * nanite nest (see NaniteNest). It keeps its distance, then locks on: its shards swing round to point at you and it whines
 * rising for a second (time to take cover or raise a shield), then they fly at you all at once. For three seconds after,
 * it's a bare, wobbling core while they grow back, and it takes twice the damage. Drops amethyst shards, and Seed Nanites
 * now and then.
 */
public class Shardling extends Monster {
	public static final byte HUNTING = 0;
	public static final byte AIMING = 1;
	public static final byte BARE = 2;
	/** How long it aims, how long it's bare, and the least time between volleys (ticks); how many shards it fires. */
	public static final int AIM = 22;
	public static final int BARE_TICKS = 60;
	public static final int REST = 30;
	public static final int SHARDS = 5;
	private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(Shardling.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(Shardling.class, EntityDataSerializers.INT);

	/** Ticks into its present state. */
	private int stateTicks;
	private int rest;

	public Shardling(final EntityType<? extends Shardling> type, final Level level) {
		super(type, level);
		this.moveControl = new FlyingMoveControl(this, 20, true);
		this.setNoGravity(true);
		this.xpReward = 6;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 16.0).add(Attributes.ARMOR, 2.0).add(Attributes.FLYING_SPEED, 0.5)
			.add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 24.0);
	}

	/** Where one may be put (by a spawner, say): in the dark, as any monster. Never on its own: they come up out of a nest. */
	public static boolean canSpawn(final EntityType<Shardling> type, final ServerLevelAccessor level, final EntitySpawnReason reason, final BlockPos pos,
		final RandomSource random) {
		return reason != EntitySpawnReason.NATURAL && Monster.checkMonsterSpawnRules(type, level, reason, pos, random);
	}

	@Override
	protected PathNavigation createNavigation(final Level level) {
		final FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
		navigation.setCanOpenDoors(false);
		navigation.setCanFloat(true);
		return navigation;
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, HUNTING);
		builder.define(TARGET, -1);
	}

	public byte state() {
		return this.entityData.get(STATE);
	}

	/** Who it's locked on to (an entity id, -1: nobody), for its shards to point at. */
	public int targetId() {
		return this.entityData.get(TARGET);
	}

	private void setState(final byte state) {
		this.entityData.set(STATE, state);
		this.stateTicks = 0;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new VolleyGoal(this));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomFlyingGoal(this, 0.7));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide()) {
			this.stateTicks++;
			final LivingEntity target = this.getTarget();
			this.entityData.set(TARGET, target != null && target.isAlive() ? target.getId() : -1);
			if (this.state() == BARE && this.stateTicks >= BARE_TICKS) {
				this.setState(HUNTING);
				this.rest = REST;
			}
			if (this.rest > 0) {
				this.rest--;
			}
		}
		if (NaniteCold.frozen(this)) {
			return; // (stunned: it sinks, see NaniteCold)
		}
		// (a little hover, so it doesn't sit on the ground)
		if (!this.onGround()) {
			this.setDeltaMovement(this.getDeltaMovement().add(0.0, Math.sin((this.tickCount + this.getId()) * 0.1) * 0.003, 0.0));
		} else {
			this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.06, 0.0));
		}
	}

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float damage) {
		// bare, its core takes twice the harm
		return super.hurtServer(level, source, this.state() == BARE ? damage * 2.0F : damage);
	}

	/** Fires its shards at the target, a little spread out. */
	private void volley(final ServerLevel level, final LivingEntity target) {
		final Vec3 from = this.position().add(0.0, this.getBbHeight() * 0.5, 0.0);
		final Vec3 to = target.getEyePosition().add(0.0, -0.3, 0.0);
		for (int i = 0; i < SHARDS; i++) {
			final Shard shard = new Shard(NestMobs.SHARD, level);
			shard.setOwner(this);
			shard.setPos(from.x, from.y, from.z);
			final Vec3 aim = to.subtract(from);
			shard.shoot(aim.x, aim.y + aim.horizontalDistance() * 0.04, aim.z, 1.25F, 6.0F);
			level.addFreshEntity(shard);
		}
		this.playSound(NanoSounds.SHARDLING_VOLLEY, 1.2F, 0.9F + this.random.nextFloat() * 0.2F);
		this.setState(BARE);
	}

	/** Keeps away, then aims (a second, still) and fires; waits while bare. */
	private static final class VolleyGoal extends Goal {
		private final Shardling shardling;
		private double around;

		VolleyGoal(final Shardling shardling) {
			this.shardling = shardling;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			final LivingEntity target = this.shardling.getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public void start() {
			this.around = this.shardling.random.nextDouble() * Math.PI * 2.0;
		}

		@Override
		public void stop() {
			if (this.shardling.state() == AIMING) {
				this.shardling.setState(HUNTING);
			}
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			final LivingEntity target = this.shardling.getTarget();
			if (target == null || !(this.shardling.level() instanceof ServerLevel level)) {
				return;
			}
			this.shardling.getLookControl().setLookAt(target, 30.0F, 30.0F);
			final byte state = this.shardling.state();
			if (state == AIMING) {
				this.shardling.getNavigation().stop();
				this.shardling.setDeltaMovement(this.shardling.getDeltaMovement().scale(0.7));
				if (this.shardling.stateTicks >= AIM) {
					if (this.shardling.hasLineOfSight(target)) {
						this.shardling.volley(level, target);
					} else {
						this.shardling.setState(HUNTING);
						this.shardling.rest = REST / 2;
					}
				}
				return;
			}
			// keep about 8 blocks off, a little above, slowly circling
			this.around += state == BARE ? 0.02 : 0.035;
			final double distance = state == BARE ? 11.0 : 8.0;
			final Vec3 spot = target.position().add(Math.cos(this.around) * distance, 2.5 + Math.sin(this.around * 1.7) * 0.8, Math.sin(this.around) * distance);
			if (this.shardling.tickCount % 5 == 0) {
				this.shardling.getMoveControl().setWantedPosition(spot.x, spot.y, spot.z, state == BARE ? 0.6 : 1.0);
			}
			final double away = this.shardling.distanceToSqr(target);
			if (state == HUNTING && this.shardling.rest == 0 && away < 15.0 * 15.0 && away > 3.0 * 3.0 && this.shardling.hasLineOfSight(target)) {
				this.shardling.setState(AIMING);
				this.shardling.playSound(NanoSounds.SHARDLING_CHARGE, 1.0F, 1.0F);
			}
		}
	}

	@Override
	protected void checkFallDamage(final double y, final boolean onGround, final BlockState onState, final BlockPos pos) {
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return NanoSounds.SHARDLING_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return NanoSounds.SHARDLING_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return NanoSounds.SHARDLING_DEATH;
	}

	/** (For the renderer: how far through aiming it is, 0 to 1.) */
	public float aimed(final float partial) {
		return this.state() == AIMING ? Math.clamp((this.stateTicks + partial) / AIM, 0.0F, 1.0F) : 0.0F;
	}

	/** Ticks into its state, as this game last saw it change (for the renderer). */
	public int stateTicks() {
		return this.stateTicks;
	}

	@Override
	public void onSyncedDataUpdated(final EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (STATE.equals(accessor) && this.level().isClientSide()) {
			this.stateTicks = 0;
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			this.stateTicks++;
		}
	}
}
