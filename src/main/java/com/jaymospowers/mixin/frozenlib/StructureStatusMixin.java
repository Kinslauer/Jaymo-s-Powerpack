package com.jaymospowers.mixin.frozenlib;

import com.jaymospowers.core.Loaded;
import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * FrozenLib (shipped unchanged, nothing of it copied) looks up every tick which structures each player stands in, for its
 * music and weather. Each look-up gets the chunk the structure starts in, and where that isn't loaded the whole server
 * waits for it: 30% of its time and one 11.9 s tick on a test flight over saved land. Here a player whose structures'
 * first chunks aren't loaded yet keeps what was last known until they are. Skipped when the mod isn't there.
 */
@Pseudo
@Mixin(targets = "net.frozenblock.lib.levelgen.structure.impl.status.StructureStatusUpdater", remap = false)
abstract class StructureStatusMixin {
	@Inject(method = "updatePlayerStructureStatus", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymospowers$whenLoaded(Registry<Structure> registry, StructureManager structures, ServerPlayer player, CallbackInfo ci) {
		if (!Loaded.structureStarts(player.level(), player.blockPosition())) {
			ci.cancel();
		}
	}
}
