package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktideUnder;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Under the water with Undertow, or in a bucket ({@link DarktideUnder}): a small box in every pose. Both sides read the synced state. */
@Mixin(Avatar.class)
abstract class DarktideUnderDimensionsMixin {
	@Inject(method = "getDefaultDimensions", at = @At("RETURN"), cancellable = true)
	private void jaymospowers$under(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
		if ((Object) this instanceof Player player) {
			EntityDimensions small = DarktideUnder.dimensions(player);
			if (small != null) {
				cir.setReturnValue(small);
			}
		}
	}
}
