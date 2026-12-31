package com.jaymoskingdoms;

import com.jaymoskingdoms.deep.DeepBeast;
import com.jaymoskingdoms.deep.DeepSpecies;
import com.jaymoskingdoms.deep.Deeps;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Who fights beside you under the Reef King's sky ({@link ShellPrisoners}, {@link ShellDeep}). */
public final class ShellAlliesTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void aGiantLetGoIsHungryTillItsFed(final GameTestHelper helper) {
		final Mob mob = helper.spawnWithNoFreeWill(Deeps.TYPES.get(DeepSpecies.WRETCH), new BlockPos(4, 2, 4));
		check(helper, mob instanceof DeepBeast, "a beast of the deep (%s)", mob);
		final DeepBeast giant = (DeepBeast) mob;
		try {
			final Player player = helper.makeMockPlayer(GameType.SURVIVAL);
			giant.callForTest(player.getUUID(), 13_000);
			check(helper, giant.called() && !giant.hungry(), "called up, it should be fed for its night");
			giant.letGo();
			check(helper, giant.hungry() && !giant.goesDown(), "its night over, it should be hungry");
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SALMON, 8));
			for (int i = 0; i < 3; i++) {
				giant.interact(player, InteractionHand.MAIN_HAND, giant.position());
			}
			check(helper, !giant.goesDown(), "three fish aren't enough to send it home");
			giant.interact(player, InteractionHand.MAIN_HAND, giant.position());
			check(helper, giant.goesDown() && !giant.hungry(), "the fourth is (%s left)", player.getMainHandItem().getCount());
		} finally {
			giant.discard();
		}
		helper.succeed();
	}
}
