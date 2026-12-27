package com.jaymospowers.core;

import com.jaymospowers.fight.PowerFightTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Deadwater and the Red Harvest ({@link CutStorm}): where the last cut goes, what ground it takes, how hard it all is, and whose it is. */
public final class CutStormTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theLastCutsGoWhereTheyLook(GameTestHelper helper) {
		CutStorm.Kind water = CutStorm.Kind.WATER, flesh = CutStorm.Kind.FLESH;
		// looking east
		check(helper, CutStorm.along(water, new Vec3(80.0, 1.0, 1.0), 0.0, 0.3) > 0.8, "the Long Wave goes far");
		check(helper, CutStorm.along(water, new Vec3(80.0, 1.0, 8.0), 0.0, 0.3) < 0.0 && CutStorm.along(water, new Vec3(-20.0, 1.0, 0.0), 0.0, 0.3) < 0.0, "and only straight ahead");
		double right = CutStorm.along(flesh, new Vec3(0.0, 1.0, 20.0), 0.0, 0.3), left = CutStorm.along(flesh, new Vec3(0.0, 1.0, -20.0), 0.0, 0.3);
		check(helper, right >= 0.0 && left > right, "the Reaping comes round from the right: %s, %s", right, left);
		check(helper, CutStorm.along(flesh, new Vec3(-20.0, 1.0, 0.0), 0.0, 0.3) < 0.0 && CutStorm.along(flesh, new Vec3(50.0, 1.0, 0.0), 0.0, 0.3) < 0.0, "not behind, nor too far");
		float all = (CutStorm.SPENT - CutStorm.OPEN) / CutStorm.BEAT * CutStorm.CUT_DAMAGE + CutStorm.LAST_DAMAGE;
		check(helper, all >= 100.0F && all <= 130.0F, "about twice the Meteor in all: %s", all);
		helper.succeed();
	}

	@GameTest
	public void theGroundTheyTakeIsBoundedAndNotUnderfoot(GameTestHelper helper) {
		for (CutStorm.Kind kind : CutStorm.Kind.values()) {
			for (double way : new double[] {0.0, 0.8, 2.5, -2.0}) {
				List<int[]> cells = CutStorm.ground(kind, Vec3.ZERO, way);
				check(helper, !cells.isEmpty() && cells.size() < CutStorm.DUG * CutStorm.OVER, "%s: it is dug before it is over: %s", kind, cells.size());
				for (int[] c : cells) {
					check(helper, c[0] * c[0] + c[2] * c[2] >= 9, "%s: what they stand on is left", kind);
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void sneakAndCIsStillWhatItWas(GameTestHelper helper) {
		for (String power : new String[] {"darktide", "web"}) {
			ServerPlayer player = PowerFightTests.holder(helper, power, ItemStack.EMPTY);
			player.setGameMode(GameType.SURVIVAL);
			player.setShiftKeyDown(true);
			check(helper, !CutStorm.busy(player, CutStorm.Kind.WATER) && !CutStorm.busy(player, CutStorm.Kind.FLESH), "%s: none standing", power);
			GodTier.Move stranger = new GodTier.Move("test", "test", p -> false, p -> false, 0, 0.0, 1.0, (p, at, first) -> {
			});
			check(helper, !CutStorm.key(player, true, stranger, () -> {
			}), "%s: one who hasn't earned it keeps the old key", power);
			player.setShiftKeyDown(false);
			CutStorm.lost(player);
			PowerFightTests.gone(helper, player);
		}
		helper.succeed();
	}
}
