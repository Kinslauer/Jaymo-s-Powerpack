package com.jaymoskingdoms.soulslike;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A Familiar Ghost, one of the souls the Night Prowler ({@link NightProwler}) calls up round her or her twin in her first
 * phase: Soulslike Weaponry's {@code SoulReaperGhost}, rewritten. A {@link Remnant} that's weaker, never shielded, trails souls
 * and walks without a sound.
 */
public class SoulReaperGhost extends Remnant {
	static final double HEALTH = 10.0, ARMOR = 0.0;

	public SoulReaperGhost(EntityType<? extends SoulReaperGhost> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createGhostAttributes() {
		return Remnant.createAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR);
	}

	@Override
	protected Class<?>[] allies() {
		return new Class<?>[] {NightProwler.class, DayStalker.class, Remnant.class};
	}

	@Override
	protected boolean mayCarryShield() {
		return false;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level().isClientSide()) {
			this.level().addParticle(ParticleTypes.SOUL, this.getRandomX(0.5), this.getRandomY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
		}
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
	}
}
