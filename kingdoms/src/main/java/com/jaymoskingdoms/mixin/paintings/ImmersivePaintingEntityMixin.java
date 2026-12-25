package com.jaymoskingdoms.mixin.paintings;

import com.jaymoskingdoms.ImmersiveArt;
import net.conczin.immersive_paintings.entity.ImmersivePaintingEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Immersive Paintings' pictures on a wall (GPL-3.0-only, by Conczin) in our art trade ({@link ImmersiveArt}): taken down,
 * one comes down as itself (work, picture, frame and depth kept) and a realm's is a theft; a realm's own can't be
 * changed or knocked about; sneaking and using one lifts it ({@code PaintingTheft}) instead of opening his screen.
 */
@Mixin(ImmersivePaintingEntity.class)
public abstract class ImmersivePaintingEntityMixin {
	@Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$dropAsItself(ServerLevel level, @Nullable Entity breaker, CallbackInfo ci) {
		if (ImmersiveArt.dropped((HangingEntity)(Object)this, level, breaker)) {
			ci.cancel();
		}
	}

	@Inject(method = "canBeModifiedBy", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$notTheRealms(Player player, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && !ImmersiveArt.mayModify(player, (HangingEntity)(Object)this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "interact", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$sneakLifts(Player player, InteractionHand hand, Vec3 location, CallbackInfoReturnable<InteractionResult> cir) {
		if (player.isShiftKeyDown()) {
			cir.setReturnValue(InteractionResult.PASS);
		}
	}
}
