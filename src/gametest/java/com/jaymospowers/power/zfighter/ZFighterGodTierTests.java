package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.fight.PowerFightTests;
import com.jaymospowers.power.zfighter.divine.EightfoldGate;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Twin Suns and the Eightfold Gate ({@link ZFighterGodTier}): that the suns meet and go on, where the circles hang, and that Sneak + C is still a form down. */
public final class ZFighterGodTierTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theSunsMeetAndGoOn(GameTestHelper helper) {
		Vec3 from = new Vec3(0.0, 65.0, 0.0), meet = new Vec3(24.0, 66.0, 5.0), way = new Vec3(1.0, 0.0, 0.0);
		ZFighterTwinSuns.Suns suns = new ZFighterTwinSuns.Suns(0L, from, meet, way, 0xFFFFFF, 60, from);
		check(helper, suns.hangs() < 60 && suns.joined() > 60 && suns.off() > suns.joined() && suns.spent() > suns.off(), "one after the other");
		check(helper, suns.where(suns.off()).distanceTo(meet) < 1.0E-6, "it sets off from where they met");
		check(helper, Math.abs(suns.where(suns.spent() + 5).distanceTo(meet) - ZFighterTwinSuns.RUN) < 1.0E-6, "and is spent at the end of its run");
		check(helper, Math.abs(ZFighterTwinSuns.near(new Vec3(5.0, 3.0, 0.0), Vec3.ZERO, new Vec3(10.0, 0.0, 0.0)) - 3.0) < 1.0E-6, "what is beside its path is that far from it");
		helper.succeed();
	}

	@GameTest
	public void theCirclesHangOverhead(GameTestHelper helper) {
		EightfoldGate.Gate gate = new EightfoldGate.Gate(0L, Vec3.ZERO, 1, -1, Vec3.ZERO);
		for (int k = 0; k < EightfoldGate.CIRCLES; k++) {
			Vec3 at = gate.circle(k);
			check(helper, at.y > EightfoldGate.HEIGHT - 3.0 && Math.hypot(at.x, at.z) < EightfoldGate.SPREAD + EightfoldGate.ROUND_SPREAD + 0.1, "circle %s is overhead: %s", k, at);
		}
		helper.succeed();
	}

	@GameTest
	public void sneakAndCIsStillAFormDown(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "zfighter", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		boolean[] tapped = new boolean[1];
		player.setShiftKeyDown(true);
		check(helper, !ZFighterGodTier.key(player, true, () -> tapped[0] = true), "in base form it goes straight on to the forms");
		ZFighterPower.live(player).form = ApeRage.SUPER_4 - 1;
		check(helper, ZFighterForms.tier(ZFighterPower.live(player).form) >= 3, "Super 3");
		player.setGameMode(GameType.CREATIVE);
		check(helper, ZFighterGodTier.key(player, true, () -> tapped[0] = player.isShiftKeyDown()) && GodTier.charging(player, ZFighterTwinSuns.MOVE), "from Super 3 it is Twin Suns' to charge");
		player.setShiftKeyDown(false);
		check(helper, ZFighterGodTier.key(player, false, () -> tapped[0] = player.isShiftKeyDown()) && tapped[0], "and a tap is still the sneaking press it was, stood up or not");
		check(helper, !ZFighterTwinSuns.busy(player) && !EightfoldGate.busy(player), "with nothing thrown");
		ZFighterPower.live(player).form = 0;
		ZFighterGodTier.lost(player);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
