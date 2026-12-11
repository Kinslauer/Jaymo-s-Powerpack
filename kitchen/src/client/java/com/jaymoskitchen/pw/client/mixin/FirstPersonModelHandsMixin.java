package com.jaymoskitchen.pw.client.mixin;

import com.jaymoskitchen.pw.client.combat.SpearCouch;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * First-person Model's hands, as Reason has them (Powers' FirstPersonModelMountedHandsMixin). Riding with something in
 * hand, the body's hand sits out of view, so vanilla's hand and item show instead. A spear is held couched in the
 * first-person hand ({@link SpearCouch}), so the body's arms and their items hide while one is held, or the body went on
 * holding its own spear in view beside the couched one. In combat mode the first-person hands show too, with Kitchen's
 * swings on them ({@link com.jaymoskitchen.pw.client.FirstPersonHands}). Applies only if First-person Model is there.
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.firstperson.LogicHandler", remap = false)
abstract class FirstPersonModelHandsMixin {
	@ModifyReturnValue(method = "showVanillaHands(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"), remap = false, require = 0)
	private boolean jaymoskitchen$mounted(boolean original, ItemStack main, ItemStack off) {
		LocalPlayer player = Minecraft.getInstance().player;
		return original || player != null && player.isPassenger() && (!main.isEmpty() || !off.isEmpty()) || SpearCouch.spear(main)
			|| SpearCouch.spear(off) || player != null && com.jaymoskitchen.pw.client.FirstPersonHands.vanilla(player);
	}

	@ModifyReturnValue(method = "hideArmsAndItems(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
		at = @At("RETURN"), remap = false, require = 0)
	private boolean jaymoskitchen$spearHidesBodyArms(boolean original, LivingEntity entity, ItemStack main, ItemStack off) {
		return original || SpearCouch.spear(main) || SpearCouch.spear(off)
			|| entity == Minecraft.getInstance().player && com.jaymoskitchen.pw.client.FirstPersonHands.vanilla((LocalPlayer) entity);
	}
}
