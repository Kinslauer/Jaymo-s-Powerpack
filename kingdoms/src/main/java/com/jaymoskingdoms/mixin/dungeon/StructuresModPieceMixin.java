package com.jaymoskingdoms.mixin.dungeon;

import com.jaymoskingdoms.StructuresModSites;
import com.mojang.datafixers.util.Either;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * GaraKrral's Structures pieces get Kingdoms' changes ({@link StructuresModSites}) added to their place settings, and
 * while one places, which template it is, so its saved creatures can be checked. The mod's own files stay as they are.
 */
@Mixin(SinglePoolElement.class)
abstract class StructuresModPieceMixin {
	@Shadow
	@Final
	protected Either<Identifier, StructureTemplate> template;

	@Inject(method = "place", at = @At("HEAD"))
	private void jaymoskingdoms$structuresModPlacing(CallbackInfoReturnable<Boolean> cir) {
		StructuresModSites.placing(this.template.left().orElse(null));
	}

	@Inject(method = "place", at = @At("RETURN"))
	private void jaymoskingdoms$structuresModPlaced(CallbackInfoReturnable<Boolean> cir) {
		StructuresModSites.placing(null);
	}

	@Inject(method = "getSettings", at = @At("RETURN"))
	private void jaymoskingdoms$structuresModChanges(CallbackInfoReturnable<StructurePlaceSettings> cir) {
		Identifier id = this.template.left().orElse(null);
		StructureProcessor changes = id == null ? null : StructuresModSites.changes(id);
		if (changes != null) {
			cir.getReturnValue().addProcessor(changes);
		}
	}
}
