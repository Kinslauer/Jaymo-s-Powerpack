package com.jaymoskingdoms.mixin.ihg;

import com.jaymoskingdoms.HairLooks;
import de.immersivehairgrowth.data.HairState;
import de.immersivehairgrowth.item.HairTools;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * What Immersive Hair Growth's editor lets you change is ours to say, not the tools you carry: everything in the creator,
 * a tailor's cutting, tying and combing in their chair ({@link HairLooks#screenPerms}, set as our screens open).
 */
@Mixin(HairTools.class)
abstract class IhgToolsMixin {
	@Inject(method = "perms", at = @At("HEAD"), cancellable = true)
	private static void jaymoskingdoms$ours(Player player, boolean unlockAll, CallbackInfoReturnable<HairState.Perms> cir) {
		HairState.Perms ours = HairLooks.screenPerms;
		if (ours != null) {
			cir.setReturnValue(ours);
		}
	}
}
