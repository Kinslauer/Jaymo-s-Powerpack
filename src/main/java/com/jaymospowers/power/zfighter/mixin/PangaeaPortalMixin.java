package com.jaymospowers.power.zfighter.mixin;

import com.jaymospowers.power.zfighter.pangaea.PangaeaRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Once the lands have joined there's no Nether below to go to, so a portal in the Overworld leads nowhere; one still down there leads back. */
@Mixin(NetherPortalBlock.class)
abstract class PangaeaPortalMixin {
	@Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$nowhere(ServerLevel level, Entity entity, BlockPos pos, CallbackInfoReturnable<TeleportTransition> cir) {
		if (PangaeaRules.closed(level, pos)) {
			cir.setReturnValue(null);
		}
	}
}
