package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * A burst of blackflame the Night Prowler calls up out of the ground (Soulslike Weaponry's {@code BlackflameExplosionEntity}):
 * a dark pillar that rises after its warmup, throwing whoever stands on it into the air. It wears the flame pillar's shape.
 */
public class BlackflameExplosion extends Eruption implements GeoEntity {
	/** The knock upward it gives. */
	static final double LIFT = 1.0;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), EMERGE = RawAnimation.begin().thenPlayAndHold("emerge3");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public BlackflameExplosion(EntityType<? extends BlackflameExplosion> type, Level level) {
		super(type, level);
	}

	static BlackflameExplosion of(Level level, LivingEntity owner, float damage, float radius, int warmup) {
		BlackflameExplosion blast = new BlackflameExplosion(Souls.BLACKFLAME_EXPLOSION, level);
		blast.setup(owner, damage, radius, warmup);
		return blast;
	}

	@Override
	protected void struck(LivingEntity victim, boolean hit) {
		if (hit) {
			victim.push(0.0, LIFT, 0.0);
			victim.needsSync = true;
		}
	}

	@Override
	protected void burst(ServerLevel level) {
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 0.5, this.getZ(), 20, 0.6, 0.8, 0.6, 0.15);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.5, this.getZ(), 20, 0.6, 0.8, 0.6, 0.1);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<BlackflameExplosion>("idle", 0, test -> test.setAndContinue(test.animatable().emerged() ? EMERGE : IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
