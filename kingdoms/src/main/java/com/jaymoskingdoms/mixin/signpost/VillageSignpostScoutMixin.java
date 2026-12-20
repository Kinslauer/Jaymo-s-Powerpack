package com.jaymoskingdoms.mixin.signpost;

import com.jaymoskingdoms.Scout;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Signpost (Gollorum, GPL-3.0-only; shipped unchanged) names each village signpost after the village it stands in: a
 * moment after the post appears, it asks the game for the nearest village start, out to 100 placement cells, on the
 * server thread. That search has every village spot's land made far enough to read its start, so a post at the edge of a
 * new world's land held the whole server while it waited: 3 s at 9:12 and 12 s at 10:45 on the Deck (2026-12-20).
 * <p>
 * The search is {@link Scout}'s instead, the one Kingdoms' own lookups use: only {@link #RINGS} placement cells round the
 * post (Signpost keeps an answer within 512 blocks only), reading the starts the game has made or saved and leaving out
 * any spot whose land isn't made yet, without making it. A post stands in its own village, whose land is made by then,
 * so it still finds it.
 */
@Mixin(targets = "gollorum.signpost.minecraft.worldgen.VillageGenUtils", remap = false)
abstract class VillageSignpostScoutMixin {
	/** How many placement cells round the post are searched: a village spot is about 34 chunks apart, 512 blocks is within two. */
	@Unique
	private static final int RINGS = 2;

	@WrapOperation(method = "lambda$getVillageLocationFor$1", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;findNearestMapStructure(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/HolderSet;Lnet/minecraft/core/BlockPos;IZ)Lcom/mojang/datafixers/util/Pair;"))
	private static Pair<BlockPos, Holder<Structure>> jaymoskingdoms$madeOnly(ChunkGenerator generator, ServerLevel level, HolderSet<Structure> villages,
		BlockPos from, int radius, boolean skipKnown, Operation<Pair<BlockPos, Holder<Structure>>> original) {
		BlockPos found = Scout.nearest(level, net.minecraft.tags.StructureTags.VILLAGE, from, RINGS, chunk -> false, new ArrayList<>());
		return found == null ? null : Pair.of(found, null);
	}
}
