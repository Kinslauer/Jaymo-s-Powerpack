package com.jaymospowers.mixin.tacz;

import com.jaymospowers.armory.TaczLead;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** An old gun's bullet goes into the world as a real lead ball ({@link TaczLead}). */
@Pseudo
@Mixin(targets = "com.tacz.guns.item.ModernKineticGunScriptAPI")
abstract class TaczLeadShotMixin {
	@ModifyArg(method = "lambda$shootOnce$0", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"), require = 0)
	private Entity jaymospowers$lead(Entity bullet) {
		return TaczLead.of(bullet);
	}
}
