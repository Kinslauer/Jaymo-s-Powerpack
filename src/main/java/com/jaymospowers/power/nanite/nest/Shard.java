package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * A Shardling's shard: a sliver of crystal, fast and nearly straight. Hits for a heart and a half (a shield stops it),
 * shatters on whatever it hits, and is gone after three seconds anyway.
 */
public class Shard extends ThrowableProjectile {
	public static final float DAMAGE = 3.0F;
	private static final int LIFE = 60;
	/** How hard this one hits: a Shardling's for a heart and a half, a Shard Arrow's for a heart. */
	private float damage = DAMAGE;
	/** The creature a Shard Arrow's burst came out of: its shards fly on past it (-1: none). */
	private int passes = -1;

	public Shard(final EntityType<? extends Shard> type, final Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
	}

	@Override
	protected double getDefaultGravity() {
		return 0.008;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.tickCount > LIFE && !this.level().isClientSide()) {
			this.discard();
		}
	}

	/** A shard of a Shard Arrow's burst: this hard, flying on past the creature the arrow struck. */
	void burstFrom(final float damage, final @Nullable Entity struck) {
		this.damage = damage;
		this.passes = struck == null ? -1 : struck.getId();
	}

	/** A Shardling's own shards never hurt Shardlings; anyone else's (a Shard Arrow's) do. */
	private boolean spares(final Entity entity) {
		return entity instanceof Shardling && (this.getOwner() == null || this.getOwner() instanceof Shardling);
	}

	@Override
	protected boolean canHitEntity(final Entity entity) {
		return entity.getId() != this.passes && super.canHitEntity(entity);
	}

	@Override
	protected void onHitEntity(final EntityHitResult hit) {
		super.onHitEntity(hit);
		final Entity entity = hit.getEntity();
		if (this.spares(entity) || !(this.level() instanceof ServerLevel level)) {
			return;
		}
		entity.hurtServer(level, this.damageSources().mobProjectile(this, this.getOwner() instanceof net.minecraft.world.entity.LivingEntity owner ? owner : null),
			this.damage);
	}

	@Override
	protected void onHit(final HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			if (hit instanceof EntityHitResult entityHit && this.spares(entityHit.getEntity())) {
				return;
			}
			level.sendParticles(new DustParticleOptions(0xB89CFF, 0.6F), this.getX(), this.getY(), this.getZ(), 6, 0.08, 0.08, 0.08, 0.02);
			this.playSound(NanoSounds.SHARD_HIT, 0.6F, 1.1F + this.random.nextFloat() * 0.3F);
			this.discard();
		}
	}
}
