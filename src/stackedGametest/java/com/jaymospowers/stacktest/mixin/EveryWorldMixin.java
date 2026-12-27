package com.jaymospowers.stacktest.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.WorldLoader;
import net.minecraft.world.level.dimension.LevelStem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A game test server leaves out the worlds data packs add; this one has them, as a real server does. */
@Mixin(GameTestServer.class)
abstract class EveryWorldMixin {
	@ModifyExpressionValue(method = "lambda$create$1", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/MappedRegistry;freeze()Lnet/minecraft/core/Registry;"))
	private static Registry<LevelStem> jaymospowers$everyWorld(Registry<LevelStem> none, @Local(argsOnly = true) WorldLoader.DataLoadContext context) {
		return context.datapackDimensions().lookupOrThrow(Registries.LEVEL_STEM);
	}
}
