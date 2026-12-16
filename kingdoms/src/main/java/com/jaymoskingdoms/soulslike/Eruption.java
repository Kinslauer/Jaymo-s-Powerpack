package com.jaymoskingdoms.soulslike;

import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * Something that waits, then bursts where it stands (Soulslike Weaponry's {@code DamagingWarmupEntity}, rewritten as a plain
 * entity): it counts down its warmup, and seven ticks after that strikes everything alive in its box once (never the one who
 * made it, nor that one's twin or Warmths), then lingers a moment for its animation and is gone. Its size is its radius.
 */
public abstract class Eruption extends Entity {
	/** Ticks after its warmup ends that it strikes, and that it lingers after. */
	static final int STRIKE = 7, LINGER = 20;

	private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(Eruption.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Boolean> EMERGED = SynchedEntityData.defineId(Eruption.class, EntityDataSerializers.BOOLEAN);

	private @Nullable UUID owner;
	private int warmup;
	private float damage = 2.0F;

	protected Eruption(EntityType<? extends Eruption> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	void setup(@Nullable LivingEntity owner, float damage, float radius, int warmup) {
		this.owner = owner == null ? null : owner.getUUID();
		this.damage = damage;
		this.warmup = warmup;
		this.entityData.set(RADIUS, radius);
		this.refreshDimensions();
	}

	public float radius() {
		return this.entityData.get(RADIUS);
	}

	/** Whether it has burst (its pillar rising, say). */
	public boolean emerged() {
		return this.entityData.get(EMERGED);
	}

	float damage() {
		return this.damage;
	}

	@Nullable Entity owner() {
		return this.owner != null && this.level() instanceof ServerLevel level ? level.getEntity(this.owner) : null;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(RADIUS, 1.0F);
		builder.define(EMERGED, false);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (RADIUS.equals(accessor)) {
			this.refreshDimensions();
		}
	}

	@Override
	public EntityDimensions getDimensions(Pose pose) {
		return EntityDimensions.scalable(this.radius(), this.radius());
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.warmup--;
		if (this.warmup == -STRIKE) {
			this.entityData.set(EMERGED, true);
			Entity owner = this.owner();
			for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.2), LivingEntity::isAlive)) {
				if (owner != null && (victim == owner || Twin.spared(owner, victim) || victim.isAlliedTo(owner)) || victim instanceof Warmth) {
					continue;
				}
				DamageSource source = owner instanceof LivingEntity mob ? this.damageSources().mobAttack(mob) : this.damageSources().magic();
				this.struck(victim, victim.hurtServer(level, source, this.damage));
			}
			this.burst(level);
		}
		if (this.warmup < -STRIKE - LINGER) {
			this.discard();
		}
	}

	/** What else befalls each thing it strikes ({@code hit}: whether the blow landed). */
	protected abstract void struck(LivingEntity victim, boolean hit);

	/** Its burst: its sound, its sparks, and what it leaves behind. */
	protected abstract void burst(ServerLevel level);

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean fireImmune() {
		return true;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.0;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.warmup = input.getIntOr("warmup", 0);
		this.damage = input.getFloatOr("damage", 2.0F);
		this.entityData.set(RADIUS, input.getFloatOr("radius", 1.0F));
		String id = input.getStringOr("owner", "");
		try {
			this.owner = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			this.owner = null;
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putInt("warmup", this.warmup);
		output.putFloat("damage", this.damage);
		output.putFloat("radius", this.radius());
		if (this.owner != null) {
			output.putString("owner", this.owner.toString());
		}
	}
}
