package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.client.power.nanite.look.MimicLook;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Mimic: a player who has copied someone's skin is drawn with it (see MimicLook). The player list keeps the true one. */
@Mixin(AbstractClientPlayer.class)
public abstract class MimicSkinMixin {
	@ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
	private PlayerSkin nanotech$mimic(final PlayerSkin original) {
		return MimicLook.skin((AbstractClientPlayer) (Object) this, original);
	}
}
