package com.jaymospowers.mixin.holddroptothrow;

import com.jaymospowers.armory.Splats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hold Drop to Throw KKP (optional, shipped unchanged): a soft thing thrown with a held Q (a slimeball, an ink sac, a
 * bottle, soft food, clay, mud, magma cream) splats where it lands instead of dropping there or being handed over
 * ({@link Splats}; Andy, 2026-12-18: "thrown slime should splat"). Food thrown at an animal that eats it still feeds it.
 * Server side only (KKP's own hits are).
 */
@Pseudo
@Mixin(targets = "dev.kkp.holddrop.mc.ThrownThing", remap = false)
abstract class HoldDropSplatMixin {
	@Shadow
	private ItemStack carried;

	@Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$splatOn(EntityHitResult hit, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (!self.level().isClientSide() && self.isAlive() && this.carried != null
			&& Splats.onEntity(self, this.carried, hit.getEntity(), hit.getLocation())) {
			ci.cancel();
		}
	}

	@Inject(method = "onHitBlock", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymospowers$splatAt(BlockHitResult hit, CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		if (!self.level().isClientSide() && self.isAlive() && this.carried != null && Splats.onBlock(self, this.carried, hit)) {
			ci.cancel();
		}
	}
}
