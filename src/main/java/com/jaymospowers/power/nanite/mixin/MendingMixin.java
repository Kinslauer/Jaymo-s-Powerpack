package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.server.InsideServer;
import com.jaymospowers.power.nanite.server.SuitEnchanting;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Mending on the suit's hands: experience you pick up mends the tools and swords your hand copies first (see
 * SuitEnchanting.mend), then what's inside your nanites with Mending of its own, then tops up your energy (mendEnergy); what's left goes on as usual (to Mending on what you hold and wear, then to you).
 */
@Mixin(ExperienceOrb.class)
public abstract class MendingMixin {
	@ModifyVariable(method = "repairPlayerItems", at = @At("HEAD"), argsOnly = true)
	private int nanotech$mendBorrowed(final int amount, @Local(argsOnly = true) final ServerPlayer player) {
		return SuitEnchanting.mendEnergy(player, InsideServer.mendWithExperience(player, SuitEnchanting.mend(player, amount)));
	}
}
