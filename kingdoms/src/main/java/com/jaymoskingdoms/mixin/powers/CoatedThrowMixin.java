package com.jaymoskingdoms.mixin.powers;

import com.jaymoskingdoms.fight.combat.Poisons;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Powers' throwing weapons: one thrown from a poison-coated stack takes one blow of the coat with it ({@link Poisons#thrown}). */
@Mixin(targets = "com.jaymospowers.armory.ThrowingWeaponItem")
abstract class CoatedThrowMixin {
	@Inject(method = "throwFrom", at = @At("HEAD"))
	private static void jaymoskingdoms$coat(ServerLevel level, Player player, ItemStack thrown, float speed, float charge, CallbackInfo ci) {
		Poisons.thrown(player, thrown);
	}
}
