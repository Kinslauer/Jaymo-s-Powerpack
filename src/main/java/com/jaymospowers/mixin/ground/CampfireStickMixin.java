package com.jaymospowers.mixin.ground;

import com.jaymospowers.ground.Kindling;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A stick dropped onto a lit campfire, firepit or bonfire turns into a torch in time ({@link Kindling#lies}). */
@Mixin(CampfireBlock.class)
abstract class CampfireStickMixin {
	@Inject(method = "entityInside", at = @At("HEAD"))
	private void jaymospowers$stickLies(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier applier, boolean precise,
		CallbackInfo ci) {
		if (entity instanceof ItemEntity item && level instanceof ServerLevel server && state.getValue(CampfireBlock.LIT)) {
			Kindling.lies(server, item);
		}
	}
}
