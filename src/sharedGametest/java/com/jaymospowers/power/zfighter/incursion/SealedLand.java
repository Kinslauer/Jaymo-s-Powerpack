package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pangaea.PangaeaWay;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The joined land once the last incursion has sealed it: World Making and the Gatekeeper still mend what else was lost. Called while the lands are joined ({@code pangaea.PangaeaJoining}). */
public final class SealedLand {
	private SealedLand() {
	}

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(java.util.Locale.ROOT, what, args));
		}
	}

	/** All in one go with no waiting, and put back after, so nothing else sees it. */
	public static void check(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerLevel home = server.overworld();
		final Integer lost = home.getAttached(LostWorlds.LOST);
		final LastIncursion.State ending = home.getAttached(LastIncursion.STATE);
		// (low down: a hill is looked for from five blocks over the ground, and the test's own roof is eight up)
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
				helper.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK);
			}
		}
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		final Vec3 at = helper.absoluteVec(new Vec3(4.5, 2.0, 4.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 90.0F);
		try {
			check(helper, PangaeaWay.open(), "the joined land should be open");
			home.setAttached(LostWorlds.LOST, 1 << ZFighterSpace.GLACIA | 1 << ZFighterSpace.CINDER);
			home.removeAttached(LastIncursion.STATE);
			check(helper, Orchestrator.wrong(server) == Orchestrator.JOINED, "unsealed, it's the joining that can be undone");
			home.setAttached(LastIncursion.STATE, new LastIncursion.State(false, false, true));
			check(helper, Orchestrator.wrong(server) == Orchestrator.LOST, "sealed, the lost worlds should be what can be mended");
			check(helper, WorldPower.make(player) > 0 && Integer.bitCount(LostWorlds.all(server)) == 1, "World Making should mend a lost world");
			check(helper, Orchestrator.frees(player) == null && LostWorlds.all(server) == 0, "and so should the Gatekeeper");
			check(helper, Orchestrator.wrong(server) == Orchestrator.NOTHING && Orchestrator.frees(player) == null, "with none lost there's nothing left to undo");
			check(helper, WorldPower.make(player) > 0, "World Making should raise a hill");
			helper.assertBlockPresent(Blocks.DIRT, new BlockPos(4, 3, 4));
			check(helper, PangaeaWay.open(), "and the lands should still be joined");
		} finally {
			server.getPlayerList().remove(player);
			if (lost == null) {
				home.removeAttached(LostWorlds.LOST);
			} else {
				home.setAttached(LostWorlds.LOST, lost);
			}
			if (ending == null) {
				home.removeAttached(LastIncursion.STATE);
			} else {
				home.setAttached(LastIncursion.STATE, ending);
			}
		}
	}
}
