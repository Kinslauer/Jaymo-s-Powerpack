package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A blade of moonlight the Frenzied Shade hurls (Soulslike Weaponry's moonlight projectiles): a great flat wave, or an upright
 * blade. It flies straight, cuts through everyone in its path once each, and bursts on stone or when its flight is spent. It
 * can't hit the one who threw it, nor another Shade. The Day Stalker's sunlight blades are the same, in three sizes, trailing
 * wax-bright sparks and bursting into flame; thrown by day or in his second phase they set what they cut alight. They may be
 * turned about their flight ({@link #roll}), and never cut his twin.
 */
public class Moonlight extends AbstractHurtingProjectile implements GeoEntity {
	/** How long the great wave and the upright blade fly (ticks). */
	static final int BIG_LIFE = 30, WAVE_LIFE = 30;
	/** How many sparks each bursts into. */
	static final int BIG_BURST = 60, WAVE_BURST = 40;

	private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(Moonlight.class, EntityDataSerializers.FLOAT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final Set<Integer> struck = new HashSet<>();
	private float damage = 10.0F;
	private int life = BIG_LIFE, burst = BIG_BURST, fireTicks;

	public Moonlight(EntityType<? extends Moonlight> type, Level level) {
		super(type, level);
		this.accelerationPower = 0.0;
	}

	Moonlight(EntityType<? extends Moonlight> type, Level level, LivingEntity owner, float damage, int life, int burst) {
		this(type, level);
		this.setOwner(owner);
		this.damage = damage;
		this.life = life;
		this.burst = burst;
	}

	/** Sets those it cuts alight for this long (ticks). */
	Moonlight fire(int ticks) {
		this.fireTicks = ticks;
		return this;
	}

	/** Turns it about its flight by this much (degrees). */
	Moonlight roll(float degrees) {
		this.entityData.set(ROLL, degrees);
		return this;
	}

	public float roll() {
		return this.entityData.get(ROLL);
	}

	/** Whether it's one of the Day Stalker's sunlight blades. */
	boolean sun() {
		EntityType<?> type = this.getType();
		return type == Souls.SUNLIGHT || type == Souls.SUNLIGHT_BIG || type == Souls.SUNLIGHT_WAVE;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ROLL, 0.0F);
	}

	/** Sends it off along {@code dir} at {@code speed} blocks a tick, turned to face its flight. */
	void shoot(Vec3 dir, double speed) {
		Vec3 motion = dir.normalize().scale(speed);
		this.setDeltaMovement(motion);
		this.setYRot((float) (Mth.atan2(motion.x, motion.z) * Mth.RAD_TO_DEG));
		this.setXRot((float) (Mth.atan2(motion.y, motion.horizontalDistance()) * Mth.RAD_TO_DEG));
		this.yRotO = this.getYRot();
		this.xRotO = this.getXRot();
	}

	@Override
	protected float getInertia() {
		return 1.0F;
	}

	@Override
	protected boolean shouldBurn() {
		return false;
	}

	@Override
	public boolean isOnFire() {
		return false;
	}

	@Override
	protected ParticleOptions getTrailParticle() {
		return this.sun() ? ParticleTypes.WAX_ON : ParticleTypes.GLOW;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity != this.getOwner() && !(entity instanceof FrenziedShade) && !(this.getOwner() != null && Twin.spared(this.getOwner(), entity)) && !this.struck.contains(entity.getId()) && super.canHitEntity(entity);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(this.getTrailParticle(), this.getX(), this.getY(), this.getZ(), 2, 0.3, 0.3, 0.3, 0.0);
			if (this.tickCount > this.life) {
				this.burst(level);
			}
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.level() instanceof ServerLevel level && hit.getEntity() instanceof LivingEntity target && this.struck.add(target.getId())) {
			if (target.hurtServer(level, this.damageSources().indirectMagic(this, this.getOwner()), this.damage) && this.fireTicks > 0) {
				target.igniteForTicks(this.fireTicks);
			}
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (this.level() instanceof ServerLevel level) {
			this.burst(level);
		}
	}

	private void burst(ServerLevel level) {
		level.sendParticles(this.sun() ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(), this.getZ(), this.burst, 0.5, 0.5,
			0.5, 0.1);
		level.sendParticles(this.getTrailParticle(), this.getX(), this.getY(), this.getZ(), this.burst / 2, 0.5, 0.5, 0.5, 0.1);
		this.discard();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
