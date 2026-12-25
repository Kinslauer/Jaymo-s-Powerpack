package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.ArrowRules;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * An arrow slipping through a nanite body (see ArrowRules): of what's in its way this tick, a player it slips through
 * isn't, so it never stops at them, even for a moment. It keeps its full speed through and out the other side. Both
 * sides do this (so it flies on smoothly on everyone's screen too); only the world's side pays for it.
 */
@Mixin(AbstractArrow.class)
public abstract class NaniteArrowThroughMixin {
	@ModifyReturnValue(method = "findHitEntities", at = @At("RETURN"))
	private Collection<EntityHitResult> nanotech$slipThrough(final Collection<EntityHitResult> original) {
		if (original.isEmpty()) {
			return original;
		}
		final AbstractArrow self = (AbstractArrow) (Object) this;
		List<EntityHitResult> left = null;
		for (EntityHitResult hit : original) {
			if (hit.getEntity() instanceof Player player && ArrowRules.passes(self, player, hit.getLocation())) {
				if (left == null) {
					left = new ArrayList<>(original);
				}
				left.remove(hit);
			}
		}
		return left == null ? original : left;
	}
}
