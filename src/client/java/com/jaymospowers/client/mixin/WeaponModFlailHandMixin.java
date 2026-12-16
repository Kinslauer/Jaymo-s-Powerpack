package com.jaymospowers.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.16.11) A flail in a player's hand is drawn as Balkon's bare handle (its "thrown" model): the chain and ball hanging
 * off it are LashRenderer's, physical, so they swing from the handle instead of being painted on. Icons keep the ball. An NPC's
 * flail is drawn bare only mid-blow (NpcFlail), when LashRenderer draws its whirl and slam.
 */
@Mixin(targets = "ckathode.weaponmod.item.WMItemProperties$FlailThrown")
abstract class WeaponModFlailHandMixin {
	@Inject(method = "get", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$bareHandle(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext context,
		CallbackInfoReturnable<Boolean> cir) {
		// ((Andy 2026-12-16, w11) and an NPC's while it whirls and brings it down: NpcFlail, drawn by LashRenderer)
		boolean npc = entity != null && !(entity instanceof Player) && com.jaymospowers.armory.NpcFlail.shown(entity, entity.level().getGameTime()) != null;
		if ((entity instanceof Player || npc) && (context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
			|| context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)) {
			cir.setReturnValue(true);
		}
	}
}
