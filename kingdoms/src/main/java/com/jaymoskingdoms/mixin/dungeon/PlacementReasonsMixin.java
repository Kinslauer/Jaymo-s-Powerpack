package com.jaymoskingdoms.mixin.dungeon;

import com.jaymoskingdoms.Lone;
import com.jaymoskingdoms.PlacementReasons;
import com.jaymoskingdoms.RegionalStyles;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A structure with a placement rule ({@link PlacementReasons}: farms, mines, stables, watchtowers, ruins) doesn't
 * generate where its reason doesn't hold, nor where thinning ({@link PlacementReasons#kept}) drops it. Checked before
 * the structure lays out its pieces, so a skipped one costs nothing more. One in {@link PlacementReasons#NEVER} never
 * generates (but where {@link RegionalStyles#allows} it), and one kept under land ({@link PlacementReasons#underLand}) not under the sea.
 */
@Mixin(Structure.class)
abstract class PlacementReasonsMixin {
	@Inject(method = "findValidGenerationPoint", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$placementReasons(Structure.GenerationContext context, CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir) {
		Structure self = (Structure)(Object)this;
		Holder<Structure> holder = context.registryAccess().lookupOrThrow(Registries.STRUCTURE).wrapAsHolder(self);
		PlacementReasons.Rule rule = PlacementReasons.rule(holder);
		if ((holder.is(PlacementReasons.NEVER) && !RegionalStyles.allows(holder, context))
			|| Lone.taken(self, context) || rule != null && !PlacementReasons.holds(rule, context) || !PlacementReasons.kept(holder, context)
			|| !PlacementReasons.underLand(holder, context)) {
			cir.setReturnValue(Optional.empty());
		}
	}
}
