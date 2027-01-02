package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideWater;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Whoever's in the Maelstrom's dome is in water, as deep as its skin is over their feet ({@link DarktideWater}). */
@Mixin(EntityFluidInteraction.class)
abstract class DarktideWaterFluidMixin {
	@Unique
	private double jaymospowers$deep;
	@Unique
	private boolean jaymospowers$eyes;

	@Inject(method = "update", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$dome(Entity entity, boolean still, CallbackInfoReturnable<Boolean> cir) {
		double deep = DarktideWater.depth(entity.level(), entity.getX(), entity.getBoundingBox().minY, entity.getZ());
		if (deep > 0.0 && !entity.isSpectator() && entity.getFluidInteractionBox() != null) {
			this.jaymospowers$deep = Math.min(deep, entity.getBbHeight() + 0.5);
			this.jaymospowers$eyes = DarktideWater.under(entity);
			cir.setReturnValue(true);
		} else {
			this.jaymospowers$deep = 0.0;
			this.jaymospowers$eyes = false;
		}
	}

	@ModifyReturnValue(method = "getFluidHeight", at = @At("RETURN"))
	private double jaymospowers$domeHeight(double height, TagKey<Fluid> tag) {
		return this.jaymospowers$deep > height && Fluids.WATER.is(tag) ? this.jaymospowers$deep : height;
	}

	@ModifyReturnValue(method = "isInFluid", at = @At("RETURN"))
	private boolean jaymospowers$domeIn(boolean in, TagKey<Fluid> tag) {
		return in || this.jaymospowers$deep > 0.0 && Fluids.WATER.is(tag);
	}

	@ModifyReturnValue(method = "isEyeInFluid", at = @At("RETURN"))
	private boolean jaymospowers$domeEyes(boolean in, TagKey<Fluid> tag) {
		return in || this.jaymospowers$eyes && Fluids.WATER.is(tag);
	}
}
