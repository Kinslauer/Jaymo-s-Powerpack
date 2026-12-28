package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.SolmeriTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The Gatekeeper: his usual trial and his cloak's lash, that he's only faced with incursions there have been, and his gate. */
public final class GatekeeperTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static TheGatekeeper keeper(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		return helper.spawn(StarlightBosses.THE_GATEKEEPER, new BlockPos(2, 1, 2));
	}

	private static ServerPlayer player(final GameTestHelper helper) {
		return SolmeriTests.visitor(helper, new Vec3(5.5, 1.0, 5.5));
	}

	@GameTest
	public void isntBlamedForNothing(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.ACCUSE);
		check(helper, !g.activated() && !g.earnest(), "with no incursion ever, he shouldn't fight over one");
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.SLAY);
		check(helper, g.isAlive(), "nobody who hasn't beaten him should be able to finish him");
		g.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 600)
	public void lashesInHisUsualTrial(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.CHALLENGE);
		check(helper, g.activated() && !g.earnest() && g.getMaxHealth() == (float) TheGatekeeper.HEALTH, "he should fight his usual trial, with %s in him", g.getMaxHealth());
		helper.onEachTick(() -> {
			// (his leaps and dashes take him off this small floor, and from under it he can't see them)
			final Vec3 at = helper.relativeVec(g.position());
			if (!g.isRemoved() && (at.y < 1.0 || at.x < 0.0 || at.z < 0.0 || at.x > 8.0 || at.z > 8.0)) {
				final Vec3 back = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
				g.teleportTo(back.x, back.y, back.z);
			}
		});
		helper.succeedWhen(() -> {
			player.setHealth(player.getMaxHealth());
			check(helper, g.lashes > 0, "his cloak should have lashed out: he's fighting %s, doing %s, after %s, %s blocks off, seen %s, them alive %s, at %s", g.activated(), g.behaviorState(), g.getTarget(),
				g.distanceTo(player), g.hasLineOfSight(player), player.isAlive(), helper.relativeVec(g.position()));
			g.discard();
		});
	}

	@GameTest
	public void hisGateStands(final GameTestHelper helper) {
		final BlockPos ground = helper.absolutePos(new BlockPos(4, 1, 4));
		check(helper, GatekeeperGate.raise(helper.getLevel(), ground), "his gate should go up");
		int spawners = 0;
		for (final BlockPos pos : BlockPos.betweenClosed(ground.offset(-8, 0, -8), ground.offset(8, 9, 8))) {
			if (helper.getLevel().getBlockState(pos).is(StarlightBosses.GATEKEEPER_SPAWNER)) {
				spawners++;
				helper.getLevel().setBlockAndUpdate(pos.immutable(), Blocks.AIR.defaultBlockState());
			}
		}
		check(helper, spawners == 1, "he should wait at it, once, not %s times", spawners);
		helper.succeed();
	}
}
