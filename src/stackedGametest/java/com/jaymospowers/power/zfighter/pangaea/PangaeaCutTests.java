package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** What stands in the Maw stands on the joined land: a pillar put up in the one is there on the other. */
public class PangaeaCutTests {
	private static final int TALL = 40;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(Locale.ROOT, what, args));
		}
	}

	/** The cutting itself goes on with nobody in the Maw: its ground is made and kept, a few chunks at a time. */
	@GameTest(maxTicks = 1200)
	public void theCuttingGoesOnByItself(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel maw = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level());
		PangaeaCuts.Job job = new PangaeaCuts.Job(World.PERRITO, 400, 400);
		helper.onEachTick(() -> {
			if (job.kept < 14) {
				try {
					check(helper, !PangaeaCuts.step(server, maw, job), "it shouldn't be done yet");
				} catch (IOException e) {
					throw new java.io.UncheckedIOException(e);
				}
			} else {
				check(helper, job.lows[0] > 40 && job.lows[0] < 110, "its ground should be the Maw's, not at %s", job.lows[0]);
				helper.succeed();
			}
		});
	}

	@GameTest(maxTicks = 1200)
	public void theMawStandsOnTheJoinedLand(final GameTestHelper helper) throws IOException {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel maw = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level()), trial = server.getLevel(Pangaea.TRIAL);
		check(helper, maw != null && trial != null, "there should be a Maw, and a joined land to look over");
		PangaeaPlan plan = Pangaea.trial().plan();
		Map.Entry<Long, World> piece = plan.pieces().entrySet().stream().filter(p -> p.getValue() == World.MAW).findFirst().orElseThrow();
		double[] heart = plan.heart((int) (piece.getKey() >> 32), piece.getKey().intValue());
		// the spot on its piece that's farthest from anybody else's
		int bestX = 0, bestZ = 0;
		double most = 0.0;
		for (int x = ((int) heart[0] >> 4) - 24; x <= ((int) heart[0] >> 4) + 24; x++) {
			for (int z = ((int) heart[1] >> 4) - 24; z <= ((int) heart[1] >> 4) + 24; z++) {
				Spot spot = plan.at(x * 16 + 8, z * 16 + 8);
				double room = Math.min(spot.seam(), spot.shore());
				if (spot.world() == World.MAW && room > most) {
					most = room;
					bestX = x;
					bestZ = z;
				}
			}
		}
		check(helper, most > 110.0, "its piece should have room on it, not %s", most);
		int[] corner = PangaeaCuts.corner(World.MAW);
		int mawX = bestX - ((int) heart[0] >> 4) + corner[0] + PangaeaCut.WIDE / 2, mawZ = bestZ - ((int) heart[1] >> 4) + corner[1] + PangaeaCut.WIDE / 2;
		maw.getChunk(mawX, mawZ);
		int foot = maw.getHeight(Heightmap.Types.WORLD_SURFACE, mawX * 16 + 8, mawZ * 16 + 8);
		for (int y = 0; y < TALL; y++) {
			maw.setBlock(new BlockPos(mawX * 16 + 8, foot + y, mawZ * 16 + 8), Blocks.GOLD_BLOCK.defaultBlockState(), 2);
		}
		maw.setBlock(new BlockPos(mawX * 16 + 4, foot + 3, mawZ * 16 + 4), Blocks.CHEST.defaultBlockState(), 2);
		Path folder = PangaeaCut.folder(server, World.MAW);
		Files.createDirectories(folder);
		int[] lows = new int[PangaeaCut.WIDE * PangaeaCut.WIDE];
		Arrays.fill(lows, PangaeaCut.keep(folder, maw.getChunk(mawX, mawZ)));
		PangaeaCut.done(server, World.MAW, corner[0], corner[1], lows);
		PangaeaCut cut = PangaeaCut.read(server, World.MAW);
		check(helper, cut != null && cut.x() == corner[0] && cut.street() == lows[0] && cut.has(mawX, mawZ), "the cut should be read as it was written");
		PangaeaCuts.put(cut);

		trial.getChunk(bestX, bestZ);
		int gold = 0, chests = 0;
		for (int y = trial.getMinY(); y <= trial.getMaxY(); y++) {
			gold += trial.getBlockState(new BlockPos(bestX * 16 + 8, y, bestZ * 16 + 8)).is(Blocks.GOLD_BLOCK) ? 1 : 0;
			chests += trial.getBlockState(new BlockPos(bestX * 16 + 4, y, bestZ * 16 + 4)).is(Blocks.CHEST) ? 1 : 0;
		}
		check(helper, gold == TALL && chests == 0, "the pillar should stand here as it does there, and nothing with anything in it: %s high, %s chests", gold, chests);
		int top = trial.getHeight(Heightmap.Types.WORLD_SURFACE, bestX * 16 + 8, bestZ * 16 + 8) - TALL;
		check(helper, top == foot + Pangaea.trial().sea() - 63, "it should stand as high over the sea as it did: %s, from %s", top, foot);
		check(helper, trial.getBiome(new BlockPos(bestX * 16 + 8, top, bestZ * 16 + 8)).is(net.minecraft.resources.Identifier.parse("jaymospowers:maw_void")), "the Maw's air should lie over it");
		check(helper, trial.getBlockState(new BlockPos(bestX * 16 + 8, trial.getMinY(), bestZ * 16 + 8)).is(Blocks.BEDROCK), "it should stand on bedrock");
		helper.succeed();
	}
}
