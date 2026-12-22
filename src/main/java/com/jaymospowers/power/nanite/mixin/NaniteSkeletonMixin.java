package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.jaymospowers.power.nanite.gadget.Gadgets;
import com.jaymospowers.power.nanite.gadget.NaniteArrow;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A nanite skeleton shoots Nanite Arrows (every other arrow or so): they hit like a Naniteball (see mob.NaniteMobTricks). */
@Mixin(AbstractSkeleton.class)
public abstract class NaniteSkeletonMixin {
	@ModifyReturnValue(method = "getArrow", at = @At("RETURN"))
	private AbstractArrow nanotech$naniteArrow(final AbstractArrow arrow, @Local(argsOnly = true) final float velocity,
		@Local(argsOnly = true, ordinal = 1) final ItemStack weapon) {
		final AbstractSkeleton self = (AbstractSkeleton) (Object) this;
		if (!NaniteMobs.is(self) || self.getRandom().nextFloat() >= com.jaymospowers.power.nanite.mob.NaniteMobTricks.NANITE_ARROW_CHANCE) {
			return arrow;
		}
		final NaniteArrow nanite = new NaniteArrow(self.level(), self, new ItemStack(Gadgets.NANITE_ARROW), weapon);
		nanite.setBaseDamageFromMob(velocity);
		nanite.pickup = AbstractArrow.Pickup.DISALLOWED;
		return nanite;
	}
}
