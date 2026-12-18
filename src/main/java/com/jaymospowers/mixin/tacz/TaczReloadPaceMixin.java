package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczReloadPace;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A hurried reload ({@link TaczReloadPace}): every tick TaCZ looks it over, its start is pulled back by the time saved. */
@Pseudo
@Mixin(targets = "com.tacz.guns.entity.shooter.LivingEntityReload", remap = false)
abstract class TaczReloadPaceMixin {
	@Shadow(remap = false)
	@Final
	private LivingEntity shooter;

	@Inject(method = "tickReloadState", at = @At("HEAD"), require = 0)
	private void jaymospowers$hurry(CallbackInfoReturnable<Object> cir) {
		TaczReloadPace.hurry(this, this.shooter);
	}
}
