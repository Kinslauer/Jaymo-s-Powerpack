package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A ball of shadow the Decaying King and the Frenzied Shade spray (Soulslike Weaponry's {@code ShadowOrb}): it strikes for a
 * little and leaves its mark, withering by default (none for the Shade's). It can't hit the one who threw it.
 */
public class ShadowOrb extends AbstractHurtingProjectile implements GeoEntity {
	static final float DAMAGE = 5.0F;
	static final int LIFE = 200;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private MobEffectInstance mark = new MobEffectInstance(MobEffects.WITHER, DecayingKingGoal.ORB_WITHER_TICKS, 0);

	public ShadowOrb(EntityType<? extends ShadowOrb> type, Level level) {
		super(type, level);
	}

	/** An orb from {@code owner}; a {@code null} mark leaves none. */
	public ShadowOrb(Level level, LivingEntity owner, Vec3 dir, MobEffectInstance mark) {
		super(Souls.SHADOW_ORB, owner, dir, level);
		this.mark = mark;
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
		return ParticleTypes.SMOKE;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity != this.getOwner() && super.canHitEntity(entity);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY(), this.getZ(), 1, 0.2, 0.2, 0.2, 0.0);
			if (this.tickCount > LIFE) {
				this.discard();
			}
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (this.level() instanceof ServerLevel level && hit.getEntity() instanceof LivingEntity target && this.getOwner() instanceof LivingEntity) {
			target.hurtServer(level, this.damageSources().indirectMagic(this, this.getOwner()), DAMAGE);
			if (this.mark != null) {
				target.addEffect(new MobEffectInstance(this.mark), this.getOwner());
			}
		}
		super.onHitEntity(hit);
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(), this.getZ(), 10, 0.2, 0.2, 0.2, 0.05);
			level.sendParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY(), this.getZ(), 10, 0.2, 0.2, 0.2, 0.05);
			this.discard();
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
