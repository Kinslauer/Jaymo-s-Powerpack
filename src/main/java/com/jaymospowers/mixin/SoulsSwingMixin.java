package com.jaymospowers.mixin;

import com.jaymospowers.soulslike.SoulsArms;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A swing that strikes something with a Soulslike weapon looses its swing move ({@link SoulsArms#swung}); Better Combat's swings call this too. */
@Mixin(Player.class)
abstract class SoulsSwingMixin {
	@Inject(method = "attack", at = @At("RETURN"))
	private void jaymospowers$soulsSwung(Entity target, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player) {
			SoulsArms.swung(player);
		}
	}
}
