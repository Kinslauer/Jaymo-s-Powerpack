package com.jaymoskingdoms.mixin;

import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A template piece's template name, so rooms marked in a building can be kept by its template ({@link com.jaymoskingdoms.RoomMarks}). */
@Mixin(TemplateStructurePiece.class)
public interface TemplateStructurePieceAccessor {
	@Accessor("templateName")
	String jaymoskingdoms$templateName();
}
