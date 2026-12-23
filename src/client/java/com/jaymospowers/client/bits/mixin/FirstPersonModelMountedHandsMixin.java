package com.jaymospowers.client.bits.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Your held item stays in view in first person while riding. First-person Model (optional, nothing of it copied) draws the item
 * on your own body's hand, which sits out of the view once you're in a saddle, boat or cart, and unless the setting says
 * otherwise doesn't draw vanilla's hand and item over it. While you are a passenger holding something, it answers that vanilla's
 * hands should show.
 * <p>
 * The same with a spear in either hand, which is held couched in the first-person hand ({@code SpearCouch}). For a spear
 * it also answers that the body's arms and their items should hide: the vanilla-hands answer alone only adds the
 * first-person hand, so the body's arm went on holding its own third-person spear in view beside the couched one (two
 * spears at once in Andy's clips). Items on First-person Model's own vanilla-hands list get both answers; this gives a
 * spear the same.
 * <p>
 * And with the vanilla shield or a tower shield in either hand (Andy, 2026-12-23: "blocking with a vanilla shield also still
 * obscures the view, please return it and other tower shields to vanilla ... visual"; his pick s2, vanilla in first person
 * only): the vanilla hands draw it, at the corner and in vanilla's block pose, and the body's arms hide in first person. The
 * body keeps its weapon-and-shield guard for everyone else.
 */
@Pseudo
@Mixin(targets = "dev.tr7zw.firstperson.LogicHandler", remap = false)
abstract class FirstPersonModelMountedHandsMixin {
	@ModifyReturnValue(method = "showVanillaHands(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"), remap = false, require = 0)
	private boolean jaymospowers$mounted(boolean original, ItemStack main, ItemStack off) {
		LocalPlayer player = Minecraft.getInstance().player;
		return original || player != null && player.isPassenger() && (!main.isEmpty() || !off.isEmpty())
			|| com.jaymospowers.client.combat.SpearCouch.spear(main) || com.jaymospowers.client.combat.SpearCouch.spear(off)
			|| vanillaHands(main, off);
	}

	@ModifyReturnValue(method = "hideArmsAndItems(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
		at = @At("RETURN"), remap = false, require = 0)
	private boolean jaymospowers$spearHidesBodyArms(boolean original, LivingEntity entity, ItemStack main, ItemStack off) {
		return original || com.jaymospowers.client.combat.SpearCouch.spear(main) || com.jaymospowers.client.combat.SpearCouch.spear(off)
			|| vanillaHands(main, off);
	}

	private static boolean vanillaHands(ItemStack main, ItemStack off) {
		// (and while your blow is drawn across the view by the hands pass: client.combat.SwingArcClient)
		return com.jaymospowers.combat.ShieldCraft.vanillaHeld(main) || com.jaymospowers.combat.ShieldCraft.vanillaHeld(off)
			|| com.jaymospowers.client.combat.SwingArcClient.active(Minecraft.getInstance().player);
	}
}
