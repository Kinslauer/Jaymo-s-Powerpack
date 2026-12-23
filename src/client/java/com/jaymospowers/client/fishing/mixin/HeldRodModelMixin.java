package com.jaymospowers.client.fishing.mixin;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.fishing.HoldMyItems;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game's fishing rod in a hand reads our {@code jaymospowers:held/fishing_rod} definition, a rod with no line painted
 * on it ({@code RodSwing} hangs one from its tip), whatever a resource pack does to the game's own definition. While
 * Hold My Items draws your hands it keeps the game's, so Actually 3D Stuff's rod, line and all, shows ({@link HoldMyItems}).
 * In the inventory, on the ground, in a frame and on a shelf it stays as the packs draw it.
 */
@Mixin(ItemModelResolver.class)
abstract class HeldRodModelMixin {
	@ModifyExpressionValue(method = "appendItemLayers", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
	private Object jaymospowers$heldRod(Object model, @Local(argsOnly = true) ItemDisplayContext context) {
		if (!(model instanceof Identifier id) || !id.getPath().equals("fishing_rod") || !id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
			return model;
		}
		return switch (context) {
			case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> JaymosPowers.id("held/fishing_rod");
			case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> HoldMyItems.drawing() ? model : JaymosPowers.id("held/fishing_rod");
			default -> model;
		};
	}
}
