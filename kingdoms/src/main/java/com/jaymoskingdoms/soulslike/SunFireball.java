package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.UUID;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Day Stalker's fireballs (Soulslike Weaponry's {@code UntargetableFireball} and {@code GrowingFireball}): they can't be
 * struck back. A thrown one flies straight and bursts on what it meets. A growing one hangs over him swelling for six
 * seconds, then hurls itself at the foe it was made for, and bursts on whatever it meets, or once it has flown too long;
 * the bigger it grew, the bigger its blast. Neither touches the Stalker or his twin. With mob griefing on, the blasts break
 * blocks and start fires.
 */
public class SunFireball extends AbstractHurtingProjectile implements GeoEntity {
	/** How long a growing one swells before it flies (ticks); it bursts at three times that. */
	static final int SWELL = 126;
	/** A growing one's largest size. */
	static final float MAX_RADIUS = 32.0F;

	private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(SunFireball.class, EntityDataSerializers.FLOAT);
	static final RawAnimation SPIN = RawAnimation.begin().thenLoop("spin2");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private float growth, power = 1.0F;
	private @Nullable UUID target;
	private boolean flung;

	public SunFireball(EntityType<? extends SunFireball> type, Level level) {
		super(type, level);
	}

	/** One thrown along {@code dir}, bursting with {@code power}. */
	static SunFireball thrown(Level level, LivingEntity owner, Vec3 dir, float power) {
		SunFireball ball = new SunFireball(Souls.SUN_FIREBALL, level);
		ball.setOwner(owner);
		ball.power = power;
		ball.flung = true;
		ball.entityData.set(RADIUS, 1.0F);
		ball.setDeltaMovement(dir.normalize().scale(ball.accelerationPower));
		return ball;
	}

	/** One that swells over its maker, then goes for {@code target}. */
	static SunFireball growing(Level level, LivingEntity owner, LivingEntity target, float finalRadius) {
		SunFireball ball = new SunFireball(Souls.SUN_FIREBALL, level);
		ball.setOwner(owner);
		ball.target = target.getUUID();
		ball.growth = finalRadius / SWELL;
		ball.entityData.set(RADIUS, 0.5F);
		return ball;
	}

	public float radius() {
		return this.entityData.get(RADIUS);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(RADIUS, 0.5F);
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
	protected float getInertia() {
		return this.growth != 0.0F ? 1.0F : super.getInertia();
	}

	@Override
	protected @Nullable ParticleOptions getTrailParticle() {
		return ParticleTypes.SMOKE;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return !(this.getOwner() != null && Twin.spared(this.getOwner(), entity)) && !(entity instanceof DayStalker) && super.canHitEntity(entity);
	}

	@Override
	public void tick() {
		if (this.growth != 0.0F && !this.flung) {
			// it hangs where it was made while it swells
			this.setDeltaMovement(Vec3.ZERO);
		}
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.growth != 0.0F) {
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY(this.radius() > 1.0F ? 0.5 : 0.0), this.getZ(), Mth.floor(this.radius() * 2.0F),
				this.radius() / 2, this.radius() / 2, this.radius() / 2, 0.0);
			if (!this.flung) {
				this.entityData.set(RADIUS, Mth.clamp(this.radius() + this.growth, 0.0F, MAX_RADIUS));
			}
			if (this.tickCount >= SWELL && !this.flung) {
				this.flung = true;
				Entity foe = this.target != null ? level.getEntity(this.target) : null;
				if (foe != null) {
					Vec3 to = new Vec3(foe.getX() - this.getX(), foe.getY(0.5) - this.getY(0.5), foe.getZ() - this.getZ()).normalize();
					this.setDeltaMovement(to);
					this.needsSync = true;
				}
			}
			if (this.tickCount >= SWELL * 3) {
				this.detonate(level);
			}
		}
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (this.level() instanceof ServerLevel level) {
			this.detonate(level);
		}
	}

	private void detonate(ServerLevel level) {
		float blast = this.growth != 0.0F ? 1.0F + this.radius() : this.power;
		boolean griefing = level.getGameRules().get(GameRules.MOB_GRIEFING);
		level.explode(this, this.getX(), this.getY(), this.getZ(), blast, griefing, Level.ExplosionInteraction.MOB);
		this.discard();
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.growth = input.getFloatOr("growth", 0.0F);
		this.power = input.getFloatOr("power", 1.0F);
		this.flung = input.getBooleanOr("flung", true);
		this.entityData.set(RADIUS, input.getFloatOr("radius", 1.0F));
		String id = input.getStringOr("target", "");
		try {
			this.target = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			this.target = null;
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putFloat("growth", this.growth);
		output.putFloat("power", this.power);
		output.putBoolean("flung", this.flung);
		output.putFloat("radius", this.radius());
		if (this.target != null) {
			output.putString("target", this.target.toString());
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<SunFireball>("spin", 0, test -> test.setAndContinue(SPIN)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
