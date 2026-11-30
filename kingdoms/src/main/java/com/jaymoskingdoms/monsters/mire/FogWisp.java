package com.jaymoskingdoms.monsters.mire;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A wisp of a fog-wight ({@link FogWight}): a half-there shape of it with the same cold light in its ribs, and nothing behind
 * it. Sent as a decoy it drifts at the wight's foe, to draw the eye and the blade the wrong way, and comes apart at any touch
 * or when its time runs out. Set out as a lure light it hangs in the fog, and villagers who see it walk off towards it, and
 * towards the wight ({@link #LURE_REACH}). It never hurts anyone, and it never outlives its wight for long.
 */
public class FogWisp extends Mob implements GeoEntity {
	// ---- tuning ----
	/** How long a decoy lasts and how long a lure light (ticks). */
	static final int DECOY_LIFE = 160, LURE_LIFE = 600;
	/** A decoy's drift towards its foe (blocks a tick), and how near it comes before it breaks up. */
	static final double DRIFT = 0.12, BREAK_AT = 1.2;
	/** How near (blocks) a villager must be to see the lure light and walk to it, how often it calls them (ticks), and their pace. */
	static final double LURE_REACH = 18.0, LURE_PACE = 0.6;
	static final int LURE_EVERY = 40;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.fog_wight_wisp.idle");
	static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.fog_wight_wisp.run");
	static final RawAnimation LURE = RawAnimation.begin().thenLoop("animation.fog_wight_wisp.lure");

	/** Whether it is a lure light (drawn with its beckoning loop) rather than a decoy. */
	static final EntityDataAccessor<Boolean> LURING = SynchedEntityData.defineId(FogWisp.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private FogWight wight;
	private LivingEntity foe;
	private Vec3 home;
	private int life = DECOY_LIFE;

	public FogWisp(EntityType<? extends FogWisp> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.noPhysics = true;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 1.0).add(Attributes.MOVEMENT_SPEED, 0.2);
	}

	/** Who sent it, and what it's for: a decoy at {@code foe}, or (with {@code home}) a lure light that draws villagers there. */
	void setup(FogWight wight, LivingEntity foe, Vec3 home) {
		this.wight = wight;
		this.foe = foe;
		this.home = home;
		this.life = home != null ? LURE_LIFE : DECOY_LIFE;
		this.entityData.set(LURING, home != null);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(LURING, false);
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (--this.life <= 0 || this.wight == null || !this.wight.isAlive()) {
			this.breakUp(level);
			return;
		}
		if (this.foe != null) {
			if (!this.foe.isAlive()) {
				this.breakUp(level);
				return;
			}
			Vec3 to = this.foe.getEyePosition().subtract(0.0, 0.4, 0.0).subtract(this.position());
			if (to.length() <= BREAK_AT) {
				this.breakUp(level);
				return;
			}
			this.setDeltaMovement(to.normalize().scale(DRIFT));
			this.move(net.minecraft.world.entity.MoverType.SELF, this.getDeltaMovement());
			this.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, this.foe.getEyePosition());
		} else if (this.home != null) {
			this.setDeltaMovement(Vec3.ZERO);
			if (this.tickCount % LURE_EVERY == 0) {
				for (AbstractVillager v : level.getEntitiesOfClass(AbstractVillager.class, this.getBoundingBox().inflate(LURE_REACH), v -> v.isAlive() && !v.isBaby())) {
					v.getNavigation().moveTo(this.getX(), this.getY() - 1.0, this.getZ(), LURE_PACE);
				}
			}
		}
		if (this.tickCount % 5 == 0) {
			level.sendParticles(ParticleTypes.WHITE_SMOKE, this.getX(), this.getY(0.5), this.getZ(), 1, 0.15, 0.3, 0.15, 0.0);
		}
	}

	/** It comes apart: a puff of mist and a sigh, and nothing left. */
	private void breakUp(ServerLevel level) {
		level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY(0.5), this.getZ(), 8, 0.2, 0.4, 0.2, 0.02);
		this.playSound(SoundEvents.ALLAY_DEATH, 0.5F, 0.4F);
		this.discard();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		this.breakUp(level);
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(net.minecraft.world.entity.Entity entity) {
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<FogWisp>("move", 4,
			test -> test.setAndContinue(test.animatable().entityData.get(LURING) ? LURE : test.isMoving() ? RUN : IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
