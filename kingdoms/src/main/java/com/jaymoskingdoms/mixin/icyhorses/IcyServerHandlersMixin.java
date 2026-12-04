package com.jaymoskingdoms.mixin.icyhorses;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps Icy's server-side bond growth, gears, free-look, whistle/recall, radial orders, rear and roster
 * handlers quiet so Kingdoms' own Equestrian, Bonding and Herding systems own them (leaving cart opening intact).
 */
@Pseudo
@Mixin(targets = "icy.betterhorses.net.IcysBetterHorses", remap = false)
abstract class IcyServerHandlersMixin {
	@Inject(method = "growHorseBond(Lnet/minecraft/server/MinecraftServer;I)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noGrowBond(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleGearShift(Lnet/minecraft/server/level/ServerPlayer;III)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noGearShift(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleFreeLook(Lnet/minecraft/server/level/ServerPlayer;IZ)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noFreeLook(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleRear(Lnet/minecraft/server/level/ServerPlayer;I)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noRear(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleCallHorse(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noCall(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleRecall(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"), cancellable = true, require = 0)
	private void jaymoskingdoms$noRecall(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleRadialCommand(Lnet/minecraft/server/level/ServerPlayer;ILnet/minecraft/resources/ResourceKey;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noRadial3(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleRadialCommand(Lnet/minecraft/server/level/ServerPlayer;ILnet/minecraft/resources/ResourceKey;Ljava/lang/String;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noRadial4(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "handleManageAction(Lnet/minecraft/server/level/ServerPlayer;Ljava/util/UUID;Licy/betterhorses/net/HorseManageAction;)V",
		at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymoskingdoms$noManage(CallbackInfo ci) {
		ci.cancel();
	}
}
