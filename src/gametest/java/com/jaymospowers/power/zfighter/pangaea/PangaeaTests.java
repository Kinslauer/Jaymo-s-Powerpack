package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** The joined land: every world has its share of it, and you can walk from any piece to the next. */
public class PangaeaTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(java.util.Locale.ROOT, what, args));
		}
	}

	@GameTest
	public void everyWorldHasItsShare(final GameTestHelper helper) {
		for (long seed = 1; seed < 9; seed++) {
			for (List<World> joined : List.of(List.of(World.NETHER, World.AETHER, World.FELL), List.of(World.NETHER, World.AETHER, World.FELL, World.MOON, World.GLACIA),
				List.of(World.values()))) {
				PangaeaPlan plan = new PangaeaPlan(seed * 7919L, 500, -900, joined);
				Map<World, Integer> count = new EnumMap<>(World.class);
				plan.pieces().values().forEach(world -> count.merge(world, 1, Integer::sum));
				int all = plan.pieces().size();
				check(helper, all >= 35 && all <= 80, "seed %s: %s pieces", seed, all);
				check(helper, count.get(World.OVERWORLD) >= all * 0.25 && count.get(World.OVERWORLD) <= all * 0.45, "seed %s: the Overworld keeps about a third, not %s of %s",
					seed, count.get(World.OVERWORLD), all);
				for (World world : joined) {
					check(helper, count.getOrDefault(world, 0) >= 1, "seed %s: %s should have a piece: %s", seed, world, count);
				}
				check(helper, count.get(World.FELL) == 1, "seed %s: the world that fell has one piece", seed);
				check(helper, count.keySet().stream().allMatch(world -> world == World.OVERWORLD || joined.contains(world)), "seed %s: no world that wasn't lost: %s", seed, count);
				Spot middle = plan.at(500, -900), same = new PangaeaPlan(seed * 7919L, 500, -900, joined).at(500, -900);
				check(helper, middle.equals(same), "seed %s: it should be the same land every time it's worked out", seed);
				check(helper, middle.land() && !plan.at(6500, -900).land(), "seed %s: land in the middle and sea far out", seed);
			}
		}
		helper.succeed();
	}

	/** Walks across a seam of every world's nearest piece: ground all the way, and no wall too high to climb where it holds. */
	@GameTest(maxTicks = 2400)
	public void youCanWalkAcross(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel().getServer().getLevel(Pangaea.TRIAL);
		check(helper, level != null, "there should be a joined land to look over");
		PangaeaLand land = Pangaea.trial();
		Set<World> there = EnumSet.copyOf(land.there());
		check(helper, there.containsAll(List.of(World.OVERWORLD, World.MOON, World.RUSTFALL, World.GLACIA, World.CINDER, World.VERDANT, World.SOLMERE, World.WROTH)),
			"worlds whose ground couldn't be read: only %s", there);
		java.util.ArrayDeque<int[]> seams = new java.util.ArrayDeque<>();
		Set<World> done = EnumSet.noneOf(World.class);
		for (Map.Entry<Long, World> piece : land.plan().pieces().entrySet()) {
			double[] heart = land.plan().heart((int) (piece.getKey() >> 32), piece.getKey().intValue());
			if (land.plan().shore((int) heart[0], (int) heart[1]) < 500.0 || !done.add(piece.getValue())) {
				continue;
			}
			// out along x from its middle to where the next piece starts
			int x = (int) heart[0], z = (int) heart[1];
			Spot at = land.plan().at(x, z);
			for (int step = 0; step < 900 && land.plan().at(x, z).cellX() == at.cellX() && land.plan().at(x, z).cellZ() == at.cellZ(); step++) {
				x++;
			}
			seams.add(new int[] {x, z, piece.getValue().ordinal()});
		}
		check(helper, seams.size() >= 6, "seams to cross: %s", seams.size());
		helper.onEachTick(() -> {
			int[] seam = seams.poll();
			if (seam == null) {
				helper.succeed();
				return;
			}
			int last = Integer.MIN_VALUE;
			for (int x = seam[0] - 12; x <= seam[0] + 12; x++) {
				LevelChunk chunk = level.getChunk(x >> 4, seam[1] >> 4);
				int top = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, seam[1] & 15);
				World world = World.values()[seam[2]];
				check(helper, top > land.sea() - 40 && top < land.sea() + 90, "%s's seam at %s %s: the ground is at %s", world, x, seam[1], top);
				check(helper, level.getBlockState(new BlockPos(x, level.getMinY(), seam[1])).is(Blocks.BEDROCK), "%s: it should stand on bedrock", world);
				if (last != Integer.MIN_VALUE && land.plan().gape(x, seam[1]) == 0.0 && land.plan().gape(x - 1, seam[1]) == 0.0) {
					// (a tree on one side can stand over the seam)
					check(helper, Math.abs(top - last) <= 26, "%s's seam at %s %s: a step of %s", world, x, seam[1], top - last);
				}
				last = top;
			}
		});
	}
}
