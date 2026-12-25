package com.jaymoskingdoms;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Game tests for the homes trapped against thieves with what comes out of nanite nests ({@link HomeTraps}). */
public final class HomeTrapTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static String id(final BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
	}

	@GameTest
	public void aHomesChestIsGivenATrapOrAnEye(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				for (int y = 0; y < 4; y++) {
					helper.setBlock(new BlockPos(x, y, z), y == 0 || x == 0 || z == 0 || x == 7 || z == 7 ? Blocks.OAK_PLANKS : Blocks.AIR);
				}
			}
		}
		final BlockPos chest = new BlockPos(3, 1, 1);
		helper.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
		check(helper, HomeTraps.layTrap(level, helper.absolutePos(chest)), "a floor to lay it in");
		final BlockState moss = helper.getBlockState(new BlockPos(3, 0, 2));
		check(helper, id(moss).equals("jaymosnanites:moss_trap"), "before the chest: %s", id(moss));
		check(helper, moss.toString().contains("kept=true"), "one that knows the household: %s", moss);
		check(helper, HomeTraps.isMossTrap(moss) && HomeTraps.isTrap(moss), "a trap to whoever has the eye for one");

		helper.setBlock(new BlockPos(3, 0, 2), Blocks.OAK_PLANKS);
		final BlockPos eye = HomeTraps.hangEye(level, helper.absolutePos(chest));
		check(helper, eye != null && id(level.getBlockState(eye)).equals("jaymosnanites:sentry_eye"), "a wall to hang it in");
		final BlockState hung = level.getBlockState(eye);
		check(helper, hung.toString().contains("watch=players"), "watching for people: %s", hung);
		final BlockPos looksAt = eye.relative(hung.getValue(BlockStateProperties.FACING));
		check(helper, level.getBlockState(looksAt).isAir(), "into the room");

		helper.setBlock(new BlockPos(3, 1, 2), Blocks.OAK_PLANKS);
		check(helper, !HomeTraps.layTrap(level, helper.absolutePos(chest)), "nothing for a chest nobody can stand before");
		helper.succeed();
	}
}
