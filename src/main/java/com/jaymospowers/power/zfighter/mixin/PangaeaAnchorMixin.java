package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.pangaea.PangaeaHeights;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** On the joined land a world's features find their heights where its ground was moved to ({@link PangaeaHeights}). */
@Mixin({VerticalAnchor.Absolute.class, VerticalAnchor.AboveBottom.class, VerticalAnchor.BelowTop.class, VerticalAnchor.RelativeToSeaLevel.class})
abstract class PangaeaAnchorMixin {
	@ModifyReturnValue(method = "resolveY", at = @At("RETURN"))
	private int jaymospowers$moved(int y) {
		return y + PangaeaHeights.moved();
	}
}
