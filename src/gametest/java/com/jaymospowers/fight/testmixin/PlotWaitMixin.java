package com.jaymospowers.fight.testmixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A test starts once the ground round its plot is awake as well ({@link PlotGroundMixin}), not only the plot's own. */
@Mixin(GameTestInfo.class)
abstract class PlotWaitMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/block/entity/TestInstanceBlockEntity;getStructureBoundingBox()Lnet/minecraft/world/level/levelgen/structure/BoundingBox;"))
	private BoundingBox jaymospowers$waits(BoundingBox plot) {
		return plot.inflatedBy(16, 0, 16);
	}
}
