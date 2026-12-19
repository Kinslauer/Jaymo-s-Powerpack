package com.jaymoskingdoms.mixin;

import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lets {@code PregenPacing} hand the chunk map's unloading a set time while Chunky runs, without the full flush that
 * waits on every chunk still being made.
 */
@Mixin(ChunkMap.class)
public interface ChunkMapUnloadsInvoker {
	@Invoker("processUnloads")
	void jaymoskingdoms$processUnloads(BooleanSupplier hasMoreTime);
}
