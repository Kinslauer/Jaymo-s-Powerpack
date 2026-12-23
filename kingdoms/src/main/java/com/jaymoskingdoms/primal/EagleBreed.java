package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.biome.Biome;

/**
 * The two of Primal's eagles that come as kinds of their own (Andy, 2026-12-23: "Bring in just those two"): the harpy eagle
 * of the jungles and the Philippine eagle of the bamboo jungle.
 */
public enum EagleBreed implements StringRepresentable {
	HARPY("harpy", 0.85F),
	PHILIPPINE("philippine", 1.0F);

	/** The coat's name, and the breed's in block states. */
	public final String coat;
	/** Its entity's id. */
	public final String id;
	/** How high it calls. */
	final float voice;
	/** The lands it nests in. */
	final TagKey<Biome> home;

	EagleBreed(String coat, float voice) {
		this.coat = coat;
		this.id = coat + "_eagle";
		this.voice = voice;
		this.home = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_" + this.id));
	}

	/** Its egg's id. */
	public String egg() {
		return this.id + "_egg";
	}

	@Override
	public String getSerializedName() {
		return this.coat;
	}
}
