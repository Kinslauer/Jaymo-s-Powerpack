package com.jaymospowers.mixin;

import com.jaymospowers.soulslike.SoulsArms;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A Soulslike weapon swung at the air (the punch the client sends) looses its swing move too ({@link SoulsArms#swung}). */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class SoulsPunchMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "handlePunch", at = @At("HEAD"))
	private void jaymospowers$soulsPunched(ServerboundPunchPacket packet, CallbackInfo ci) {
		SoulsArms.swung(this.player);
	}
}
