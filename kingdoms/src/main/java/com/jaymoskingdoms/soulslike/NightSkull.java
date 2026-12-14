package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A night skull, which the Night Prowler rains down in her Eclipse (Soulslike Weaponry's {@code NightSkull}): it flies
 * straight, withers what it strikes, and bursts where it lands, leaving a cloud of withering that drifts to the nearest
 * living thing. It bursts by itself if it has hit nothing after a while. Its blast follows the mob-griefing rule.
 */
public class NightSkull extends AbstractHurtingProjectile implements GeoEntity {
	static final float DAMAGE = 10.0F, BLAST = 2.0F, CLOUD_RADIUS = 0.5F, CLOUD_GROWN = 2.5F;
	static final int LIFE = 100, WITHER_TICKS = 80, CLOUD_TICKS = 80;
	static final double CLOUD_SEEK = 4.0;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private boolean burst;

	public NightSkull(EntityType<? extends NightSkull> type, Level level) {
		super(type, level);
		this.accelerationPower = 0.0;
	}

	static NightSkull of(Level level, LivingEntity owner) {
		NightSkull skull = new NightSkull(Souls.NIGHT_SKULL, level);
		skull.setOwner(owner);
		return skull;
	}

	/** Sends it off along {@code dir} at {@code speed} blocks a tick, facing its flight. */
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
	protected ParticleOptions getTrailParticle() {
		return ParticleTypes.SOUL;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		Entity owner = this.getOwner();
		return !(entity instanceof Projectile) && entity != owner && !(owner != null && Twin.spared(owner, entity)) && super.canHitEntity(entity);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.tickCount > LIFE && this.level() instanceof ServerLevel level) {
			this.detonate(level);
		}
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (this.level() instanceof ServerLevel level) {
			if (hit.getEntity() instanceof LivingEntity target) {
				Entity owner = this.getOwner();
				if (target.hurtServer(level, this.damageSources().indirectMagic(this, owner), DAMAGE)) {
					target.addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS, 0), owner);
				}
			}
			this.detonate(level);
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (this.level() instanceof ServerLevel level) {
			this.detonate(level);
		}
	}

	/** Bursts, and leaves its cloud of withering over the nearest living thing. */
	private void detonate(ServerLevel level) {
		if (this.burst) {
			return;
		}
		this.burst = true;
		Entity owner = this.getOwner();
		level.explode(this, this.getX(), this.getY(), this.getZ(), BLAST, false, Level.ExplosionInteraction.MOB);
		Vec3 at = this.position();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(CLOUD_SEEK), LivingEntity::isAlive)) {
			if (e != owner && !(owner != null && Twin.spared(owner, e))) {
				at = e.position();
				break;
			}
		}
		AreaEffectCloud cloud = new AreaEffectCloud(level, at.x, at.y, at.z);
		if (owner instanceof LivingEntity living) {
			cloud.setOwner(living);
		}
		cloud.setRadius(CLOUD_RADIUS);
		cloud.setDuration(CLOUD_TICKS);
		cloud.setRadiusPerTick((CLOUD_GROWN - CLOUD_RADIUS) / CLOUD_TICKS);
		cloud.addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS, 0));
		level.addFreshEntity(cloud);
		this.discard();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<NightSkull>("idle", 0, test -> test.setAndContinue(IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
