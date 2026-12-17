package com.jaymoskingdoms.starlight.boss;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Gatekeeper's fireball (Eternal Starlight's, MIT, LeoMinecraftModding, our own rewrite): six of them ring him for
 * {@link #ORBIT_TICKS}, turning, then each flies at his foe. A hit burns for {@link #DAMAGE} and bursts, breaking no
 * blocks.
 */
public class GatekeeperFireball extends AbstractHurtingProjectile implements ItemSupplier {
	static final int ORBIT_TICKS = 60;
	static final float DAMAGE = 8.0F;
	static final double RING = 3.0, SPEED = 0.4;

	private float spin;
	private boolean flying;

	public GatekeeperFireball(EntityType<? extends GatekeeperFireball> type, Level level) {
		super(type, level);
		this.accelerationPower = 0.0;
	}

	static GatekeeperFireball ringed(Level level, LivingEntity owner, float spin) {
		GatekeeperFireball ball = new GatekeeperFireball(StarlightBosses.GATEKEEPER_FIREBALL, level);
		ball.setOwner(owner);
		ball.spin = spin;
		ball.setPos(ball.ringPos(owner));
		return ball;
	}

	private Vec3 ringPos(Entity owner) {
		return owner.position().add(RING * Mth.cos(this.spin * Mth.DEG_TO_RAD), owner.getBbHeight() * 0.6, RING * Mth.sin(this.spin * Mth.DEG_TO_RAD));
	}

	@Override
	public void tick() {
		if (!this.level().isClientSide() && !this.flying) {
			Entity owner = this.getOwner();
			if (owner == null || !owner.isAlive()) {
				this.discard();
				return;
			}
			this.spin += 5.0F;
			Vec3 at = this.ringPos(owner);
			this.setDeltaMovement(at.subtract(this.position()));
			if (this.tickCount >= ORBIT_TICKS) {
				this.flying = true;
				LivingEntity target = owner instanceof net.minecraft.world.entity.Mob mob ? mob.getTarget() : null;
				Vec3 to = target != null ? target.getEyePosition() : this.position().add(owner.getLookAngle());
				this.setDeltaMovement(to.subtract(this.position()).normalize().scale(SPEED));
				this.accelerationPower = 0.02;
			}
		}
		super.tick();
		if (this.tickCount > ORBIT_TICKS + 200) {
			this.discard();
		}
	}

	/** Drawn as a fire charge, as vanilla's small fireballs are. */
	@Override
	public ItemStack getItem() {
		return new ItemStack(Items.FIRE_CHARGE);
	}

	@Override
	protected float getInertia() {
		return 1.0F;
	}

	@Override
	protected @Nullable ParticleOptions getTrailParticle() {
		return ParticleTypes.FLAME;
	}

	@Override
	protected boolean shouldBurn() {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return this.flying && !(entity instanceof TheGatekeeper) && super.canHitEntity(entity);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (this.level() instanceof ServerLevel level) {
			Entity owner = this.getOwner();
			hit.getEntity().hurtServer(level, this.damageSources().mobProjectile(this, owner instanceof LivingEntity l ? l : null), DAMAGE);
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		if (!this.flying && hit.getType() == HitResult.Type.BLOCK) {
			return;
		}
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			level.explode(this, this.getX(), this.getY(), this.getZ(), 2.0F, false, Level.ExplosionInteraction.NONE);
			this.discard();
		}
	}
}
