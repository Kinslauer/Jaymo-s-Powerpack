package com.jaymoskingdoms;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

/** A building that starts outside the land being looked at is loaded in the background, not on the spot ({@link Loaded#startsRead}). */
public final class StructureStartsTests {
	/** a chunk far from every other test, where nothing is made */
	private static final ChunkPos FAR = new ChunkPos(-4000, 4000);

	private static boolean there(final ServerLevel level) {
		return level.getChunkSource().getChunkNow(FAR.x(), FAR.z()) != null;
	}

	@GameTest(maxTicks = 600)
	public void aBuildingsFirstChunkIsAskedForNotWaitedFor(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos here = helper.absolutePos(new BlockPos(1, 2, 1));
		final Structure outpost = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.PILLAGER_OUTPOST).value();
		final LevelChunk chunk = level.getChunkAt(here);
		final var before = new HashMap<Structure, it.unimi.dsi.fastutil.longs.LongSet>();
		chunk.getAllReferences().forEach((structure, starts) -> before.put(structure, new LongOpenHashSet(starts)));
		if (there(level)) {
			throw helper.assertionException("nothing is made far away to begin with");
		}
		chunk.addReferenceForStructure(outpost, FAR.pack());
		if (Loaded.startsRead(level, here, 0) || there(level)) {
			chunk.setAllReferences(before);
			throw helper.assertionException("the building's first chunk was read on the spot");
		}
		helper.succeedWhen(() -> {
			if (!Loaded.startsRead(level, here, 0)) {
				throw helper.assertionException("the building's first chunk is still loading");
			}
			chunk.setAllReferences(before);
		});
	}
}
