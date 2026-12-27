package com.jaymospowers.core;

import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.predicates.LocationPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

/** Asking which structure a place is in never makes the server fetch the chunk that structure starts in. */
public final class WhereYouStandTests {
	/** a chunk far from every other test, where nothing is made */
	private static final ChunkPos FAR = new ChunkPos(-4000, 4000);

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static boolean fetched(final ServerLevel level) {
		return level.getChunkSource().getChunk(FAR.x(), FAR.z(), ChunkStatus.STRUCTURE_STARTS, false) != null;
	}

	@GameTest
	public void lookingUpAStructureDoesNotFetchItsStart(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos here = helper.absolutePos(new BlockPos(1, 2, 1));
		final Holder<Structure> outpost = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.PILLAGER_OUTPOST);
		final LevelChunk chunk = level.getChunkAt(here);
		final var before = Set.copyOf(chunk.getReferencesForStructure(outpost.value()));
		check(helper, !fetched(level), "nothing is made far away to begin with");
		chunk.addReferenceForStructure(outpost.value(), FAR.pack());
		try {
			check(helper, !Loaded.structureStarts(level, here), "the structure's first chunk isn't loaded");
			final LocationPredicate inside = LocationPredicate.Builder.inStructure(outpost).build();
			check(helper, !inside.matches(level, here.getX(), here.getY(), here.getZ()), "until it is, the place counts as outside");
			check(helper, !fetched(level), "and an advancement's check didn't fetch it");
			level.getChunkSource().getGenerator().getMobsAt(level, level.structureManager(), MobCategory.MONSTER, here);
			check(helper, !fetched(level), "nor did a mob about to spawn");
		} finally {
			final var all = new java.util.HashMap<>(chunk.getAllReferences());
			all.put(outpost.value(), new it.unimi.dsi.fastutil.longs.LongOpenHashSet(before));
			chunk.setAllReferences(all);
		}
		helper.succeed();
	}
}
