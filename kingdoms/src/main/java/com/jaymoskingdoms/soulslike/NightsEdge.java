package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * An Edge of Night, a blade of darkness the Night Prowler calls up out of the ground in her second phase (Soulslike Weaponry's
 * {@code NightsEdge}): after its warmup it bursts up like an evoker's fangs, throwing whoever stands on it into the air.
 */
public class NightsEdge extends Eruption implements GeoEntity {
	/** The knock upward it gives, and its width. */
	static final double LIFT = 0.5;
	static final float WIDTH = 0.75F;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), EMERGE = RawAnimation.begin().thenPlayAndHold("emerge");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public NightsEdge(EntityType<? extends NightsEdge> type, Level level) {
		super(type, level);
	}

	static NightsEdge of(Level level, LivingEntity owner, float damage, int warmup) {
		NightsEdge edge = new NightsEdge(Souls.NIGHTS_EDGE, level);
		edge.setup(owner, damage, WIDTH, warmup);
		return edge;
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
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.HOSTILE, 1.0F,
			this.random.nextFloat() * 0.2F + 0.85F);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<NightsEdge>("idle", 0, test -> test.setAndContinue(test.animatable().emerged() ? EMERGE : IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
