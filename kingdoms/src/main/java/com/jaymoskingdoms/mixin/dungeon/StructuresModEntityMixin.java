package com.jaymoskingdoms.mixin.dungeon;

import com.jaymoskingdoms.StructuresModSites;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A creature saved in a GaraKrral's Structures template that {@link StructuresModSites#keeps} leaves out isn't made. */
@Mixin(StructureTemplate.class)
abstract class StructuresModEntityMixin {
	@Inject(method = "createEntityIgnoreException", at = @At("RETURN"), cancellable = true)
	private static void jaymoskingdoms$structuresModCreatures(CallbackInfoReturnable<Optional<Entity>> cir) {
		Optional<Entity> made = cir.getReturnValue();
		if (made.isPresent() && !StructuresModSites.keeps(made.get())) {
			cir.setReturnValue(Optional.empty());
		}
	}
}
