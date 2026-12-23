package com.jaymoskitchen.pw.client.fishing.mixin;

import com.jaymoskitchen.pw.JaymosPowers;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game's fishing rod in a hand reads our {@code jaymoskitchen:held/fishing_rod} definition, a rod with no line painted
 * on it ({@code RodSwing} hangs one from its tip), whatever a resource pack does to the game's own definition.
 * In the inventory, on the ground, in a frame and on a shelf it stays as the packs draw it.
 */
@Mixin(ItemModelResolver.class)
abstract class HeldRodModelMixin {
	@ModifyExpressionValue(method = "appendItemLayers", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
	private Object jaymoskitchen$fish_heldRod(Object model, @Local(argsOnly = true) ItemDisplayContext context) {
		if (!(model instanceof Identifier id) || !id.getPath().equals("fishing_rod") || !id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
			return model;
		}
		return switch (context) {
			case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND ->
				JaymosPowers.id("held/fishing_rod");
			default -> model;
		};
	}
}
