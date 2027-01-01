package com.jaymoskingdoms;

import com.jaymoskingdoms.astronomy.ArmillarySphereBlock;
import com.jaymoskingdoms.astronomy.TelescopeBlock;
import com.jaymoskingdoms.astronomy.TelescopeBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** The telescope and the sphere in an observatory's yard ({@link Observatory}), whichever way the village turned it. */
public final class ObservatoryTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Where the game puts (x, y, z) of an 11 by 11 template turned {@code turn} about {@code corner}. */
	private static BlockPos game(final BlockPos corner, final Rotation turn, final int x, final int y, final int z) {
		return StructureTemplate.transform(new BlockPos(x, y, z), Mirror.NONE, turn, BlockPos.ZERO).offset(corner);
	}

	@GameTest
	public void theYardIsFoundWhicheverWayItsTurned(final GameTestHelper helper) {
		final BlockPos corner = new BlockPos(100, 60, -40);
		for (final Rotation turn : Rotation.values()) {
			final BoundingBox box = BoundingBox.fromCorners(game(corner, turn, 0, 0, 0), game(corner, turn, 10, 9, 10));
			for (final int[] at : new int[][] {{3, 4, 9}, {7, 4, 9}, {0, 0, 0}, {10, 2, 1}}) {
				check(helper, Observatory.at(box, turn, at[0], at[1], at[2]).equals(game(corner, turn, at[0], at[1], at[2])), "turned %s, %s should be at %s, not %s",
					turn, java.util.Arrays.toString(at), game(corner, turn, at[0], at[1], at[2]), Observatory.at(box, turn, at[0], at[1], at[2]));
			}
		}
		helper.succeed();
	}

	@GameTest
	public void theyAreStoodWhereTheresRoomAndSky(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos corner = helper.absolutePos(BlockPos.ZERO).above(40);
		final Rotation turn = Rotation.CLOCKWISE_90;
		final BoundingBox box = BoundingBox.fromCorners(corner, corner.offset(10, 9, 10));
		check(helper, !Observatory.stand(level, box, turn), "not on the air");
		for (int x = 0; x <= 10; x++) {
			for (int z = 0; z <= 10; z++) {
				level.setBlockAndUpdate(Observatory.at(box, turn, x, 3, z), Blocks.STONE.defaultBlockState());
			}
		}
		// (somebody has put a barrel in the first place)
		level.setBlockAndUpdate(Observatory.at(box, turn, 3, 4, 9), Blocks.BARREL.defaultBlockState());
		final boolean stood = Observatory.stand(level, box, turn);
		final BlockPos telescope = Observatory.telescope(level, box, turn), sphere = Observatory.at(box, turn, 7, 4, 9);
		final boolean there = Observatory.at(box, turn, 2, 4, 9).equals(telescope) && level.getBlockEntity(telescope) instanceof TelescopeBlockEntity t && t.pitch() < 0.0F
			&& level.getBlockState(sphere).is(ArmillarySphereBlock.BLOCK);
		for (final BlockPos p : BlockPos.betweenClosed(corner, corner.offset(10, 9, 10))) {
			level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
		}
		check(helper, stood && there, "the telescope goes beside the barrel and the sphere in its place: stood %s, telescope at %s", stood, telescope);
		for (int n = 0; n < Observatory.LINES; n++) {
			check(helper, Language.getInstance().has("speech.jaymoskingdoms.observatory.lend." + n), "nobody has written lend.%s", n);
		}
		helper.succeed();
	}

	@GameTest
	public void aTelescopeCanBeCarriedOff(final GameTestHelper helper) {
		final BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
		helper.getLevel().setBlockAndUpdate(at, TelescopeBlock.BLOCK.defaultBlockState());
		final java.util.List<net.minecraft.world.item.ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(helper.getLevel().getBlockState(at), helper.getLevel(), at,
			helper.getLevel().getBlockEntity(at));
		check(helper, drops.size() == 1 && drops.getFirst().is(TelescopeBlock.ITEM), "broken, it's a telescope to take up: %s", drops);
		helper.succeed();
	}
}
