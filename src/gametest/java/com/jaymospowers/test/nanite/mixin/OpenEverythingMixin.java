package com.jaymospowers.test.nanite.mixin;

import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Nanotech Body gave a new host every power at once; the pack opens them one by one with use. These tests film every
 * power, so a host made during them starts as the original's did: every power open, and switched on as its default.
 * (Only in the client tests' game: the server game tests check the pack's own opening.)
 */
@Mixin(value = NanoOpening.class, remap = false)
public abstract class OpenEverythingMixin {
	@ModifyReturnValue(method = "fresh", at = @At("RETURN"))
	private static NanoState jaymostest$openEverything(final NanoState original, final ServerPlayer player, final NanoState state) {
		player.setAttached(NanoOpening.OPENED, NanoFeatures.ALL | NanoOpening.ALWAYS);
		return original.withFeatures(NanoState.DEFAULT.features() | NanoOpening.ALWAYS);
	}
}
