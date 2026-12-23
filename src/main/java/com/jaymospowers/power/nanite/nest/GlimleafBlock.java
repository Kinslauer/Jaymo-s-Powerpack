package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.mob.NaniteMobs;
import java.util.Optional;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.level.block.UntintedParticleLeavesBlock;
import net.minecraft.world.level.block.sounds.AmbientLeavesBlockSoundPlayer;

/** A lattice tree's leaves: clusters of little glowing cubes, a mote now and then drifting down from them. */
public class GlimleafBlock extends UntintedParticleLeavesBlock {
	public GlimleafBlock(final Properties properties) {
		super(0.03F, new DustParticleOptions(NaniteMobs.AMETHYST, 0.7F),
			new AmbientLeavesBlockSoundPlayer(Optional.empty(), 0, Optional.empty(), 0, 0), properties);
	}
}
