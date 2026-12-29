package com.jaymospowers.power.zfighter.pangaea;

import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.Spot;
import com.jaymospowers.power.zfighter.pangaea.PangaeaPlan.World;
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

/** The trial land, on the server that has every world: you can walk from any piece to the next. */
public class PangaeaWalkTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(java.util.Locale.ROOT, what, args));
		}
	}

	/** Walks across a seam of every world's nearest piece: ground all the way, and no wall too high to climb where it holds. */
	@GameTest(maxTicks = 2400)
	public void youCanWalkAcross(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel().getServer().getLevel(Pangaea.TRIAL);
		check(helper, level != null, "there should be a joined land to look over");
		PangaeaLand land = Pangaea.trial();
		Set<World> there = EnumSet.copyOf(land.there());
		check(helper, there.containsAll(List.of(World.OVERWORLD, World.MOON, World.RUSTFALL, World.GLACIA, World.CINDER, World.VERDANT, World.SOLMERE, World.WROTH, World.HALFDAY, World.FATHOM, World.TWAIN,
			World.CULLET, World.LONGBONE, World.WORKS)),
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
				BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, top, seam[1]);
				String hangs = level.getBlockState(at).toString();
				while (top >= land.sea() + 90 && top > level.getMinY()) {
					// (something of the Aether's hanging over it, an isle's edge or a cloud, which chunk's made first decides: the ground's under that)
					while (top > level.getMinY() && !level.getBlockState(at.setY(top)).isAir()) {
						top--;
					}
					while (top > level.getMinY() && level.getBlockState(at.setY(top)).isAir()) {
						top--;
					}
				}
				check(helper, top > land.sea() - 40 && top < land.sea() + 90, "%s's seam at %s %s: the ground is at %s, under %s", world, x, seam[1], top, hangs);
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
