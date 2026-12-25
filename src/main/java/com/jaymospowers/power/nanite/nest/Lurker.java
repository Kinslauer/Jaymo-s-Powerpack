package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.server.NaniteDeeds;
import com.jaymospowers.power.nanite.wild.NaniteCold;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A Lurker (Nanotech Body's): the nanite nest's ambush hunter (see NaniteNest). It waits as a block of Bloom Moss, just one
 * more on the ground (you can even stand on it), until someone walks within four blocks of it in the dark: then its lid
 * flips open on a mouth of teeth, it stands up on four stubby legs, and it comes for you. Sneak past and it won't wake;
 * strike it first, while it sleeps, for half again the damage. By day it stays shut unless you hit it. Lose it for ten
 * seconds and it settles back down as moss wherever there's moss, grass or dirt under it. Drops Bloom Moss, and Seed
 * Nanites now and then.
 */
public class Lurker extends Monster {
	private static final EntityDataAccessor<Boolean> HIDDEN = SynchedEntityData.defineId(Lurker.class, EntityDataSerializers.BOOLEAN);
	/** How near (blocks) someone has to come to wake it. */
	public static final double WAKES = 4.0;
	/** How near is right past it. */
	private static final double PAST = 2.25;
	/** How long (ticks) without anyone to chase before it hides again. */
	public static final int SETTLES = 200;

	private int idle;
	/** (client) How open it is, 0 (shut: a block) to 1, now and the tick before. */
	private float open;
	private float openBefore;

	public Lurker(final EntityType<? extends Lurker> type, final Level level) {
		super(type, level);
		this.xpReward = 6;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 18.0).add(Attributes.ARMOR, 2.0).add(Attributes.ATTACK_DAMAGE, 4.0)
			.add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 20.0).add(Attributes.KNOCKBACK_RESISTANCE, 0.3);
	}

	/** Where one may be put (by a spawner, say): in the dark, as any monster. Never on its own: they come up out of a nest. */
	public static boolean canSpawn(final EntityType<Lurker> type, final ServerLevelAccessor level, final EntitySpawnReason reason, final BlockPos pos,
		final RandomSource random) {
		return reason != EntitySpawnReason.NATURAL && Monster.checkMonsterSpawnRules(type, level, reason, pos, random);
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(HIDDEN, true);
	}

	/** The block it last made sure it can sleep on. */
	private @Nullable BlockPos sleptOn;

	/** Shut, looking like a block of moss. */
	public boolean hidden() {
		return this.entityData.get(HIDDEN);
	}

	/**
	 * Is this a Lurker passing for a block of moss right now? Then the suit's senses take it for one: the sky view
	 * doesn't mark it, the grapple arm and the swarm shot don't lock on to it (aimed right at, they still find it), and the
	 * rangefinder calls it Bloom Moss. Only the scan sees through it.
	 */
	public static boolean disguised(final Entity entity) {
		return entity instanceof Lurker lurker && lurker.hidden() && lurker.isAlive();
	}

	@Override
	public boolean isPreventingPlayerRest(final ServerLevel level, final Player player) {
		// asleep itself, it doesn't keep you from your bed
		return !this.hidden();
	}

	/** Shuts it (as a block) or opens it, at once (for tests and commands). */
	public void setHidden(final boolean hidden) {
		if (hidden) {
			this.settle();
		} else {
			this.entityData.set(HIDDEN, false);
		}
	}

	/** Open at once, up on its legs (a mob copy's stand-in, which never ticks). */
	public void standUp() {
		this.entityData.set(HIDDEN, false);
		this.open = 1.0F;
		this.openBefore = 1.0F;
	}

	/** (client) How open it is, 0 to 1. */
	public float open(final float partial) {
		return this.openBefore + (this.open - this.openBefore) * partial;
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(final ServerLevelAccessor level, final DifficultyInstance difficulty, final EntitySpawnReason reason,
		final @Nullable SpawnGroupData data) {
		this.settle();
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new FloatGoal(this));
		this.goalSelector.addGoal(3, new LeapAtTargetGoal(this, 0.4F) {
			@Override
			public boolean canUse() {
				return !Lurker.this.hidden() && super.canUse();
			}
		});
		this.goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.15, false) {
			@Override
			public boolean canUse() {
				return !Lurker.this.hidden() && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return !Lurker.this.hidden() && super.canContinueToUse();
			}
		});
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8) {
			@Override
			public boolean canUse() {
				return !Lurker.this.hidden() && super.canUse();
			}
		});
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F) {
			@Override
			public boolean canUse() {
				return !Lurker.this.hidden() && super.canUse();
			}
		});
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true) {
			@Override
			public boolean canUse() {
				return !Lurker.this.hidden() && super.canUse();
			}
		});
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.openBefore = this.open;
			this.open += ((this.hidden() ? 0.0F : 1.0F) - this.open) * 0.35F;
			return;
		}
		if (this.hidden()) {
			this.setDeltaMovement(0.0, Math.min(0.0, this.getDeltaMovement().y), 0.0);
			this.getNavigation().stop();
			this.setYRot(0.0F);
			this.yBodyRot = 0.0F;
			this.yHeadRot = 0.0F;
			// moved while it sleeps (a piston, a teleport): square up on the new block, or get up if it's no place for moss
			// and on any new block, even set down square on it (a teleport onto stone gets it up too)
			final double cx = Math.floor(this.getX()) + 0.5;
			final double cz = Math.floor(this.getZ()) + 0.5;
			final boolean offCentre = Math.abs(this.getX() - cx) > 0.02 || Math.abs(this.getZ() - cz) > 0.02;
			if (this.onGround() && (offCentre || !this.blockPosition().equals(this.sleptOn))) {
				if (this.groundTakes()) {
					if (offCentre) {
						this.snapTo(cx, this.getY(), cz, 0.0F, 0.0F);
					}
					this.sleptOn = this.blockPosition();
				} else {
					this.wake(null);
					return;
				}
			}
			if (this.tickCount % 5 == 0 && !NaniteCold.frozen(this) && this.dark()) {
				final Player near = this.level().getNearestPlayer(this.getX(), this.getY(), this.getZ(), WAKES, player ->
					player instanceof Player p && !p.isCreative() && !p.isSpectator() && !p.isDiscrete() && Math.abs(p.getY() - this.getY()) < 3.0 && p.isAlive());
				if (near != null) {
					this.wake(near);
				} else {
					this.passedBy();
				}
			}
			return;
		}
		if (this.getTarget() == null || !this.getTarget().isAlive()) {
			if (++this.idle >= SETTLES && this.onGround() && this.groundTakes()) {
				this.settle();
				this.playSound(NanoSounds.LURKER_CLOSE, 0.9F, 1.0F);
			}
		} else {
			this.idle = 0;
		}
	}

	/** Dark enough to hunt: the night, or shade (a nest's own glow is dim enough). */
	private boolean dark() {
		return this.level().getMaxLocalRawBrightness(this.blockPosition()) <= 9;
	}

	/** Would it pass for moss here (moss, grass or dirt under it)? */
	private boolean groundTakes() {
		final BlockState below = this.level().getBlockState(this.blockPosition().below());
		return below.is(NestBlocks.BLOOM_MOSS) || below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.DIRT) || below.is(Blocks.MOSS_BLOCK)
			|| below.is(Blocks.COARSE_DIRT) || below.is(Blocks.PODZOL);
	}

	/** Shuts itself up as a block: square on the block it's in. */
	private void settle() {
		final BlockPos at = this.blockPosition();
		this.snapTo(at.getX() + 0.5, this.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
		this.yBodyRot = 0.0F;
		this.yHeadRot = 0.0F;
		this.setTarget(null);
		this.entityData.set(HIDDEN, true);
		this.idle = 0;
	}

	/** Wakes it, and it goes for whoever woke it (a grab of the grapple arm, say). */
	public void wakeUp(final @Nullable LivingEntity who) {
		this.wake(who);
	}

	/** Flips open and goes for whoever woke it. */
	private void wake(final @Nullable LivingEntity who) {
		if (!this.hidden()) {
			return;
		}
		this.entityData.set(HIDDEN, false);
		this.idle = 0;
		this.playSound(NanoSounds.LURKER_OPEN, 1.0F, 1.0F);
		if (who != null && !(who instanceof Player p && (p.isCreative() || p.isSpectator()))) {
			this.setTarget(who);
			if (this.onGround()) {
				// it springs at you as it opens
				final net.minecraft.world.phys.Vec3 to = who.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
				if (to.lengthSqr() > 1.0E-4) {
					final net.minecraft.world.phys.Vec3 n = to.normalize();
					this.setDeltaMovement(n.x * 0.35, 0.38, n.z * 0.35);
				}
			}
		}
	}

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float damage) {
		if (this.hidden()) {
			// struck while it sleeps: half again the damage, and it wakes
			final boolean hurt = super.hurtServer(level, source, damage * 1.5F);
			if (hurt && this.isAlive()) {
				this.wake(source.getEntity() instanceof LivingEntity living ? living : null);
			}
			return hurt;
		}
		return super.hurtServer(level, source, damage);
	}

	/** Someone sneaking right past it in the dark, and it none the wiser. */
	private void passedBy() {
		for (Player player : this.level().players()) {
			if (player instanceof ServerPlayer sneak && sneak.isDiscrete() && !sneak.isCreative() && !sneak.isSpectator()
				&& sneak.distanceToSqr(this) <= PAST * PAST) {
				NaniteDeeds.award(sneak, "light_feet");
			}
		}
	}

	@Override
	public boolean doHurtTarget(final ServerLevel level, final Entity target) {
		final boolean hit = super.doHurtTarget(level, target);
		if (hit && target instanceof ServerPlayer player) {
			NaniteDeeds.award(player, "not_moss");
		}
		if (hit) {
			this.playSound(NanoSounds.LURKER_BITE, 1.0F, 0.9F + this.random.nextFloat() * 0.2F);
		}
		return hit;
	}

	@Override
	public boolean canBeCollidedWith(final @Nullable Entity entity) {
		// shut, it's as solid as the block it looks like
		return this.hidden() && this.isAlive();
	}

	@Override
	public boolean isPushable() {
		return !this.hidden() && super.isPushable();
	}

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Hidden", this.hidden());
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(HIDDEN, input.getBooleanOr("Hidden", true));
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return this.hidden() ? null : NanoSounds.LURKER_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return this.hidden() ? NanoSounds.LURKER_HURT_CLOSED : NanoSounds.LURKER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return NanoSounds.LURKER_DEATH;
	}

	@Override
	protected void playStepSound(final BlockPos pos, final BlockState state) {
		this.playSound(SoundEvents.SPIDER_STEP, 0.15F, 1.4F);
	}

	@Override
	public void playAmbientSound() {
		if (!this.hidden()) {
			super.playAmbientSound();
		}
	}

	@Override
	protected void playHurtSound(final DamageSource source) {
		final SoundEvent sound = this.getHurtSound(source);
		this.level().playSound(null, this.getX(), this.getY(), this.getZ(), sound, SoundSource.HOSTILE, 1.0F, this.getVoicePitch());
	}
}
