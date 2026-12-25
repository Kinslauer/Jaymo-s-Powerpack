package com.jaymospowers.mixin;

import com.jaymospowers.gear.Greatsword;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A dropped greatsword isn't swept up by walking over it: it's picked up on purpose ({@link Greatsword#pickable}). */
@Mixin(ItemEntity.class)
abstract class GreatswordPickupMixin {
	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$onPurpose(Player player, CallbackInfo ci) {
		if (!Greatsword.pickable((ItemEntity) (Object) this, player)) {
			ci.cancel();
		}
	}
}
