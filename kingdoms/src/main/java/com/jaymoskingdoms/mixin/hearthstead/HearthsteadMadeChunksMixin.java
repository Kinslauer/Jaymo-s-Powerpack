package com.jaymoskingdoms.mixin.hearthstead;

import com.jaymoskingdoms.Loaded;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Hearthstead (all rights reserved, never edited) guards its village life's block reads with {@code isLoaded}, which in
 * 26.3 is also true of a chunk that is only scheduled and still generating; its reads then held the server thread till
 * the chunk was made (Ambience.scan, 3 s on the Deck when a player arrived in new land near a village). Here its
 * per-tick life code asks {@link Loaded#made} instead, so a chunk still being made counts as not loaded: Hearthstead skips
 * it, as it already does a chunk that isn't loaded. In its two one-time sweeps of a village's blocks ({@code scan}) a
 * neighbour across a chunk edge that isn't made yet reads as air; the sweeps themselves wait while land round the village
 * is being made ({@link HearthsteadLifeSweepMixin}, {@link HearthsteadAmbienceSweepMixin}).
 */
@Pseudo
@Mixin(targets = {"com.hearthstead.life.VillageLife", "com.hearthstead.life.Ambience", "com.hearthstead.life.Caravans",
	"com.hearthstead.life.DoorAnim", "com.hearthstead.life.Festivals"}, remap = false)
abstract class HearthsteadMadeChunksMixin {
	@Redirect(method = {"tick", "scan", "gates", "patrol", "music", "village", "spot", "spotToward", "step", "clearAll"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isLoaded(Lnet/minecraft/core/BlockPos;)Z"), require = 0)
	private static boolean jaymoskingdoms$made(ServerLevel level, BlockPos pos) {
		return Loaded.made(level, pos);
	}

	@Redirect(method = "scan", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
		require = 0)
	private static BlockState jaymoskingdoms$madeState(ServerLevel level, BlockPos pos) {
		return Loaded.made(level, pos) ? level.getBlockState(pos) : Blocks.AIR.defaultBlockState();
	}
}
