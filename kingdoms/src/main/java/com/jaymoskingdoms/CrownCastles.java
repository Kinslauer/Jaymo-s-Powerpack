package com.jaymoskingdoms;

import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * The crown castles (Andy's grand castle pick w1, 2026-12-19: "The Kingdom whole town as a rare ready-made capital").
 * tiao04's castle town, cut whole ({@code TIAO04-CROWN-CASTLE-CREDITS.md}, made with their leave): a walled stone castle
 * with four round towers and a keep, its moat (water here, where the map ran it with lava), the court's long hall with
 * its twin troughs (fire in iron, water in gold), its chambers and bedrooms; south of it a great hall with a rose window and three spruce
 * houses. It stands rarely in plains, meadows and the temperate woods ({@code jaymoskingdoms:crown_castle}: one spread of
 * 80 chunks), never by a village.
 * <ul>
 * <li>Two pieces cut from one build, the castle and its town, laid side by side on one floor as they were cut
 * ({@link ReadySteadings.Site}'s {@code together}), the land filled solid under them ({@code underfill}).</li>
 * <li><b>A ready-made capital</b>: the first time a player comes near, a realm is founded there, its throne in the castle
 * ({@link Seats#buildings} takes the castle first; no castle raised beside it: {@link KingdomEvents#foundIn}), its
 * storehouse in the town; where a realm stands near already, it is that kingdom's fiefdom. All as the high citadels
 * ({@link HighCitadels}), which look for both.</li>
 * <li>Its working End and Nether gateways are cut out (the frames stay, empty and unlit), and its stone with silverfish in
 * it is plain stone.</li>
 * </ul>
 */
final class CrownCastles {
	static final HighCitadels.Kind KIND = new HighCitadels.Kind(JaymosKingdoms.id("crown_castle"), "crown_castle", "crown_castle", "crown:");

	private CrownCastles() {
	}

	/** A crown castle's start. */
	static boolean is(StructureStart start) {
		return KIND.is(start);
	}

	/** The castle piece of a crown castle's start (its seat), or null. */
	static @Nullable BoundingBox castle(StructureStart start) {
		for (StructurePiece piece : start.getPieces()) {
			if (piece instanceof ReadySteadings.Piece rp && rp.id().contains("crown_castle/castle")) {
				return piece.getBoundingBox();
			}
		}
		return null;
	}
}
