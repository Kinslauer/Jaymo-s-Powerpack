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
	VOLCANIC("volcanic", ZFighterSpace.CINDER, 0x2A2428, 0x4A3A38, 0xF06A20, 0x5A504E);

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
