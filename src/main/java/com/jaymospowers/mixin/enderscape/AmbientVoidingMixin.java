package com.jaymospowers.mixin.enderscape;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enderscape (MIT; shipped unchanged, nothing of it copied) asks every entity, every server tick, how fast the place it
 * stands in voids it: an environment attribute lookup at its block (about 0.8% of the Deck's tick in the 2026-12 spark
 * profile). That attribute is 0 unless a biome sets it, and only Enderscape's void depths, void skies and void sky
 * islands do, which in this pack are only in the Beneath. So outside the Beneath (its own level, or its band of the
 * stacked Overworld with {@link #MARGIN} blocks to spare for the game's fuzzy biome lookup at the band's edges) the
 * answer is 0, the same as the lookup gives there. Skipped when Enderscape isn't there.
 */
@Pseudo
@Mixin(targets = "net.penumbra.enderscape.manager.VoidManager", remap = false)
abstract class AmbientVoidingMixin {
	private static final ResourceKey<Level> BENEATH = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("the_beneath"));
	/** Blocks past the Beneath band's top and bottom that still get the real lookup. */
	private static final int MARGIN = 16;

	@Inject(method = "getAmbientVoidingRate(Lnet/minecraft/world/entity/Entity;)F", at = @At("HEAD"), cancellable = true, require = 0)
	private static void jaymospowers$noneOutsideTheBeneath(Entity entity, CallbackInfoReturnable<Float> cir) {
		if (entity.level() instanceof ServerLevel && !Stacked.near(entity, BENEATH, MARGIN)) {
			cir.setReturnValue(0.0F);
		}
	}
}
