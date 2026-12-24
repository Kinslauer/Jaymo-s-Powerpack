package com.jaymoskingdoms.testmixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.WorldLoader;
import net.minecraft.world.level.dimension.LevelStem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The game test server leaves out worlds that come from data packs. Ours are in it, so that tests can read them ({@code SolmereTests}). */
@Mixin(GameTestServer.class)
abstract class EveryWorldMixin {
	@ModifyArg(method = "lambda$create$1", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/levelgen/WorldDimensions;bake(Lnet/minecraft/core/Registry;)Lnet/minecraft/world/level/levelgen/WorldDimensions$Complete;"))
	private static Registry<LevelStem> jaymoskingdoms$ours(Registry<LevelStem> none, @Local(argsOnly = true) WorldLoader.DataLoadContext context) {
		return context.datapackDimensions().lookupOrThrow(Registries.LEVEL_STEM);
	}
}
