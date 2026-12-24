package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The eagles. Two of Primal's come as kinds of their own (Andy, 2026-12-23: "Bring in just those two"): the harpy eagle of
 * the jungles and the Philippine eagle of the bamboo jungle. The other two are the ones the pack already has, Cube Animals'
 * golden eagle and Alex's Mobs' bald eagle; without their mod there is none of that kind.
 */
public enum EagleBreed implements StringRepresentable {
	HARPY("harpy", null, 0.85F),
	PHILIPPINE("philippine", null, 1.0F),
	GOLDEN("golden", "cubeanimals:eagle", 1.0F),
	BALD("bald", "alexsmobs:bald_eagle", 1.0F);

	/** The coat's name, and the breed's in block states. */
	public final String coat;
	/** Its entity's id (of ours), and the start of its egg's. */
	public final String id;
	/** Another mod's entity it is, or null for one of ours. */
	private final @Nullable Identifier theirs;
	/** How high it calls. */
	final float voice;
	/** The lands it nests in. */
	final TagKey<Biome> home;

	EagleBreed(String coat, @Nullable String theirs, float voice) {
		this.coat = coat;
		this.id = coat + "_eagle";
		this.theirs = theirs == null ? null : Identifier.parse(theirs);
		this.voice = voice;
		this.home = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_" + this.id));
	}

	/** Whether it is a kind of our own ({@link WildEagle}). */
	public boolean ours() {
		return this.theirs == null;
	}

	/** Its egg's id. */
	public String egg() {
		return this.id + "_egg";
	}

	/** Its entity type, or null when its mod isn't there. */
	public @Nullable EntityType<?> type() {
		return this.theirs == null ? PrimalEagles.type(this) : BuiltInRegistries.ENTITY_TYPE.getOptional(this.theirs).orElse(null);
	}

	/** The breed of {@code type}, or null if it's no eagle. */
	public static @Nullable EagleBreed of(EntityType<?> type) {
		for (EagleBreed b : values()) {
			if (b.type() == type) {
				return b;
			}
		}
		return null;
	}

	@Override
	public String getSerializedName() {
		return this.coat;
	}
}
