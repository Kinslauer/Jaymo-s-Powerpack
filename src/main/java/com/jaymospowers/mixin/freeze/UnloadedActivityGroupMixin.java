package com.jaymospowers.mixin.freeze;

import com.jaymospowers.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Unloaded Activity (Moono, shipped unchanged, nothing of it copied) catches a chunk up on what it missed together with
 * the chunks round it that share a group (water freezing, grass growing), and sets blocks in those too. It asks the
 * game's {@code hasChunk} which of them are there, and in 26.3 that is also true of a chunk only scheduled: getting it held
 * the server thread until it was made, and a block set at the edge of one that was made told the blocks beside it, in land
 * still being made, with the same wait (together 99 s of stops in one crew run). A chunk joins in only when it and the
 * eight round it are made; until then it is left out, as the mod leaves out one that isn't loaded, and has its own turn
 * when it ticks itself (the game only ticks a chunk whose neighbours are there). That holds while the mod's own
 * {@code maxForcedChunkLoads} is 0, as it comes: above that it loads left-out chunks itself, and waits for them. Skipped when Unloaded Activity isn't there.
 */
@Pseudo
@Mixin(targets = "dev.moono.unloadedactivity.TimeMachine", remap = false)
abstract class UnloadedActivityGroupMixin {
	@WrapOperation(method = "generateActiveGroupDataMap", require = 0, at = @At(value = "INVOKE",
		target = "Ldev/moono/unloadedactivity/GameUtils;isChunkLoaded(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;)Z"))
	private static boolean jaymospowers$edgesMadeToo(Level level, ChunkPos pos, Operation<Boolean> original) {
		return original.call(level, pos) && (!(level instanceof ServerLevel server)
			|| Loaded.made(server, pos.getMinBlockX() - 1, pos.getMinBlockZ() - 1, pos.getMaxBlockX() + 1, pos.getMaxBlockZ() + 1));
	}
}
