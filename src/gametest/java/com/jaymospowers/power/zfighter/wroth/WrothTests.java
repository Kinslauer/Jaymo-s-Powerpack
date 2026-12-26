package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.power.zfighter.incursion.Incursion;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.Blocks;

/** The Wroth: what burning does to things, and who goes for whom. (Its dimension isn't on this server.) */
public final class WrothTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theWoodsBurnAndStoneStands(final GameTestHelper helper) {
		final RandomSource random = RandomSource.create(4L);
		check(helper, WrothLand.burnt(Blocks.OAK_LEAVES.defaultBlockState(), random, true).isAir(), "no leaf should be left");
		check(helper, WrothLand.burnt(Blocks.OAK_LOG.defaultBlockState(), random, true).is(Blocks.BASALT), "a trunk should be charred");
		check(helper, WrothLand.burnt(Blocks.STONE_BRICKS.defaultBlockState(), random, true).is(Blocks.STONE_BRICKS), "stone walls should stand");
		check(helper, WrothLand.burnt(Blocks.STONE_BRICKS.defaultBlockState(), random, false).isAir(), "far out nothing should stand");
		int gone = 0;
		for (int i = 0; i < 400; i++) {
			gone += WrothLand.burnt(Blocks.OAK_PLANKS.defaultBlockState(), random, true).isAir() ? 1 : 0;
		}
		check(helper, gone > 40 && gone < 160, "about a fifth of a wooden house should be gone, not %s of 400", gone);
		helper.succeed();
	}

	@GameTest
	public void beastsGoForEachOther(final GameTestHelper helper) {
		final Cow cow = helper.spawn(EntityTypes.COW, 1, 2, 1), other = helper.spawn(EntityTypes.COW, 2, 2, 1);
		final Pig pig = helper.spawn(EntityTypes.PIG, 1, 2, 2);
		check(helper, Wroth.goesFor(cow, pig) && !Wroth.goesFor(cow, other), "a cow there should go for a pig, and not for a cow");
		helper.succeed();
	}

	@GameTest
	public void itIsAKindOfFallingWorld(final GameTestHelper helper) {
		final Incursion.State state = new Incursion.State(0, Incursion.Kind.WROTH.ordinal(), 100.0, 0.0, 0.0F, 0.0F);
		check(helper, state.what() == Incursion.Kind.WROTH, "a falling Wroth should read back as one, not %s", state.what());
		helper.succeed();
	}
}
