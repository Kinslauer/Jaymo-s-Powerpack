package com.jaymospowers.power.darktide.mixin;

import com.jaymospowers.power.darktide.DarktidePower;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A risen shadow (or a hollow) never turns into another creature: no drowning into a drowned, no lightning-struck pig, no
 * piglin zombifying in the Overworld, no frozen skeleton, no villager struck into a witch. Every conversion runs through
 * this overload (the other one calls it), and each caller already copes with getting nothing back.
 */
@Mixin(Mob.class)
abstract class DarktideKeepShapeMixin {
	@Inject(method = "convertTo(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/entity/ConversionParams;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/world/entity/ConversionParams$AfterConversion;)Lnet/minecraft/world/entity/Mob;",
		at = @At("HEAD"), cancellable = true)
	private <T extends Mob> void jaymospowers$risenKeepShape(EntityType<T> type, ConversionParams params, EntitySpawnReason reason,
			ConversionParams.AfterConversion<T> after, CallbackInfoReturnable<T> cir) {
		Mob self = (Mob) (Object) this;
		if (!self.level().isClientSide() && DarktidePower.keepsShape(self)) {
			cir.setReturnValue(null);
		}
	}
}
