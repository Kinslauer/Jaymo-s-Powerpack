package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;

/** The law's eye on an assassin ({@link Assassins}): cutting him down is no murder, though he passes for a villager. */
public final class AssassinLawTests {
	@GameTest
	public void anAssassinIsNobodysTownsman(final GameTestHelper helper) {
		final BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
		final PathfinderMob blade = McaCompat.assassin(helper.getLevel(), at, 0.0F, at);
		if (blade == null) {
			throw helper.assertionException("no assassin came: MCA is %s", McaCompat.LOADED ? "here" : "not here");
		}
		final Villager townsman = helper.spawn(EntityTypes.VILLAGER, new BlockPos(5, 2, 5));
		helper.assertTrue(Assassins.is(blade), "he isn't an assassin");
		helper.assertTrue(Crooks.fairGame(blade, null), "cutting an assassin down is murder");
		helper.assertFalse(Crooks.fairGame(townsman, null), "a townsman is fair game");
		blade.discard();
		townsman.discard();
		helper.succeed();
	}
}
