package com.jaymospowers.power.chrono.future;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.rig.RigDrones;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * A strike team's sentry drone (Black Panther track r7, after the Black Panther Mod's drone; drawn as the Rig's own drones
 * are, {@link RigDrones#draw}: a cold-metal flyer with a thruster ring and a sensor eye). It hangs a few blocks over the
 * fight, circling its foe, and its shots are charged, never free: it winds each one up for {@link #CHARGE_TICKS} (a
 * growing orb at its eye and a rising whine), fixes its aim {@link #LOCK_TICKS} before it fires, and the beam goes where
 * it was aimed, so a foe who moves after the lock is missed. Only its team's foes are its own: players, and whatever the
 * future's troopers fight ({@link FutureTrooper#hostileTo}).
 */
public class SentryDrone extends Monster {
	static final double HEALTH = 12.0, ARMOR = 2.0, FOLLOW = 32.0;
	/** How high over its foe it hangs, how far out it circles, and how fast it flies (blocks per tick). */
	static final double HOVER = 3.5, ORBIT = 6.0, SPEED = 0.18;
	/** The shot: wind-up, when the aim is fixed before it fires (ticks), the rest after one, its reach and its harm. */
	static final int CHARGE_TICKS = 30, LOCK_TICKS = 8, REST_TICKS = 50;
	static final double REACH = 24.0;
	static final float DAMAGE = 5.0F;
	/** It fires only with a foe in sight this near. */
	static final double SHOT_RANGE = 20.0;

	private int charge = -1, rest;
	private @Nullable Vec3 locked;

	public SentryDrone(EntityType<? extends SentryDrone> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.xpReward = 5;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ARMOR, ARMOR)
			.add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.MOVEMENT_SPEED, 0.0);
	}

	@Override
	protected void registerGoals() {
		// it flies and fights by its own tick (aiStep), not by goals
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
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		RigDrones.draw(level, this.position().add(0.0, 0.25, 0.0), level.getGameTime(), this.getId());
		LivingEntity foe = this.foe(level);
		this.fly(foe);
		if (foe == null) {
			this.charge = -1;
			this.locked = null;
			return;
		}
		this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		this.shoot(level, foe);
	}

	/** Its foe: kept while fair, else the nearest it can see. */
	private @Nullable LivingEntity foe(ServerLevel level) {
		LivingEntity target = this.getTarget();
		if (this.fair(target)) {
			return target;
		}
		LivingEntity best = null;
		double bestD = FOLLOW * FOLLOW;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(FOLLOW),
			e -> e != this && (e instanceof Player || FutureTrooper.hostileTo(e)) && this.fair(e))) {
			double d = this.distanceToSqr(e);
			if (d < bestD && this.hasLineOfSight(e)) {
				bestD = d;
				best = e;
			}
		}
		this.setTarget(best);
		return best;
	}

	private boolean fair(@Nullable LivingEntity e) {
		if (e == null || !e.isAlive() || e.level() != this.level() || this.distanceTo(e) > FOLLOW || e instanceof SentryDrone || FutureTroopers.is(e)
			|| StrikeTeams.member(e)) {
			return false;
		}
		return !(e instanceof Player p) || !p.isCreative() && !p.isSpectator();
	}

	/** It hangs over its foe, circling slowly; with none it holds where it is, bobbing. */
	private void fly(@Nullable LivingEntity foe) {
		Vec3 goal;
		if (foe != null) {
			double angle = (this.tickCount + this.getId() * 37) * 0.03;
			goal = foe.position().add(Math.cos(angle) * ORBIT, HOVER, Math.sin(angle) * ORBIT);
		} else {
			goal = this.position().add(0.0, Math.sin(this.tickCount * 0.1) * 0.05, 0.0);
		}
		Vec3 d = goal.subtract(this.position());
		Vec3 step = d.lengthSqr() > SPEED * SPEED ? d.normalize().scale(SPEED) : d;
		this.setDeltaMovement(this.getDeltaMovement().scale(0.5).add(step.scale(0.5)));
	}

	/** Wind up, fix the aim, fire; rest, then again. */
	private void shoot(ServerLevel level, LivingEntity foe) {
		if (this.rest > 0) {
			this.rest--;
			return;
		}
		Vec3 eye = this.position().add(0.0, 0.25, 0.0);
		if (this.charge < 0) {
			if (this.distanceTo(foe) > SHOT_RANGE || !this.hasLineOfSight(foe)) {
				return;
			}
			this.charge = 0;
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 0.6F, 0.6F);
		}
		this.charge++;
		float grown = (float)this.charge / CHARGE_TICKS;
		if (this.charge % 3 == 0) {
			MagicFx.orb(level, eye, 0.12F + 0.25F * grown, RigDrones.CYAN, 4);
		}
		if (this.charge == CHARGE_TICKS - LOCK_TICKS) {
			this.locked = foe.getBoundingBox().getCenter();
			level.playSound(null, this.getX(), this.getY(), this.getZ(), com.jaymospowers.core.RetroSounds.SENTRY_LOCK, SoundSource.HOSTILE, 0.8F, 1.0F);
		}
		if (this.locked != null && this.charge % 2 == 0) {
			// the aim it fixed, shown faint along the line
			MagicFx.beam(level, eye, this.locked, 0.02F, RigDrones.LENS, 2);
		}
		if (this.charge >= CHARGE_TICKS) {
			this.fire(level, eye, this.locked != null ? this.locked : foe.getBoundingBox().getCenter());
			this.charge = -1;
			this.locked = null;
			this.rest = REST_TICKS;
		}
	}

	/** The beam, along the fixed aim: it stops at the first wall or body. */
	private void fire(ServerLevel level, Vec3 from, Vec3 aim) {
		Vec3 dir = aim.subtract(from).normalize();
		Vec3 to = from.add(dir.scale(REACH));
		BlockHitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		if (wall.getType() != HitResult.Type.MISS) {
			to = wall.getLocation();
		}
		EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(level, this, from, to,
			new AABB(from, to).inflate(1.0), e -> e instanceof LivingEntity l && l.isAlive() && !(e instanceof SentryDrone) && !StrikeTeams.member(e)
				&& !FutureTroopers.is(e), 0.3F);
		if (hit != null) {
			to = hit.getLocation();
		}
		MagicFx.beam(level, from, to, 0.12F, RigDrones.CYAN, 6);
		MagicFx.blast(level, to, 0.6F, RigDrones.CYAN);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 0.9F, 1.9F);
		if (hit != null && hit.getEntity() instanceof LivingEntity struck) {
			struck.hurtServer(level, level.damageSources().mobAttack(this), DAMAGE);
		}
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return null;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.IRON_GOLEM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.IRON_GOLEM_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 1.9F;
	}

	/** It is struck down: a spark burst where it hung. */
	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (this.level() instanceof ServerLevel level) {
			MagicFx.blast(level, this.position(), 0.8F, RigDrones.CYAN);
		}
	}

	/** Never a passenger or a mount. */
	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}
}
