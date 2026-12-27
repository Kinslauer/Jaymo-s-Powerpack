package com.jaymoskitchen.mixin;

import com.jaymoskitchen.pw.core.Loaded;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Stray cats and pillager patrols are tried only on land that is made. The game's own check is also true of land still
 * being made, and reading that stops the whole server until it's there (see Loaded).
 */
@Mixin({CatSpawner.class, PatrolSpawner.class})
abstract class SpawnOnMadeLandMixin {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;hasChunksAt(IIII)Z"))
	private boolean jaymoskitchen$madeLand(ServerLevel level, int minX, int minZ, int maxX, int maxZ, Operation<Boolean> original) {
		return Loaded.made(level, minX, minZ, maxX, maxZ) && original.call(level, minX, minZ, maxX, maxZ);
	}
}
