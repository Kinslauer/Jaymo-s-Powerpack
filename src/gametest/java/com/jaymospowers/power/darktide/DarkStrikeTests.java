package com.jaymospowers.power.darktide;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The charged cut: let go on the glint it reaches whoever is far off (Sheath Cut), and either way the blade comes down. */
public final class DarkStrikeTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Charges for {@code held} ticks at a man {@code off} blocks away, lets go, and looks at what the body is doing. */
	private static void cut(GameTestHelper helper, int held, double off, boolean lands) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		ServerPlayer player = PowerFightTests.holder(helper, "darktide", ItemStack.EMPTY);
		Vec3 at = helper.absoluteVec(new Vec3(4.5, 1.0, 0.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		DarktideLive live = DarktidePower.live(player);
		DarktideBlade.draw(player, live);
		Zombie man = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, 0.5 + off));
		man.setBaby(false);
		man.setNoAi(true);
		float whole = man.getHealth();
		live.strongDown = true;
		DarktideMoves.chargeStrike(player);
		helper.runAfterDelay(held, () -> {
			DarktideState.Move move = DarktideMove.current(player);
			check(helper, move != null && move.kind() == DarktideMove.CHARGE, "the blade's held back: %s", move);
			live.strongDown = false;
			DarktideMoves.releaseStrike(player);
			move = DarktideMove.current(player);
			check(helper, move != null && move.kind() == DarktideMove.STRIKE, "let go, it comes down: %s", move);
			check(helper, man.getHealth() < whole == lands, "cut: %s of %s", man.getHealth(), whole);
			helper.runAfterDelay(DarktideMove.STRIKE_TICKS + 1, () -> {
				check(helper, DarktideMove.current(player) == null, "and then it's over: %s", DarktideMove.current(player));
				PowerFightTests.gone(helper, player);
				helper.succeed();
			});
		});
	}

	@GameTest(maxTicks = 80)
	public void onTheGlintItReachesAndEnds(GameTestHelper helper) {
		cut(helper, 20, 6.5, true);
	}

	@GameTest(maxTicks = 80)
	public void pastTheGlintItsACutUpClose(GameTestHelper helper) {
		cut(helper, 32, 2.0, true);
	}

	@GameTest(maxTicks = 80)
	public void pastTheGlintItDoesNotReach(GameTestHelper helper) {
		cut(helper, 32, 6.5, false);
	}
}
