package com.jaymoskingdoms.monsters;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.level.block.Blocks;

/** Game tests for the Ogre King's fist and boulder: both are seen coming, and a fist stepped away from misses. */
public final class OgreKingTests {
	private static Ogre king(GameTestHelper helper, IronGolem foe) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Ogre king = helper.spawn(Monsters.CAVE_OGRE, new BlockPos(2, 1, 2));
		king.addTag("jaymoskingdoms.ogre_king");
		king.setTarget(foe);
		king.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe.getEyePosition());
		king.setYBodyRot(king.getYRot());
		return king;
	}

	private static IronGolem foe(GameTestHelper helper, int x, int z) {
		IronGolem foe = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(x, 1, z));
		foe.setNoAi(true);
		return foe;
	}

	@GameTest
	public void hisFistLandsAfterItsWindUp(GameTestHelper helper) {
		IronGolem foe = foe(helper, 4, 2);
		Ogre king = king(helper, foe);
		king.doHurtTarget(helper.getLevel(), foe);
		helper.assertTrue(foe.getHealth() == foe.getMaxHealth(), "the fist landed the moment it began");
		helper.runAfterDelay(Ogre.FIST_WINDUP - 4, () -> helper.assertTrue(foe.getHealth() == foe.getMaxHealth(), "the fist landed before its wind-up was over"));
		helper.runAfterDelay(Ogre.FIST_WINDUP + 4, () -> {
			helper.assertTrue(foe.getHealth() < foe.getMaxHealth(), "the fist never landed");
			helper.succeed();
		});
	}

	@GameTest
	public void aFistSteppedAwayFromMisses(GameTestHelper helper) {
		IronGolem foe = foe(helper, 4, 2);
		Ogre king = king(helper, foe);
		king.doHurtTarget(helper.getLevel(), foe);
		helper.runAfterDelay(4, () -> {
			BlockPos away = helper.absolutePos(new BlockPos(7, 1, 7));
			foe.teleportTo(away.getX() + 0.5, away.getY(), away.getZ() + 0.5);
		});
		helper.runAfterDelay(Ogre.FIST_WINDUP + 2, () -> {
			helper.assertTrue(foe.getHealth() == foe.getMaxHealth(), "the fist found someone who had stepped away");
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120)
	public void heTearsUpABoulderAndHurlsIt(GameTestHelper helper) {
		IronGolem foe = foe(helper, 7, 7);
		Ogre king = king(helper, foe);
		BlockPos torn = new BlockPos(0, 0, 2);
		helper.assertTrue(king.tearBoulder(helper.absolutePos(torn)), "he wouldn't");
		helper.assertBlockPresent(Blocks.STONE, torn);
		helper.runAfterDelay(Ogre.TEAR_AT + 3, () -> {
			helper.assertBlockPresent(Blocks.AIR, torn);
			helper.assertTrue(foe.getHealth() == foe.getMaxHealth(), "the boulder struck before it was thrown");
		});
		helper.succeedWhen(() -> helper.assertTrue(helper.getTick() > Ogre.HURL_AT && foe.getHealth() < foe.getMaxHealth(), "the boulder never struck"));
	}
}
