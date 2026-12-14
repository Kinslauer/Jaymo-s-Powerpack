package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/**
 * A pillar of flame the Day Stalker calls up out of the ground (Soulslike Weaponry's {@code FlamePillar}): after its warmup it
 * bursts upward, throwing whoever stands on it into the air, and leaves fire behind, or, in his second phase, a pool of
 * {@link MoltenMetal}.
 */
public class FlamePillar extends Eruption implements GeoEntity {
	/** The knock upward it gives. */
	static final double LIFT = 0.5;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), EMERGE = RawAnimation.begin().thenPlayAndHold("emerge3");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** What it leaves: the molten metal's damage and width, or nothing but fire when the width is 0. */
	private float metalDamage, metalWidth;
	private float sparks = 1.0F;

	public FlamePillar(EntityType<? extends FlamePillar> type, Level level) {
		super(type, level);
	}

	static FlamePillar of(Level level, LivingEntity owner, float damage, float radius, int warmup) {
		FlamePillar pillar = new FlamePillar(Souls.FLAME_PILLAR, level);
		pillar.setup(owner, damage, radius, warmup);
		return pillar;
	}

	/** Leaves molten metal of this damage and width behind, not fire. */
	FlamePillar metal(float damage, float width) {
		this.metalDamage = damage;
		this.metalWidth = width;
		return this;
	}

	FlamePillar sparks(float scale) {
		this.sparks = scale;
		return this;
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
		level.playSound(null, this.getX(), this.getY(), this.getZ(), Souls.CHAOS_STORM, SoundSource.HOSTILE, 1.0F, 1.0F);
		if (this.metalWidth > 0.0F) {
			MoltenMetal metal = MoltenMetal.of(level, this.owner() instanceof LivingEntity owner ? owner : null, this.metalDamage, this.metalWidth);
			metal.snapTo(this.getX(), this.getY(), this.getZ(), this.getYRot(), 0.0F);
			level.addFreshEntity(metal);
			return;
		}
		BlockPos at = this.blockPosition();
		if (level.getBlockState(at).isAir()) {
			level.setBlockAndUpdate(at, Blocks.FIRE.defaultBlockState());
		}
		if (this.sparks > 0.0F) {
			int n = Math.min(30 * (int) this.sparks, 100);
			level.sendParticles(ParticleTypes.WAX_ON, this.getX(), this.getY() + 0.5, this.getZ(), n, 0.6, 0.8, 0.6, 0.3);
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 0.5, this.getZ(), n, 0.6, 0.8, 0.6, 0.15);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<FlamePillar>("idle", 0, test -> test.setAndContinue(test.animatable().emerged() ? EMERGE : IDLE)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
