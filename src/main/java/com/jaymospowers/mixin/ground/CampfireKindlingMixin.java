package com.jaymospowers.mixin.ground;

import com.jaymospowers.ground.Kindling;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A fire that burns has burnt its kindling, however it was lit ({@link Kindling}). */
@Mixin(CampfireBlockEntity.class)
abstract class CampfireKindlingMixin {
	@Inject(method = "cookTick", at = @At("HEAD"))
	private static void jaymospowers$kindlingBurns(ServerLevel level, BlockPos pos, BlockState state, CampfireBlockEntity campfire,
		RecipeManager.CachedCheck<SingleRecipeInput, CampfireCookingRecipe> recipes, CallbackInfo ci) {
		Kindling.burns(campfire);
	}
}
