package com.jaymospowers.power.zfighter.outer;

import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

/** The uncharted worlds' level, which only a world with every dimension of ours has: one of each kind is made, with its own biome and ground to stand on. */
public final class OuterLaidTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void oneOfEachKindIsLaid(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel().getServer().getLevel(OuterWorld.LEVEL);
		check(helper, level != null, "their level should be there");
		final Set<OuterKind> laid = new HashSet<>();
		final Set<Holder<Biome>> biomes = new HashSet<>();
		for (final OuterWorld one : OuterWorld.values()) {
			if (!laid.add(one.kind)) {
				continue;
			}
			final BlockPos at = one.landing(level.getSeed(), one.middle(), 0);
			level.getChunkAt(at);
			check(helper, !level.getBlockState(at.below()).isAir() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty(), "%s should have ground at %s", one, at);
			check(helper, biomes.add(level.getBiome(at)), "%s should have a biome of its own kind", one);
		}
		helper.succeed();
	}
}
