package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.SolmeriTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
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
		final TheGatekeeper g = helper.spawn(StarlightBosses.THE_GATEKEEPER, new BlockPos(2, 1, 2));
		// (to OffRoofs this floor is a roof: it puts him on the room's ceiling)
		final Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
		g.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		return g;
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

	/** Fighting {@code player}, with one move begun and the rest of him kept out of it. */
	private static void sets(final TheGatekeeper g, final ServerPlayer player, final int move) {
		// (nobody can be hurt until their game has loaded)
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.CHALLENGE);
		// (a move only ever starts with somebody to go for, and he takes his foe a tick after he says yes)
		g.setTarget(player);
		g.behaviors().start(move);
	}

	@GameTest(maxTicks = 80)
	public void seizesAndThrows(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.SEIZE);
		final boolean[] saw = new boolean[2];
		helper.onEachTick(() -> {
			if (g.seized() == player) {
				saw[0] = true;
				saw[1] |= player.getDeltaMovement().y > 0.1;
			}
		});
		helper.succeedWhen(() -> {
			check(helper, saw[0], "his tendrils should have caught who stood still (doing %s, %s ticks in, them hurt %s)", g.behaviorState(), g.behaviorTicks(), player.getHealth());
			check(helper, saw[1], "and lifted them");
			check(helper, g.seized() == null && player.getDeltaMovement().horizontalDistance() > 0.8, "and thrown them (going %s)", player.getDeltaMovement());
			g.discard();
		});
	}

	@GameTest(maxTicks = 80)
	public void letsGoWhenStruck(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.SEIZE);
		helper.succeedWhen(() -> {
			check(helper, g.seized() == player, "he should have hold of them");
			g.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 6.0F);
			check(helper, g.seized() == null, "struck by who he holds, he should let go");
			g.discard();
		});
	}

	@GameTest(maxTicks = 160)
	public void climbsAfterThem(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		for (int y = 1; y < 5; y++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
				helper.setBlock(new BlockPos(7, y, z), Blocks.STONE);
			}
		}
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(7.0, 5.0, 2.5));
		sets(g, player, TheGatekeeper.STALK);
		check(helper, helper.relativeVec(g.position()).y < 1.5, "he should start at the foot of the wall, not at %s", helper.relativeVec(g.position()));
		final double[] top = {0.0};
		helper.onEachTick(() -> {
			player.setHealth(player.getMaxHealth());
			if (g.behaviorState() == TheGatekeeper.STALK) {
				top[0] = Math.max(top[0], helper.relativeVec(g.position()).y);
			}
		});
		helper.succeedWhen(() -> {
			check(helper, top[0] > 5.9, "his tendrils should have carried him up the wall (he got to %s, is at %s, doing %s)", top[0], helper.relativeVec(g.position()), g.behaviorState());
			check(helper, g.behaviorState() != TheGatekeeper.STALK && !g.isNoGravity(), "and let him drop");
			g.discard();
		});
	}

	@GameTest(maxTicks = 60)
	public void burstsAllRound(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.BURST);
		final float whole = player.getHealth();
		helper.succeedWhen(() -> {
			check(helper, g.behaviorState() == TheGatekeeper.BURST && g.behaviorTicks() > TheGatekeeper.BURST_OUT, "wait for it");
			check(helper, player.getHealth() < whole, "his burst should have hurt them, %s blocks off", g.distanceTo(player));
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
