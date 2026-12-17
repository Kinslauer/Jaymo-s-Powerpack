package com.jaymospowers.mixin;

import com.jaymospowers.soulslike.Soulslike;
import com.jaymospowers.soulslike.SoulsLevel;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A Soulslike weapon smithed with a Starforge Shard comes out one upgrade level higher ({@link SoulsLevel}); at the top
 * level nothing comes out. (Slots: 0 template, 1 base, 2 addition, 3 result.)
 */
@Mixin(SmithingMenu.class)
abstract class SoulsSmithingMixin {
	@Inject(method = "createResult", at = @At("TAIL"))
	private void jaymospowers$soulsUpgrade(CallbackInfo ci) {
		SmithingMenu menu = (SmithingMenu) (Object) this;
		ItemStack base = menu.getSlot(1).getItem();
		ItemStack result = menu.getSlot(3).getItem();
		if (result.isEmpty() || !menu.getSlot(2).getItem().is(Soulslike.STARFORGE_SHARD) || !ItemStack.isSameItem(base, result)
			|| !SoulsLevel.upgradable(result)) {
			return;
		}
		menu.getSlot(3).set(SoulsLevel.upgraded(result));
	}
}
