package com.jaymoskingdoms.mixin.fifth;

import com.jaymoskingdoms.monsters.WetCreepers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A thrown bottle of water soaks the creepers it splashes ({@link WetCreepers}). */
@Mixin(AbstractThrownPotion.class)
abstract class WaterSplashMixin {
	@Inject(method = "affectEntitiesAround", at = @At("HEAD"))
	private void jaymoskingdoms$soak(ServerLevel level, PotionContents contents, CallbackInfo ci) {
		if (contents.is(Potions.WATER)) {
			WetCreepers.splashed(level, ((AbstractThrownPotion) (Object) this).position(), AbstractThrownPotion.SPLASH_RANGE);
		}
	}
}
