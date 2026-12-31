package com.jaymoskingdoms.mixin.tweaks;

import com.jaymoskingdoms.world.animals.ShyDeer;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * (0.7.608, 0.7.633) Fewer deer, in whole herds, none in the Nether ({@link ShyDeer#mayGraze}, Naturalist's deer and Primal's breeds), and
 * every shy deer only out in the wild, away from people and their places and round no home they've been scared off
 * ({@link ShyDeer#wild}). Only deer spawning on their own (naturally or with a new chunk); spawn eggs, spawners and
 * commands are untouched.
 */
@Mixin(SpawnPlacements.class)
abstract class DeerSpawnMixin {
	@ModifyReturnValue(method = "checkSpawnRules", at = @At("RETURN"))
	private static boolean jaymoskingdoms$fewerDeer(boolean ok, EntityType<?> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (ok && reason == EntitySpawnReason.NATURAL && level instanceof net.minecraft.server.level.ServerLevel world
			&& !com.jaymoskingdoms.world.animals.WildCountry.canReturn(world, type, pos)) return false;
		if (!ok || reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION || !ShyDeer.shy(type)) {
			return ok;
		}
		return (!ShyDeer.herds(type) || ShyDeer.mayGraze(level, reason, pos)) && ShyDeer.wild(level, reason, pos);
	}
}
