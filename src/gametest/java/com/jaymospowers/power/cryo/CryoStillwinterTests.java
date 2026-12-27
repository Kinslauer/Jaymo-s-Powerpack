package com.jaymospowers.power.cryo;

import com.jaymospowers.core.GodTier;
import com.jaymospowers.fight.PowerFightTests;
import com.jaymospowers.power.chrono.ChronoHooks;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Stillwinter ({@link CryoStillwinter}): where its Long Cut reaches, how hard it all is, whose it is, and that it holds nothing once it is over. */
public final class CryoStillwinterTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theLongCutIsWideFlatAndFar(GameTestHelper helper) {
		Vec3 ahead = new Vec3(0.0, 0.0, 1.0);
		check(helper, CryoStillwinter.crosses(new Vec3(0.0, 1.0, 38.0), ahead), "it goes far");
		check(helper, CryoStillwinter.crosses(new Vec3(16.0, 1.0, 12.0), ahead), "and wide");
		check(helper, !CryoStillwinter.crosses(new Vec3(0.0, 1.0, 42.0), ahead), "but not for ever");
		check(helper, !CryoStillwinter.crosses(new Vec3(0.0, 1.0, -6.0), ahead), "nor behind");
		check(helper, !CryoStillwinter.crosses(new Vec3(0.0, 14.0, 10.0), ahead), "nor overhead");
		float all = CryoStillwinter.CUTS * CryoStillwinter.CUT_DAMAGE + CryoStillwinter.SHATTER_DAMAGE;
		check(helper, all >= 100.0F && all <= 130.0F, "about twice the Meteor in all: %s", all);
		helper.succeed();
	}

	@GameTest
	public void itIsTheFrostbornsAndLetsGo(GameTestHelper helper) {
		ServerPlayer player = PowerFightTests.holder(helper, "cryo", ItemStack.EMPTY);
		player.setGameMode(GameType.SURVIVAL);
		check(helper, !GodTier.earned(player, CryoStillwinter.MOVE), "not for any Cryokinesis");
		player.setShiftKeyDown(true);
		check(helper, !CryoStillwinter.key(player, true) && CryoPower.INSTANCE.ultimateHeld(player), "so their C is still the Blizzard's");
		player.setGameMode(GameType.CREATIVE);
		check(helper, !CryoPower.INSTANCE.ultimateHeld(player), "one who has it charges it, not the Blizzard");
		check(helper, CryoStillwinter.key(player, true) && CryoStillwinter.key(player, false), "and it answers the key");
		check(helper, !CryoStillwinter.busy(player), "but a tap doesn't bring it out");
		CryoBlizzard.end(player, false);
		player.setShiftKeyDown(false);
		check(helper, CryoPower.INSTANCE.ultimateHeld(player), "plain C is the Blizzard's again");
		Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new Vec3(1.5, 2.0, 1.5), EntitySpawnReason.MOB_SUMMONED);
		check(helper, !ChronoHooks.isFrozen(zombie), "nothing is held with none standing");
		zombie.discard();
		CryoStillwinter.lost(player);
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}
}
