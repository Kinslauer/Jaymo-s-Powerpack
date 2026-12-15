package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A wide flat wave of moonlight the Fallen Icon sends off his greatsword (Soulslike Weaponry's {@code MoonveilWave}): it flies
 * straight through walls and all, striking everyone it passes through once, trailing soul fire, until its flight is spent.
 * It may be turned about its flight ({@link #roll}) and made wider.
 */
public class Moonveil extends Drifter implements GeoEntity {
	/** Its usual width and its height (blocks). */
	static final float WIDTH = 4.5F, HEIGHT = 0.5F;
	/** How far round it a body counts as struck (blocks). */
	static final double REACH = 0.4;

	private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(Moonveil.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(Moonveil.class, EntityDataSerializers.FLOAT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final Set<UUID> struck = new HashSet<>();
	private int life = 40, trail = 10, burst = 40;

	public Moonveil(EntityType<? extends Moonveil> type, Level level) {
		super(type, level);
	}

	/** A wave from `owner`'s eyes toward `at`, at `speed` blocks a tick, of `damage`, lasting `life` ticks. */
	static Moonveil of(ServerLevel level, LivingEntity owner, Vec3 at, double speed, float damage, int life) {
		Moonveil wave = new Moonveil(Souls.MOONVEIL, level);
		Vec3 motion = at.normalize().scale(speed);
		wave.setup(owner, damage, motion);
		wave.life = life;
		wave.setPos(owner.getX(), owner.getEyeY(), owner.getZ());
		wave.setYRot((float) (Mth.atan2(motion.x, motion.z) * Mth.RAD_TO_DEG));
		wave.setXRot((float) (Mth.atan2(motion.y, motion.horizontalDistance()) * Mth.RAD_TO_DEG));
		wave.yRotO = wave.getYRot();
		wave.xRotO = wave.getXRot();
		return wave;
	}

	/** How many sparks it trails each tick and bursts into at its end. */
	Moonveil sparks(int trail, int burst) {
		this.trail = trail;
		this.burst = burst;
		return this;
	}

	Moonveil width(float width) {
		this.entityData.set(SIZE, width);
		return this;
	}

	/** Turns it about its flight by this much (degrees). */
	Moonveil roll(float degrees) {
		this.entityData.set(ROLL, degrees);
		return this;
	}

	public float width() {
		return this.entityData.get(SIZE);
	}

	public float roll() {
		return this.entityData.get(ROLL);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SIZE, WIDTH);
		builder.define(ROLL, 0.0F);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (SIZE.equals(accessor)) {
			this.refreshDimensions();
		}
	}

	@Override
	public EntityDimensions getDimensions(Pose pose) {
		return EntityDimensions.scalable(this.width(), HEIGHT);
	}

	@Override
	protected int life() {
		return this.life;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
			return;
		}
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(0.5), this.getZ(), this.trail, this.getBbWidth() * 0.375, 0.2,
			this.getBbWidth() * 0.375, 0.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(REACH), LivingEntity::isAlive)) {
			if (e == this.owner() || this.spares(e) || e instanceof Remnant || !this.struck.add(e.getUUID())) {
				continue;
			}
			e.hurtServer(level, this.source(), this.damage());
		}
	}

	@Override
	protected void expire(ServerLevel level) {
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(0.5), this.getZ(), this.burst, this.getBbWidth() * 0.375, 0.3,
			this.getBbWidth() * 0.375, 0.05);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.life = input.getIntOr("life", 40);
		this.entityData.set(SIZE, input.getFloatOr("width", WIDTH));
		this.entityData.set(ROLL, input.getFloatOr("roll", 0.0F));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("life", this.life);
		output.putFloat("width", this.width());
		output.putFloat("roll", this.roll());
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
