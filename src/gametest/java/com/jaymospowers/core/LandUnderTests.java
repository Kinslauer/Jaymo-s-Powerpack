package com.jaymospowers.core;

import com.jaymospowers.freerun.Freerun;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

/** The server doesn't make land on the spot for a player who is over it ({@link LandUnder}). */
public final class LandUnderTests {
	/** far from every other test, where nothing is made */
	private static final double FAR = 60_000.5;
	/** and another such place, where the land does come */
	private static final double SENT = 90_000.5;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static boolean there(final ServerLevel level, final double x, final double z) {
		return level.getChunkSource().getChunkNow((int) x >> 4, (int) z >> 4) != null;
	}

	@GameTest
	public void aPlayersTickDoesNotMakeLand(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final double x = player.getX(), y = player.getY(), z = player.getZ();
		final AABB here = player.getBoundingBox();
		check(helper, LandUnder.made(level, here), "the land a player stands on is made");
		check(helper, LandUnder.mayMove(player, here, x, z, x + 0.5, z), "and they may move on it");
		check(helper, !there(level, FAR, FAR), "nothing is made far away to begin with");
		check(helper, !LandUnder.mayMove(player, here, x, z, FAR, FAR), "a move onto land that isn't made isn't taken");
		// (a burning player's fire burns down by one each tick of their own)
		player.setRemainingFireTicks(110);
		check(helper, player.getRemainingFireTicks() == 110, "set alight");
		player.doTick();
		check(helper, player.getRemainingFireTicks() < 110, "a player on made land ticks: %s", player.getRemainingFireTicks());
		player.setRemainingFireTicks(110);
		player.snapTo(FAR, y, FAR);
		player.doTick();
		check(helper, player.getRemainingFireTicks() == 110, "over land that isn't made they wait for it: %s", player.getRemainingFireTicks());
		check(helper, !there(level, FAR, FAR), "and the server didn't stop to make it");
		player.snapTo(x, y, z);
		player.discard();
		helper.succeed();
	}

	/** Sent a long way off within the same world, onto land that isn't made: it is asked for while they wait, and comes. */
	@GameTest(maxTicks = 600)
	public void landWherePlayersAreSentComes(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final double x = player.getX(), y = player.getY(), z = player.getZ();
		check(helper, !there(level, SENT, SENT), "nothing is made there to begin with");
		player.teleportTo(level, SENT, y, SENT, Set.of(), 0.0F, 0.0F, true);
		helper.onEachTick(() -> {
			if (!player.isRemoved()) {
				player.doTick();
			}
		});
		helper.succeedWhen(() -> {
			check(helper, LandUnder.made(level, player.getBoundingBox()), "the land they were sent to hasn't come");
			player.snapTo(x, y, z);
			player.discard();
		});
	}

	/** What a player last stood on, left far behind in land no longer there, is let go of and not read. */
	@GameTest
	public void landLeftBehindIsLetGo(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final BlockPos left = BlockPos.containing(-FAR, player.getY() - 1, FAR), under = player.blockPosition().below();
		player.mainSupportingBlockPos = Optional.of(under);
		LandUnder.letGo(player);
		check(helper, player.mainSupportingBlockPos.isPresent(), "the block under a player on made land is kept");
		player.mainSupportingBlockPos = Optional.of(left);
		player.doTick();
		check(helper, !player.mainSupportingBlockPos.equals(Optional.of(left)), "the land left behind is let go of");
		// and a look at the ground under someone over land that isn't made finds nothing there
		final double x = player.getX(), y = player.getY(), z = player.getZ();
		player.snapTo(-FAR, y, FAR);
		check(helper, !Loaded.under(player), "the land there isn't made");
		check(helper, !Freerun.standingOn(level, player, BlockTags.FENCES, player.getX(), player.getZ()), "nothing to balance on there");
		check(helper, !Loaded.made(level, left), "and the server didn't stop to make it");
		player.snapTo(x, y, z);
		player.discard();
		helper.succeed();
	}
}
