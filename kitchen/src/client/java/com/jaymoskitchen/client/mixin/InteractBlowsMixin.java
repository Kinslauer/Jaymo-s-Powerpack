package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.interact.InteractKey;
import net.minecraft.client.Minecraft;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A blow landing between you and someone, as your client hears of it (the server's damage event): they're someone you're
 * fighting a while, so the interact key's gold outline leaves them be ({@link InteractKey#struck}). Covers blows the
 * attack key doesn't throw (combat mode's strings, a kick, a bash) and blows struck at you.
 */
@Mixin(LivingEntity.class)
abstract class InteractBlowsMixin {
	@Inject(method = "handleDamageEvent", at = @At("HEAD"))
	private void jaymoskitchen$blow(DamageSource source, CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		Entity by = source.getEntity();
		LivingEntity self = (LivingEntity) (Object) this;
		if (minecraft.player == null || by == null || by == self) {
			return;
		}
		if (self == minecraft.player) {
			InteractKey.struck(by.getId());
		} else if (by == minecraft.player) {
			InteractKey.struck(self.getId());
		}
	}
}
