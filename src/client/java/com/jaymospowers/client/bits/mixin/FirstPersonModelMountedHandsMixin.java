package com.jaymospowers.client.bits.mixin;

import com.jaymospowers.fight.Swing;
import com.jaymospowers.gear.shield.NetheriteShield;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Your held item stays in view in first person while riding. First-person Model (optional, nothing of it copied) draws the item
 * on your own body's hand, which sits out of the view once you're in a saddle, boat or cart, and unless the setting says
 * otherwise doesn't draw vanilla's hand and item over it. While you are a passenger holding something, it answers that vanilla's
 * hands should show.
 * <p>
 * And with the vanilla shield or a tower shield in either hand (Andy, 2026-12-23: "blocking with a vanilla shield also still
 * obscures the view, please return it and other tower shields to vanilla ... visual"; his pick s2, vanilla in first person
 * only): the vanilla hands draw it, at the corner and in vanilla's block pose, and the body's arms hide in first person. The
 * body keeps its weapon-and-shield guard for everyone else.
 * <p>
 * And while you hold a lens or the like up to your eye: the body holds it right before the camera, where it filled half the
 * view and hid whatever it was turned on. Everyone else still sees it at your eye.
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.firstperson.LogicHandler", remap = false)
abstract class FirstPersonModelMountedHandsMixin {
	@ModifyReturnValue(method = "showVanillaHands(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"), remap = false, require = 0)
	private boolean jaymospowers$mounted(boolean original, ItemStack main, ItemStack off) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (com.jaymospowers.client.armory.GunOnBack.shown()) {
			return false; // (the body's own arms hold it)
		}
		return original || player != null && player.isPassenger() && (!main.isEmpty() || !off.isEmpty())
			|| vanillaHands(main, off);
	}

	@ModifyReturnValue(method = "hideArmsAndItems(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
		at = @At("RETURN"), remap = false, require = 0)
	private boolean jaymospowers$shieldHidesBodyArms(boolean original, LivingEntity entity, ItemStack main, ItemStack off) {
		return !com.jaymospowers.client.armory.GunOnBack.shown() && (original || vanillaHands(main, off));
	}

	/** Vanilla and tower shields keep vanilla's first-person look; bucklers and round shields use the posed body. */
	private static boolean vanillaHands(ItemStack main, ItemStack off) {
		if (toEye()) {
			return true;
		}
		if (com.jaymospowers.fight.FightModules.shieldsOn()) {
			return com.jaymospowers.fight.Shields.vanillaLook(main) || com.jaymospowers.fight.Shields.vanillaLook(off);
		}
		return NetheriteShield.isShield(main) && !Swing.fights(main) || NetheriteShield.isShield(off) && !Swing.fights(off);
	}

	private static boolean toEye() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && player.isUsingItem() && player.getUseItem().getUseAnimation() == ItemUseAnimation.SPYGLASS;
	}
}
