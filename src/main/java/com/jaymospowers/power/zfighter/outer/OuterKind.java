package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.power.zfighter.ZFighterSpace;

/** What sort of world one of the {@link OuterWorld}s is: its ground ({@link OuterLand}), its biome, and how it looks from space. */
public enum OuterKind {
	ICE("ice", ZFighterSpace.GLACIA, 0xDCEAF4, 0x9CC4E4, 0x5E92C8, 0xFFFFFF),
	DESERT("desert", ZFighterSpace.RUSTFALL, 0xE2C48A, 0xC89A5C, 0xA8763E, 0xFFF0D0),
	MESA("mesa", ZFighterSpace.RUSTFALL, 0xC8683A, 0xE09A5A, 0x7A3A2A, 0xFFE4C8),
	JUNGLE("jungle", ZFighterSpace.VERDANT, 0x2E7A34, 0x4E9E3C, 0x1E5A78, 0xE8F8E8),
	PRAIRIE("prairie", ZFighterSpace.VERDANT, 0xA8B454, 0xC8C070, 0x4A8AA8, 0xFFFFFF),
	MARSH("marsh", ZFighterSpace.VERDANT, 0x4A5E3A, 0x6A7048, 0x2E4A48, 0xC0CCB8),
	FUNGAL("fungal", ZFighterSpace.VERDANT, 0x7A5A9A, 0xB06A8A, 0x3E3A6A, 0xE0D0F0),
	VOLCANIC("volcanic", ZFighterSpace.CINDER, 0x2A2428, 0x4A3A38, 0xF06A20, 0x5A504E),
	/** No ground but islands afloat in the wind, and under them, in the dark, a floor it rains diamonds on. */
	GIANT("giant", ZFighterSpace.RUSTFALL, 0xC89A60, 0xE8CFA0, 0x9A6A40, 0xFFF0D8),
	/** Hills of slime, and domes of it with a light in the middle. */
	SLIME("slime", ZFighterSpace.VERDANT, 0x5AA848, 0x84D060, 0x2E7A58, 0xD0F8C0),
	/** One great comb, cell after cell, some of them full. */
	HONEY("honey", ZFighterSpace.RUSTFALL, 0xE8A020, 0xFFC84A, 0xC87010, 0xFFF0B0),
	/** Nothing but trees in flower. */
	BLOSSOM("blossom", ZFighterSpace.VERDANT, 0xF0A8C8, 0xFFC8DC, 0x5A9AC8, 0xFFF0F6),
	/** Crystal as tall as towers, that the storm there comes down to. */
	SHARD("shard", ZFighterSpace.MOON, 0x7A58B0, 0xB088E0, 0x3A2858, 0xD8C8F0),
	/** A warm shallow sea, and reef from one side of it to the other. */
	CORAL("coral", ZFighterSpace.VERDANT, 0x2AA8B8, 0xE8788A, 0x1A7AA8, 0xF0FFFF),
	/** Trees that hold up the sky. */
	GROVE("grove", ZFighterSpace.VERDANT, 0x2A5A2E, 0x5A7A38, 0x1E4A5A, 0xD8ECD0),
	/** A sea shut in under one great shell of ice. */
	GLASS("glass", ZFighterSpace.GLACIA, 0xB8E0F4, 0xE4F6FF, 0x2A6AA0, 0xFFFFFF),
	/** Ground that thinks ({@link OuterMind}): long mossy folds, and something pink that glows between them. */
	LIVING("living", ZFighterSpace.VERDANT, 0x5E9C56, 0x9CC888, 0xF0A0B8, 0xFFF2F6);

	public final String key;
	/** The nearest thing to it among our own worlds, for the rocks adrift round it. */
	public final int like;
	/** From space: its low ground, its high ground, its seas (or what runs in its cracks), and its clouds. */
	public final int low, high, sea, cloud;

	OuterKind(String key, int like, int low, int high, int sea, int cloud) {
		this.key = key;
		this.like = like;
		this.low = low;
		this.high = high;
		this.sea = sea;
		this.cloud = cloud;
	}
}
