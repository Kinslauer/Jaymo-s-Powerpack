package com.jaymoskingdoms.mixin.sailing;

import com.jaymoskingdoms.nethermaw.NethermawEntity;
import com.jaymoskingdoms.nethermaw.NethermawSegmentEntity;
import com.jaymoskingdoms.sailing.Ships;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.7.7) A player walking a ship's deck: their own game carries them with it, and the server's copy of the ship lies a
 * little apart from theirs, so the server takes their word for where they are aboard (no "moved wrongly"), and a deck in
 * open water isn't floating in the air (no flying kick). The same for a Nethermaw's back ({@code NethermawEntity}, whose
 * riders count as on the ground for a while after), and its pieces are left out of the server's check of a step, as in the
 * original mod, so a rider is never told they moved wrongly into the back they stand on.
 */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ShipMovementCheckMixin {
	@WrapOperation(method = "handlePlayerPositionChange", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isInPostImpulseGraceTime()Z"))
	private boolean jaymoskingdoms$aboard(ServerPlayer player, Operation<Boolean> original) {
		return original.call(player) || Ships.aboard(player) != null || NethermawEntity.wasRidingRecently(player);
	}

	@Inject(method = "noBlocksAround", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$deckBelow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (Ships.aboard(entity) != null || NethermawEntity.wasRidingRecently(entity)) {
			cir.setReturnValue(false);
		}
	}

	/**
	 * Someone on a star ship's deck stands where their own game says they do aboard her ({@code StarShips}), however fast she
	 * goes: only which way they look is taken from the game's own word of their place in the world, a moment old already.
	 */
	@Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$onStarDeck(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
		if (player.level().getServer().isSameThread() && !player.isPassenger() && com.jaymoskingdoms.sailing.StarShips.held(player) != null) {
			player.setYRot(packet.getYRot(player.getYRot()) % 360.0F);
			player.setXRot(net.minecraft.util.Mth.clamp(packet.getXRot(player.getXRot()), -90.0F, 90.0F));
			player.setOnGround(packet.isOnGround());
			player.resetFallDistance();
			ci.cancel();
		}
	}

	@Inject(method = "handleMovePlayer", at = @At("HEAD"))
	private void jaymoskingdoms$mawStepBegins(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		if (((ServerGamePacketListenerImpl) (Object) this).player.level().getServer().isSameThread()) {
			NethermawSegmentEntity.setValidatingPlayerMove(true);
		}
	}

	@Inject(method = "handleMovePlayer", at = @At("RETURN"))
	private void jaymoskingdoms$mawStepEnds(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		NethermawSegmentEntity.setValidatingPlayerMove(false);
	}
}
