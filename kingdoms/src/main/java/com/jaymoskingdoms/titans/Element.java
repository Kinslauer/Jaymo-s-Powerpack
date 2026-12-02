package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.bosses.StagedBoss;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * The four Elemental Titans' elements: each its titan, its sigil, its shrine's altar, its core and its colour, and the
 * spell tome of ours its core binds to ({@link TitanCoreItem}). Ported from Celestial Ascent's {@code Element} by lonitys
 * (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}); the tome is ours.
 */
public enum Element {
	STORM("storm", StormTitan.COLOR, "lightning"),
	FROST("frost", FrostTitan.COLOR, "ice"),
	TIDE("tide", TideTitan.COLOR, "water"),
	MAGMA("magma", MagmaTitan.COLOR, "fire");

	/** Its name in ids ({@code <key>_titan}, {@code <key>_sigil}, {@code <key>_altar}, {@code <key>_titan_core}). */
	public final String key;
	public final int color;
	/** The element of the spell tome ({@code Tomes.ELEMENTS}) its core binds to. */
	public final String tome;

	Element(String key, int color, String tome) {
		this.key = key;
		this.color = color;
		this.tome = tome;
	}

	public EntityType<? extends StagedBoss> type() {
		return switch (this) {
			case STORM -> Titans.STORM_TITAN;
			case FROST -> Titans.FROST_TITAN;
			case TIDE -> Titans.TIDE_TITAN;
			case MAGMA -> Titans.MAGMA_TITAN;
		};
	}

	public Item sigil() {
		return switch (this) {
			case STORM -> Titans.STORM_SIGIL;
			case FROST -> Titans.FROST_SIGIL;
			case TIDE -> Titans.TIDE_SIGIL;
			case MAGMA -> Titans.MAGMA_SIGIL;
		};
	}

	public Item core() {
		return switch (this) {
			case STORM -> Titans.STORM_TITAN_CORE;
			case FROST -> Titans.FROST_TITAN_CORE;
			case TIDE -> Titans.TIDE_TITAN_CORE;
			case MAGMA -> Titans.MAGMA_TITAN_CORE;
		};
	}

	public Block altar() {
		return switch (this) {
			case STORM -> Titans.STORM_ALTAR;
			case FROST -> Titans.FROST_ALTAR;
			case TIDE -> Titans.TIDE_ALTAR;
			case MAGMA -> Titans.MAGMA_ALTAR;
		};
	}

	/** The element whose key is {@code key}, or null. */
	public static @Nullable Element of(String key) {
		for (Element e : values()) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}
}
