package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * A pillar of holy moonlight the Fallen Icon calls up out of the ground (Soulslike Weaponry's {@code HolyMoonlightPillar}):
 * after its warmup it bursts upward in soul fire and smoke, throwing whoever stands on it into the air.
 */
public class MoonlightPillar extends Eruption implements GeoEntity {
	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), EMERGE = RawAnimation.begin().thenPlayAndHold("emerge3");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private float lift = 1.0F, sparks = 1.0F;

	public MoonlightPillar(EntityType<? extends MoonlightPillar> type, Level level) {
		super(type, level);
	}

	static MoonlightPillar of(Level level, LivingEntity owner, float damage, float radius, int warmup) {
		MoonlightPillar pillar = new MoonlightPillar(Souls.MOONLIGHT_PILLAR, level);
		pillar.setup(owner, damage, radius, warmup);
		return pillar;
	}

	/** How hard it throws those it strikes upward. */
	MoonlightPillar lift(float lift) {
		this.lift = lift;
		return this;
	}

	MoonlightPillar sparks(float scale) {
		this.sparks = scale;
		return this;
	}

	@Override
	protected void struck(LivingEntity victim, boolean hit) {
		if (hit) {
			victim.push(0.0, this.lift, 0.0);
			victim.needsSync = true;
		}
	}

	@Override
	protected void burst(ServerLevel level) {
		level.playSound(null, this.getX(), this.getY(), this.getZ(), Souls.MOONLIGHT_BIG, SoundSource.HOSTILE, 1.0F, 1.0F);
		if (this.sparks > 0.0F) {
			int n = Math.min(20 * (int) this.sparks, 100);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 0.5, this.getZ(), n, 0.6, 1.0, 0.6, 0.15);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.5, this.getZ(), n, 0.6, 1.0, 0.6, 0.1);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<MoonlightPillar>("idle", 0, test -> test.setAndContinue(test.animatable().emerged() ? EMERGE : IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
