package com.jaymospowers.mixin.past;

import com.jaymospowers.past.PastDays;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What a chest or a machine holds has changed: how things stood is copied, once a day ({@link PastDays}). */
@Mixin(BlockEntity.class)
abstract class BlockEntityPastMixin {
	@Inject(method = "setChanged()V", at = @At("HEAD"))
	private void jaymospowers$keepPast(CallbackInfo ci) {
		PastDays.changing((BlockEntity) (Object) this);
	}
}
