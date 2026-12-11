package com.jaymospowers.client.mixin;

import com.jaymospowers.JaymosPowers;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Set;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game's spears are drawn in hand with their long in-hand model ({@code minecraft:item/<x>_spear_in_hand}), as the
 * game's own item definitions do, whatever a resource pack does to those definitions.
 * <p>
 * KSPACK (switched on by {@code PackResourcePacks} for Tiered Shields' textures) replaces the item definitions of all
 * seven spears with its trim models, and an untrimmed spear falls back to the flat inventory icon in every view. In hand
 * that was a short icon sprite with its point the other way, so {@code SpearCouch} (worked out for the in-hand model)
 * laid it point-backwards in first person, and it was icon-sized in third person (Andy's clips, 2026-12-07: "the spear is
 * still broken"). Here a spear held, worn or shown on its own reads its model from our {@code jaymospowers:held/<x>_spear}
 * definition instead, which no pack replaces by accident; in the inventory, on the ground, in a frame and on a shelf it
 * keeps whatever the packs draw (KSPACK's trims included). Only the game's default model id is swapped, so an item given
 * its own {@code item_model} is left alone.
 * <p>
 * The hand-swap animation (how far the spear dips when it is drawn) also reads our definition, so it keeps the game's
 * long-spear scale rather than KSPACK's.
 */
@Mixin(ItemModelResolver.class)
abstract class SpearHeldModelMixin {
	private static final Set<String> SPEARS = Set.of("wooden_spear", "stone_spear", "copper_spear", "iron_spear", "golden_spear",
		"diamond_spear", "netherite_spear");

	@ModifyExpressionValue(method = "appendItemLayers", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
	private Object jaymospowers$heldSpear(Object model, @Local(argsOnly = true) ItemDisplayContext context) {
		if (!(model instanceof Identifier id) || !id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) || !SPEARS.contains(id.getPath())) {
			return model;
		}
		return switch (context) {
			case GUI, GROUND, FIXED, ON_SHELF -> model;
			default -> JaymosPowers.id("held/" + id.getPath());
		};
	}

	@ModifyExpressionValue(method = {"shouldPlaySwapAnimation", "swapAnimationScale"}, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
	private Object jaymospowers$heldSpearSwap(Object model) {
		if (!(model instanceof Identifier id) || !id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) || !SPEARS.contains(id.getPath())) {
			return model;
		}
		return JaymosPowers.id("held/" + id.getPath());
	}
}
