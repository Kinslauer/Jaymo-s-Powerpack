package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.Speech;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The dead inventor's arms, bolted to the back of whoever runs the Spared's foundry. Two walk and two fight, and it isn't the wearer who
 * says where: they carry him about, his feet off the floor, after whoever's in the yard that shouldn't be. Break them and he drops out of
 * them, his own again ({@link SparedFoundry#freed}). Kill him and they go still.
 */
public final class SparedArms extends PathfinderMob {
	// ---- tuning ----
	static final double HEALTH = 90.0, ARMOR = 8.0, PACE = 0.27;
	/** How far they see (blocks), how far they'll go from the foundry's middle, and how high they hold him. */
	private static final double SEES = 26.0, KEEPS = 64.0;
	static final double HOLDS = 1.15;
	/** The swing: how near, how long it's drawn back (ticks), how long between them, what it does and how hard it throws. */
	private static final double REACH = 4.6;
	private static final int DRAWS = 16, BETWEEN = 34;
	private static final float SWINGS = 9.0F, THROWS = 1.1F;
	/** The snatch, every third time: how far, what it does, and how far up it throws them. */
	private static final double SNATCHES = 9.0;
	private static final float SQUEEZES = 6.0F;
	private static final double UP = 1.05;

	public static final int IDLE = 0, DRAWN = 1, SWUNG = 2, REACHING = 3;
	private static final EntityDataAccessor<Integer> DOING = SynchedEntityData.defineId(SparedArms.class, EntityDataSerializers.INT);

	private int wait = 20, doing, count, alone;
	private boolean told;

	public SparedArms(EntityType<? extends SparedArms> type, Level level) {
		super(type, level);
	}

	static AttributeSupplier.Builder createAttributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR).add(Attributes.MOVEMENT_SPEED, PACE)
			.add(Attributes.STEP_HEIGHT, 1.5).add(Attributes.KNOCKBACK_RESISTANCE, 0.9).add(Attributes.FOLLOW_RANGE, 40.0);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DOING, IDLE);
	}

	/** What the two that fight are doing, for whoever draws them. */
	public int doing() {
		return this.entityData.get(DOING);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		PathfinderMob boss = SparedFolk.about(SparedFoundry.BOSS);
		if (boss == null) {
			// (nobody in them: they hang there a moment, and fold up)
			if (++this.alone > 40) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 10, 0.4, 0.5, 0.4, 0.01);
				this.discard();
			}
			return;
		}
		this.alone = 0;
		ServerPlayer foe = this.foe(level);
		if (foe != null) {
			this.fight(level, foe);
		} else {
			this.set(IDLE);
			Vec3 home = SparedFoundry.stand(level);
			if (home != null && this.position().distanceToSqr(home) > 6.0 && this.getNavigation().isDone()) {
				this.getNavigation().moveTo(home.x, home.y, home.z, 0.7);
			}
		}
		if (!this.told && this.getHealth() < this.getMaxHealth() * 0.5F) {
			this.told = true;
			Speech.say(level, boss, Component.translatable("speech.jaymoskingdoms.spared.arms"), Speech.YELLOW, 32.0);
		}
		this.hold(boss);
	}

	/** He's wherever they have him, facing the way they do. */
	private void hold(PathfinderMob boss) {
		Vec3 front = Vec3.directionFromRotation(0.0F, this.yBodyRot).scale(0.35);
		boss.getNavigation().stop();
		boss.setNoGravity(true);
		boss.setDeltaMovement(Vec3.ZERO);
		boss.setPos(this.getX() + front.x, this.getY() + HOLDS + Mth.sin(this.tickCount * 0.12F) * 0.06, this.getZ() + front.z);
		boss.setYRot(this.yBodyRot);
		boss.setYBodyRot(this.yBodyRot);
		boss.resetFallDistance();
	}

	private @Nullable ServerPlayer foe(ServerLevel level) {
		ServerPlayer best = null;
		double least = SEES * SEES;
		Vec3 home = SparedFoundry.stand(level);
		for (ServerPlayer player : level.players()) {
			double d = player.distanceToSqr(this);
			if (d < least && player.isAlive() && SparedFolk.hates(level, Spared.Side.EAST, player, level.getGameTime()) && (home == null || player.position().distanceToSqr(home) < KEEPS * KEEPS)
				&& this.hasLineOfSight(player)) {
				best = player;
				least = d;
			}
		}
		return best;
	}

	private void set(int what) {
		if (this.doing() != what) {
			this.entityData.set(DOING, what);
		}
	}

	private void fight(ServerLevel level, ServerPlayer foe) {
		this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		double far = this.distanceTo(foe);
		if (this.doing > 0) {
			// (drawn back, and they stand still for it: get out from in front of them)
			this.getNavigation().stop();
			if (--this.doing == 0) {
				if (this.doing() == REACHING) {
					this.snatch(level, foe);
				} else {
					this.swing(level);
				}
				this.wait = BETWEEN;
			}
			return;
		}
		if (this.tickCount % 5 == 0 && far > REACH * 0.6) {
			this.getNavigation().moveTo(foe, 1.0);
		}
		if (this.wait > 0) {
			if (--this.wait == BETWEEN - 8) {
				this.set(IDLE);
			}
			return;
		}
		boolean third = this.count % 3 == 2;
		if (far < (third ? SNATCHES : REACH)) {
			this.count++;
			this.doing = DRAWS;
			this.set(third ? REACHING : DRAWN);
			this.playSound(third ? SoundEvents.CHAIN_PLACE : SoundEvents.PISTON_EXTEND, 1.6F, 0.6F);
		}
	}

	/** Both of them come round: whoever's in front goes flying. */
	void swing(ServerLevel level) {
		this.set(SWUNG);
		this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.6F);
		Vec3 front = Vec3.directionFromRotation(0.0F, this.yBodyRot);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(REACH, 1.6, REACH), e -> e != this && e.isAlive() && !(e instanceof SparedArms))) {
			SparedFolk.Post post = SparedFolk.post(e);
			Vec3 way = e.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
			if (post != null && post.side() == Spared.Side.EAST || way.length() > REACH || way.normalize().dot(front) < 0.1) {
				continue;
			}
			if (e.hurtServer(level, this.damageSources().mobAttack(this), SWINGS)) {
				Vec3 off = way.normalize().scale(THROWS);
				e.setDeltaMovement(off.x, 0.38, off.z);
				e.syncVelocity = true;
			}
		}
	}

	/** One of them shoots out, and up they go. */
	private void snatch(ServerLevel level, ServerPlayer foe) {
		this.set(SWUNG);
		if (this.distanceTo(foe) > SNATCHES + 1.0 || !this.hasLineOfSight(foe)) {
			return;
		}
		this.playSound(SoundEvents.PISTON_CONTRACT, 1.6F, 0.7F);
		if (foe.hurtServer(level, this.damageSources().mobAttack(this), SQUEEZES)) {
			Vec3 to = this.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.45);
			foe.setDeltaMovement(to.x, UP, to.z);
			foe.syncVelocity = true;
		}
	}

	@Override
	public void die(DamageSource source) {
		boolean first = !this.isRemoved() && !this.dead;
		super.die(source);
		if (first && this.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.EXPLOSION, this.getX(), this.getY() + 1.0, this.getZ(), 4, 0.6, 0.5, 0.6, 0.0);
			this.playSound(SoundEvents.ANVIL_DESTROY, 1.4F, 0.7F);
			this.spawnAtLocation(level, new ItemStack(SparedFoundry.PARTS, 4));
			this.spawnAtLocation(level, new ItemStack(Items.COPPER_INGOT, 3 + this.random.nextInt(5)));
			SparedFoundry.freed(level, source.getEntity() instanceof ServerPlayer player ? player : null);
		}
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity other) {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}
}
