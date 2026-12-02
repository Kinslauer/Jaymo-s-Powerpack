package com.jaymospowers.power.smoke.mixin;

import com.jaymospowers.power.smoke.SmokeFromFire;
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

/** A lit campfire under a roof slowly smokes the room ({@link SmokeFromFire}). */
@Mixin(CampfireBlockEntity.class)
abstract class SmokeFromCampfireMixin {
	@Inject(method = "cookTick", at = @At("HEAD"))
	private static void jaymospowers$roomSmoke(ServerLevel level, BlockPos pos, BlockState state, CampfireBlockEntity campfire,
		RecipeManager.CachedCheck<SingleRecipeInput, CampfireCookingRecipe> recipes, CallbackInfo ci) {
		SmokeFromFire.campfire(level, pos);
	}
}
