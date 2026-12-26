package com.jaymospowers.client.mixin;

import com.jaymospowers.client.fight.SwingAnim;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.IsUsingItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Shows a raised shield's blocking model when held up on the new fight core ({@link SwingAnim#shielding}). */
@Mixin(IsUsingItem.class)
abstract class ShieldUsingItemMixin {
	@ModifyReturnValue(method = "get", at = @At("RETURN"))
	private boolean jaymospowers$shieldBlockingModel(boolean original, ItemStack stack, @Nullable ClientLevel level,
		@Nullable LivingEntity entity, int seed, ItemDisplayContext context) {
		return original || entity != null && SwingAnim.shielding(entity, stack);
	}
}
