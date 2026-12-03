package com.jaymospowers.client.power.zfighter.mixin;

import com.jaymospowers.client.power.zfighter.sky.SpaceFlightClient;
import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * No loading screen for a crossing between worlds that the server said was seamless ({@code SpaceFlight.Seamless}: deep space,
 * the far worlds, a pod coming down). The new world's load is still tracked as ever; only the screen over it is left out, so
 * the game keeps playing while its chunks come in (they were made ready before the crossing).
 */
@Mixin(ClientPacketListener.class)
abstract class ZFighterSeamlessMixin {
	@WrapWithCondition(method = "startWaitingForNewLevel", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V"))
	private boolean jaymospowers$seamless(Minecraft minecraft, Screen screen) {
		return !SpaceFlightClient.takeSeamless();
	}
}
