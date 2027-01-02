package com.jaymospowers.client.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideWater;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Seen from inside the Maelstrom's dome, the world's seen through water. */
@Mixin(Camera.class)
abstract class DarktideWaterCameraMixin {
	@Shadow
	private Level level;
	@Shadow
	private Vec3 position;

	@ModifyReturnValue(method = "getFluidInCamera", at = @At("RETURN"))
	private FogType jaymospowers$dome(FogType fog) {
		return fog == FogType.NONE && this.level != null && DarktideWater.in(this.level, this.position) ? FogType.WATER : fog;
	}
}
