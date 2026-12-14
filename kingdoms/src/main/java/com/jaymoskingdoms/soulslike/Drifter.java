package com.jaymoskingdoms.soulslike;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Something the Night Prowler sends drifting through the world, through walls and all (Soulslike Weaponry's
 * {@code NoClipEntity}s, rewritten as a plain entity): it keeps the motion it was sent off with, can't be struck, and is gone
 * when its life is spent. Its owner, and its owner's twin, come to no harm from it.
 */
public abstract class Drifter extends Entity {
	private @Nullable UUID owner;
	private float damage = 2.0F;

	protected Drifter(EntityType<? extends Drifter> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	/** Sets who sent it, what it does, and its motion (blocks a tick). */
	void setup(@Nullable LivingEntity owner, float damage, Vec3 motion) {
		this.owner = owner == null ? null : owner.getUUID();
		this.damage = damage;
		this.setDeltaMovement(motion);
	}

	float damage() {
		return this.damage;
	}

	@Nullable Entity owner() {
		return this.owner != null && this.level() instanceof ServerLevel level ? level.getEntity(this.owner) : null;
	}

	/** Whether it leaves this one be: its owner, its owner's twin, and what fights for them. */
	boolean spares(Entity victim) {
		Entity owner = this.owner();
		return owner != null && (Twin.spared(owner, victim) || victim.isAlliedTo(owner)) || victim instanceof Warmth;
	}

	/** A blow from it, as its owner's. */
	DamageSource source() {
		return this.owner() instanceof LivingEntity mob ? this.damageSources().mobProjectile(this, mob) : this.damageSources().magic();
	}

	/** How long it lasts (ticks). */
	protected abstract int life();

	@Override
	public void tick() {
		super.tick();
		this.setPos(this.position().add(this.getDeltaMovement()));
		if (this.tickCount > this.life() && !this.level().isClientSide()) {
			this.expire((ServerLevel) this.level());
			this.discard();
		}
	}

	/** What happens as its life runs out. */
	protected void expire(ServerLevel level) {
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
	}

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
		this.damage = input.getFloatOr("damage", 2.0F);
		String id = input.getStringOr("owner", "");
		try {
			this.owner = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			this.owner = null;
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putFloat("damage", this.damage);
		if (this.owner != null) {
			output.putString("owner", this.owner.toString());
		}
	}
}
