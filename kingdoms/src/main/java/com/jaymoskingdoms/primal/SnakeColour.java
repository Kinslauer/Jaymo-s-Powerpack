package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.biome.Biome;

/** Primal's eleven snakes. Each keeps to its country ({@code log_snake/<colour>}); the plain one lives where no other does. */
public enum SnakeColour implements StringRepresentable {
	PLAIN, CERULEAN, BROWNED, DUSTY, TENEBROUS, APOSEMATIC, BRACKISH, LUMBER, VERDANT, MARINE, SKELETON;

	public static final Codec<SnakeColour> CODEC = StringRepresentable.fromEnum(SnakeColour::values);
	private static final SnakeColour[] ALL = values();
	public final String id = this.name().toLowerCase(Locale.ROOT);
	private final TagKey<Biome> home = TagKey.create(Registries.BIOME, JaymosKingdoms.id("log_snake/" + this.id));

	static SnakeColour of(Holder<Biome> biome) {
		for (SnakeColour colour : ALL) {
			if (colour != PLAIN && biome.is(colour.home)) {
				return colour;
			}
		}
		return PLAIN;
	}

	static SnakeColour of(int ordinal) {
		return ordinal < 0 || ordinal >= ALL.length ? PLAIN : ALL[ordinal];
	}

	@Override
	public String getSerializedName() {
		return this.id;
	}
}
