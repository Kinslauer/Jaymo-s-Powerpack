package com.jaymospowers.power.nanite.camp;

import com.jaymospowers.power.nanite.NaniteBody;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/** The abandoned nanite camps' structure and its one piece. */
public final class NaniteCamps {
	public static final StructureType<NaniteCampStructure> TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_camp"), () -> NaniteCampStructure.CODEC);
	public static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_camp"), (StructurePieceType.ContextlessType) NaniteCampPiece::new);

	private NaniteCamps() {
	}

	public static void init() {
		FieldNotes.init();
	}
}
