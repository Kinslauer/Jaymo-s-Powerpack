package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Primal's four deer, each its own animal here (Andy: "they should be indentifiable as different breeds in game"): its own
 * name, spawn egg, coat, size, voice and land (biome tag {@code has_<breed>}).
 */
public enum DeerBreed {
	/** The spotted fallow deer of birch woods, flower forests, meadows and cherry groves. */
	FALLOW("fallow_deer", "fallow", 0.92F, 1.08F, true),
	/** The white-tailed deer of the wooded badlands. */
	WHITETAIL("whitetail_deer", "whitetail", 1.0F, 1.0F, true),
	/** The heavy forest reindeer of the snowy woods (Cube Animals' own reindeer keeps the plain name). */
	REINDEER("forest_reindeer", "reindeer", 1.15F, 0.84F, true),
	/** The little musk deer of the old pine woods and the windswept hills: tusks and no antlers. */
	MUSK("musk_deer", "musk", 0.72F, 1.3F, false);

	/** Its id, and its name in Primal's files. */
	public final String id, coat;
	/** Its size beside Primal's deer, and its voice's pitch. */
	public final float size, voice;
	public final boolean antlered;
	public final TagKey<Biome> lands;

	DeerBreed(String id, String coat, float size, float voice, boolean antlered) {
		this.id = id;
		this.coat = coat;
		this.size = size;
		this.voice = voice;
		this.antlered = antlered;
		this.lands = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_" + id));
	}

	/** The item and block its shed antler is ({@code fallow_antler}). */
	public String antler() {
		return this.coat + "_antler";
	}
}
