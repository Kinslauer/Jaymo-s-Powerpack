package com.jaymoskingdoms.monsters;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for the Ogre King's fist and boulder: both are seen coming, and a fist stepped away from misses. */
public final class OgreKingTests {
	private static Ogre king(GameTestHelper helper, IronGolem foe) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		Ogre king = helper.spawn(Monsters.CAVE_OGRE, new BlockPos(2, 1, 2));
		// (to OffRoofs this floor is a roof: it puts him out on top of the room, out of sight of his foe)
		Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
		king.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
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

	/** What the king and his foe are at, a line for each change, so that a failure says what went wrong. */
	private static StringBuilder watch(GameTestHelper helper, Ogre king, IronGolem foe) {
		StringBuilder seen = new StringBuilder();
		String[] last = {""};
		int began = king.tickCount;
		BlockPos corner = helper.absolutePos(BlockPos.ZERO);
		Runnable look = () -> {
			String now = String.format(java.util.Locale.ROOT, "fist %s, boulder %s, after %s, at %s, foe at %s with %.1f of %.1f%s", king.fist > 0, king.boulder > 0,
				king.getTarget() == null ? "no one" : king.getTarget() == foe ? "his foe" : king.getTarget().getType().toShortString(),
				king.blockPosition().subtract(corner).toShortString(), foe.blockPosition().subtract(corner).toShortString(), foe.getHealth(), foe.getMaxHealth(),
				king.isRemoved() || foe.isRemoved() ? ", one of them gone" : "");
			if (!now.equals(last[0]) && seen.length() < 1500) {
				last[0] = now;
				seen.append(" | ").append(into(king, began)).append(": ").append(now);
			}
		};
		look.run();
		helper.onEachTick(look);
		return seen;
	}

	/** Ticks the king himself has lived since his move began (a test's creatures may begin to move a little after it does). */
	private static int into(Ogre king, int began) {
		return king.tickCount - began;
	}

	@GameTest(maxTicks = 80)
	public void hisFistLandsAfterItsWindUp(GameTestHelper helper) {
		IronGolem foe = foe(helper, 4, 2);
		Ogre king = king(helper, foe);
		int began = king.tickCount;
		StringBuilder seen = watch(helper, king, foe);
		king.doHurtTarget(helper.getLevel(), foe);
		helper.assertTrue(foe.getHealth() == foe.getMaxHealth(), "the fist landed the moment it began");
		helper.onEachTick(() -> helper.assertTrue(into(king, began) >= Ogre.FIST_WINDUP - 1 || foe.getHealth() == foe.getMaxHealth(),
			"the fist landed " + into(king, began) + " ticks in, before its wind-up was over" + seen));
		helper.succeedWhen(() -> helper.assertTrue(foe.getHealth() < foe.getMaxHealth(),
			"the fist never landed" + seen));
	}

	@GameTest(maxTicks = 80)
	public void aFistSteppedAwayFromMisses(GameTestHelper helper) {
		IronGolem foe = foe(helper, 4, 2);
		Ogre king = king(helper, foe);
		int began = king.tickCount;
		StringBuilder seen = watch(helper, king, foe);
		king.doHurtTarget(helper.getLevel(), foe);
		BlockPos away = helper.absolutePos(new BlockPos(6, 1, 6));
		foe.teleportTo(away.getX() + 0.5, away.getY(), away.getZ() + 0.5);
		helper.onEachTick(() -> helper.assertTrue(into(king, began) > Ogre.FIST_WINDUP + 1 || foe.getHealth() == foe.getMaxHealth(),
			"the fist found someone who had stepped away" + seen));
		helper.succeedWhen(() -> helper.assertTrue(into(king, began) == Ogre.FIST_WINDUP + 1, "his wind-up isn't over"));
	}

	@GameTest(maxTicks = 160)
	public void heTearsUpABoulderAndHurlsIt(GameTestHelper helper) {
		IronGolem foe = foe(helper, 6, 6);
		Ogre king = king(helper, foe);
		BlockPos torn = new BlockPos(1, 0, 4);
		int began = king.tickCount;
		StringBuilder seen = watch(helper, king, foe);
		helper.assertTrue(king.tearBoulder(helper.absolutePos(torn)), "he wouldn't");
		helper.assertBlockPresent(Blocks.STONE, torn);
		helper.onEachTick(() -> helper.assertTrue(into(king, began) >= Ogre.HURL_AT - 1 || foe.getHealth() == foe.getMaxHealth(),
			"the foe was hurt " + into(king, began) + " ticks in, before the boulder was thrown" + seen));
		helper.succeedWhen(() -> {
			helper.assertBlockPresent(Blocks.AIR, torn);
			helper.assertTrue(foe.getHealth() < foe.getMaxHealth(), "the boulder never struck" + seen);
		});
	}
}
