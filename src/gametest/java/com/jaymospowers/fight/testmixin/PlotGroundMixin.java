package com.jaymospowers.fight.testmixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.block.entity.TestInstanceBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The ground a chunk past a test's plot is kept awake too. A plot lands anywhere in its chunk, and whoever steps over its edge into
 * a sleeping one stands frozen or can't be found: a test that passes or fails by where it was put. */
@Mixin(TestInstanceBlockEntity.class)
abstract class PlotGroundMixin {
	@ModifyExpressionValue(method = "forceLoadChunks", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/block/entity/TestInstanceBlockEntity;getStructureBoundingBox()Lnet/minecraft/world/level/levelgen/structure/BoundingBox;"))
	private BoundingBox jaymospowers$awake(BoundingBox plot) {
		return plot.inflatedBy(16, 0, 16);
	}
}
