package com.jaymoskingdoms.client.mixin.aircraft;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy's pick (2026-12-23): Immersive Aircraft's keys checked against the pack's, and whatever clashes moved. Its own
 * defaults sat on keys the pack already uses: R (powers' first ability, a dragon's breath), B (powers' fourth ability),
 * ` (combat mode, the backpack) and Left Alt (the dodge), which work for nearly everyone. They start on keys that only
 * some powers, gifts or classes use instead (the web power, a werewolf's or night gift's, a class's imbuing, a rig):
 * leaving the aircraft on U, the boost on N, mouse steering on P and looking around on J. A key bound in Controls keeps
 * its binding; a clash that's left is offered in the key clash window, which counts its keys only while you're aboard
 * one of its aircraft ({@code client/KeyLive}).
 */
@Mixin(targets = "immersive_aircraft.client.KeyBindings")
abstract class AircraftKeysMixin {
	@WrapOperation(method = "<clinit>", at = @At(value = "INVOKE",
		target = "Limmersive_aircraft/client/KeyBindings;newKey(Ljava/lang/String;I)Lnet/minecraft/client/KeyMapping;"))
	private static KeyMapping jaymoskingdoms$moveDefault(String name, int code, Operation<KeyMapping> original) {
		return original.call(name, switch (name) {
			case "dismount" -> InputConstants.KEY_U;
			case "boost" -> InputConstants.KEY_N;
			case "mouse_control" -> InputConstants.KEY_P;
			case "free_look" -> InputConstants.KEY_J;
			default -> code;
		});
	}
}
