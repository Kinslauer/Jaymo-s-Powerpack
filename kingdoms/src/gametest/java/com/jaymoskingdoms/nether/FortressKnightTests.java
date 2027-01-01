package com.jaymoskingdoms.nether;

import com.jaymoskingdoms.fight.tactics.ClosingLunge;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import java.util.Locale;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for the fortress knight's long closing lunge, through his own fight. */
public final class FortressKnightTests {
	private static void lunge(GameTestHelper helper, double foeX, double foeZ, boolean aside) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		IronGolem foe = helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(6, 1, 6));
		foe.setNoAi(true);
		Vec3 there = helper.absoluteVec(new Vec3(foeX, 1, foeZ));
		foe.snapTo(there.x, there.y, there.z, 0.0F, 0.0F);
		Mob knight = FortressKnight.rise(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)));
		Vec3 here = helper.absoluteVec(new Vec3(0.8, 1, 0.8));
		knight.snapTo(here.x, here.y, here.z, -45.0F, 0.0F);
		knight.setOnGround(true);
		StringBuilder seen = new StringBuilder();
		int[] at = {0, -1, -1, -1}; // (tick, began, left the ground, over)
		helper.onEachTick(() -> {
			at[0]++;
			if (at[1] < 0) {
				knight.setTarget(foe);
				if (!ClosingLunge.busy(knight)) {
					FortressKnight.fight(helper.getLevel(), knight, helper.getLevel().getGameTime());
				}
			}
			boolean busy = ClosingLunge.busy(knight);
			if (busy && at[1] < 0) {
				at[1] = at[0];
			}
			if (at[1] >= 0 && at[2] < 0 && ClosingLunge.leaping(knight)) {
				at[2] = at[0];
				if (aside) {
					foe.teleportTo(foe.getX() - 3.0, foe.getY(), foe.getZ() + 1.0);
				}
			}
			if (at[1] >= 0 && at[3] < 0 && !busy) {
				at[3] = at[0];
			}
			if (at[3] < 0 && seen.length() < 2500) {
				seen.append(String.format(Locale.ROOT, " | %d: %s %.1f off, up %.2f, foe %.0f", at[0], busy ? "lunging" : "not", knight.distanceTo(foe),
					knight.getY() - here.y, foe.getHealth()));
			}
			boolean hurt = foe.getHealth() < foe.getMaxHealth();
			helper.assertTrue(!hurt || at[2] >= 0, "his foe was hurt before he leapt" + seen);
			helper.assertTrue(!aside || at[3] >= 0 || !hurt, "his lunge found one who had stepped aside" + seen);
		});
		helper.succeedWhen(() -> {
			helper.assertTrue(at[3] >= 0, "no lunge came and went" + seen);
			helper.assertTrue(aside || foe.getHealth() < foe.getMaxHealth(), "his lunge never landed" + seen);
			helper.assertFalse(knight.entityTags().contains(MobCombat.UNPARRYABLE_TAG), "his next blow would be red too");
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 120)
	public void hisLungeLands(GameTestHelper helper) {
		lunge(helper, 4.8, 4.8, false);
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 120)
	public void hisLungeCrossesTheRoom(GameTestHelper helper) {
		lunge(helper, 7.0, 7.0, false);
	}

	@GameTest(environment = "jaymoskingdoms-test:lunges", maxTicks = 120)
	public void oneWhoStepsAsideIsMissed(GameTestHelper helper) {
		lunge(helper, 6.0, 6.0, true);
	}
}
