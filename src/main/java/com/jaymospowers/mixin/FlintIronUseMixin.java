package com.jaymospowers.mixin;

import com.jaymospowers.ground.FlintAndIron;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Flint struck on iron clicks a block as flint and steel would ({@link FlintAndIron#strike}). */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class FlintIronUseMixin {
	@WrapOperation(method = "handleUseItemOn", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
	private InteractionResult jaymospowers$flintOnIron(ServerPlayerGameMode mode, ServerPlayer player, Level level, ItemStack stack,
		InteractionHand hand, BlockHitResult hit, Operation<InteractionResult> original) {
		return FlintAndIron.strike(player, hand, stack, held -> original.call(mode, player, level, held, hand, hit));
	}
}
