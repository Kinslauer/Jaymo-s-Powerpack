package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.jaymospowers.power.nanite.form.FormRules;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Each form gets its own hitbox (block = 1x1x1, boat = flat and wide, squeeze = small). */
@Mixin(Avatar.class)
public abstract class AvatarMixin {
	@ModifyReturnValue(method = "getDefaultDimensions", at = @At("RETURN"))
	private EntityDimensions nanotech$formHitbox(final EntityDimensions original, final Pose pose) {
		if ((Object) this instanceof Player player) {
			return FormRules.dimensions(player, original);
		}
		return original;
	}
}
