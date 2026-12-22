package com.jaymospowers.power.nanite.unbound;

import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * One cube of The Unbound's streams (Nanotech Body's hive cube): it flies straight and fast, and breaks up on whatever it
 * hits. A block or a shield stops it. It never hits The Unbound's own side.
 */
public class UnboundCube extends ThrowableProjectile {
	/** How long it flies (ticks). */
	private static final int LIFE = 30;

	public UnboundCube(final EntityType<? extends UnboundCube> type, final Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
	}

	@Override
	protected double getDefaultGravity() {
		return 0.0;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.tickCount > LIFE && !this.level().isClientSide()) {
			this.discard();
		}
	}

	@Override
	protected boolean canHitEntity(final Entity entity) {
		return super.canHitEntity(entity) && !(entity instanceof UnboundPiece)
			&& !(this.getOwner() instanceof ServerPlayer owner && entity instanceof LivingEntity living && !Unbound.hits(owner, living));
	}

	@Override
	protected void onHitEntity(final EntityHitResult hit) {
		super.onHitEntity(hit);
		if (this.level() instanceof ServerLevel level) {
			final LivingEntity owner = this.getOwner() instanceof LivingEntity living ? living : null;
			if (hit.getEntity().hurtServer(level, this.damageSources().mobProjectile(this, owner), Unbound.CUBE_HIT) && owner != null) {
				owner.setLastHurtMob(hit.getEntity());
			}
		}
	}

	@Override
	protected void onHit(final HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(new DustParticleOptions(NaniteMobs.AMETHYST, 0.7F), this.getX(), this.getY(), this.getZ(), 4, 0.08, 0.08, 0.08, 0.02);
			this.discard();
		}
	}
}
