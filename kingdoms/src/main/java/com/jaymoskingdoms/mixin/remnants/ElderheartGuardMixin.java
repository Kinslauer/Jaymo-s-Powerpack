package com.jaymoskingdoms.mixin.remnants;

import com.jaymoskingdoms.remnants.AncientRemnantsCompat;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy: a monolith's Giant guards its Elderheart. Ancient Remnants' Elderheart blesses the nearest player every five
 * seconds; while the Giant of the monolith it floats in hasn't fallen ({@link AncientRemnantsCompat#guarded}), it finds
 * nobody, and the player is told why. Its monuments' Elderhearts bless as ever. Skipped without Ancient Remnants.
 */
@Pseudo
@Mixin(targets = "dev.obscuria.remnants.common.entity.Elderheart", remap = false)
abstract class ElderheartGuardMixin {
	@WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;getNearestPlayer(Lnet/minecraft/world/entity/Entity;D)Lnet/minecraft/world/entity/player/Player;"))
	private Player jaymoskingdoms$guardedByGiant(Level level, Entity heart, double range, Operation<Player> original) {
		Player player = original.call(level, heart, range);
		if (player instanceof ServerPlayer near && level instanceof ServerLevel server && AncientRemnantsCompat.guarded(server, heart)) {
			near.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.monolith.giant_guards").withStyle(ChatFormatting.GRAY));
			return null;
		}
		return player;
	}
}
