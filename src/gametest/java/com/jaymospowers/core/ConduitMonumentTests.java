package com.jaymospowers.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** Earth &amp; Water's conduit monument raises only the pillars of the chunk being made (ConduitMonumentReachMixin). */
public final class ConduitMonumentTests {
	private static final String PIECE = "potatowolfie.earth_and_water.structure.conduit_monument.ConduitMonumentGenerator$Piece";
	private static final int UP = 100, GAP = 5;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void pillarsStayWithTheirChunk(final GameTestHelper helper) throws ReflectiveOperationException {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(BlockPos.ZERO).above(UP);
		final Class<?> kind = Class.forName(PIECE);
		final Constructor<?> make = kind.getConstructor(StructureTemplateManager.class, Identifier.class, BlockPos.class, Rotation.class, int.class);
		final StructurePiece piece = (StructurePiece) make.newInstance(level.getServer().getStructureTemplateManager(),
			Identifier.fromNamespaceAndPath("earth-and-water", "conduit_monument/center_1"), at, Rotation.NONE, 0);
		final BoundingBox box = piece.getBoundingBox();
		check(helper, box.getXSpan() >= 14, "the monument's middle is %s wide, too small to tell", box.getXSpan());
		final int ground = at.getY() - GAP - 1;
		layer(level, box, ground, Blocks.STONE.defaultBlockState());
		layer(level, box, at.getY(), Blocks.STONE.defaultBlockState());
		// (the chunk being made holds only the piece's first two columns)
		final BoundingBox chunk = new BoundingBox(box.minX(), box.minY(), box.minZ(), box.minX() + 1, box.maxY(), box.maxZ());
		final Method fill = kind.getDeclaredMethod("fillUnderStructure", WorldGenLevel.class, BoundingBox.class, RandomSource.class);
		fill.setAccessible(true);
		fill.invoke(piece, level, chunk, RandomSource.create(5));
		int near = 0, far = 0;
		for (final BlockPos pos : BlockPos.betweenClosed(box.minX() - 16, ground + 1, box.minZ() - 16, box.maxX() + 16, at.getY() - 1, box.maxZ() + 16)) {
			if (!level.getBlockState(pos).isAir()) {
				if (pos.getX() <= chunk.maxX()) {
					near++;
				} else if (pos.getX() > chunk.maxX() + 8) {
					far++;
				}
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
		layer(level, box, ground, Blocks.AIR.defaultBlockState());
		layer(level, box, at.getY(), Blocks.AIR.defaultBlockState());
		check(helper, near > 0, "no pillar was raised in the chunk itself");
		check(helper, far == 0, "%s blocks of pillar were raised for other chunks", far);
		helper.succeed();
	}

	private static void layer(final ServerLevel level, final BoundingBox box, final int y, final BlockState state) {
		for (final BlockPos pos : BlockPos.betweenClosed(box.minX(), y, box.minZ(), box.maxX(), y, box.maxZ())) {
			level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}
}
