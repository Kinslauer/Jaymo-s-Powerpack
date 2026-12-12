package com.jaymoskingdoms.mixin.tweaks;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The sea refills with fish half as often (Andy 2026-12-11, cutting the server's work while sailing: "The sea refills with
 * fish half as often"). The game tries every water kind (fish, bigger swimmers, cave water creatures, axolotls) in every
 * spawning chunk every tick; now a chunk tries them only on every other tick, half the chunks on even ticks and half on
 * odd, so the spawner's searches for water spots are halved. The water caps ({@link MonsterCapMixin}) are unchanged: a
 * stretch of sea still fills to the same numbers, it only takes longer after fish die, despawn or are left behind.
 * <p>
 * In a One Dimension world CustomChunks runs a chunk's spawning once for each band within the same tick, so all of a
 * chunk's bands skip or try together: each band is tried half as often too (Powers' {@code BandSpawnNearPlayersMixin}
 * drops bands with no player near before this is asked).
 */
@Mixin(NaturalSpawner.class)
abstract class SeaRefillMixin {
	@WrapOperation(method = "spawnForChunk", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/NaturalSpawner$SpawnState;canSpawnForCategoryLocal(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/world/level/ChunkPos;)Z"))
	private static boolean jaymoskingdoms$halfSeaRefill(NaturalSpawner.SpawnState state, MobCategory category, ChunkPos pos, Operation<Boolean> original,
		@Local(argsOnly = true) ServerLevel level) {
		if (water(category) && ((level.getGameTime() + pos.x() + pos.z()) & 1L) != 0L) {
			return false;
		}
		return original.call(state, category, pos);
	}

	private static boolean water(MobCategory category) {
		return category == MobCategory.WATER_AMBIENT || category == MobCategory.WATER_CREATURE
			|| category == MobCategory.UNDERGROUND_WATER_CREATURE || category == MobCategory.AXOLOTLS;
	}
}
