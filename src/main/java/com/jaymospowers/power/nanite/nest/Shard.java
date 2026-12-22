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

/**
 * A Shardling's shard: a sliver of crystal, fast and nearly straight. Hits for a heart and a half (a shield stops it),
 * shatters on whatever it hits, and is gone after three seconds anyway.
 */
public class Shard extends ThrowableProjectile {
	public static final float DAMAGE = 3.0F;
	private static final int LIFE = 60;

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

	/** A Shardling's shards never hurt Shardlings. */
	private static boolean spares(final Entity entity) {
		return entity instanceof Shardling;
	}

	@Override
	protected void onHitEntity(final EntityHitResult hit) {
		super.onHitEntity(hit);
		final Entity entity = hit.getEntity();
		if (spares(entity) || !(this.level() instanceof ServerLevel level)) {
			return;
		}
		entity.hurtServer(level, this.damageSources().mobProjectile(this, this.getOwner() instanceof net.minecraft.world.entity.LivingEntity owner ? owner : null),
			DAMAGE);
	}

	@Override
	protected void onHit(final HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			if (hit instanceof EntityHitResult entityHit && spares(entityHit.getEntity())) {
				return;
			}
			level.sendParticles(new DustParticleOptions(0xB89CFF, 0.6F), this.getX(), this.getY(), this.getZ(), 6, 0.08, 0.08, 0.08, 0.02);
			this.playSound(NanoSounds.SHARD_HIT, 0.6F, 1.1F + this.random.nextFloat() * 0.3F);
			this.discard();
		}
	}
}
