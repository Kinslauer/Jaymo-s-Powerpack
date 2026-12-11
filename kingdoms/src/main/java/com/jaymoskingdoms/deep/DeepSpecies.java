package com.jaymoskingdoms.deep;

/**
 * The deep beasts' kinds (Andy, 2026-11-25: sea beasts out of the Abyssal Chasm, in Rim's body shapes repainted and renamed;
 * the shapes are ported by {@code tools/rim_port.py}). Each is its own entity type on {@link DeepBeast}. Sizes are the
 * beast's base size (blocks), scaled up by {@link #BOX_SCALE} for its box and {@link #DRAWN_SCALE} for the drawn body (Andy, 2026-12-05: Rim 1.4's seven kinds, rising from world tier Dread).
 */
public enum DeepSpecies {
	/** A low, quick, many-legged thing: the first to rise. */
	WRETCH("deep_wretch", 5.0F, 10.0F, 300.0, 16.0, 0.3, 0),
	/** A tall, blade-headed striding beast. */
	LANCER("deep_lancer", 7.0F, 12.0F, 460.0, 22.0, 0.26, 1),
	/** A long-necked, winged and pincered beast. Quicker, lighter. */
	GLOOMWING("deep_gloomwing", 5.0F, 10.0F, 360.0, 18.0, 0.32, 2),
	/** Long and low and the quickest of them, a skitter in and out. */
	SKITTER("deep_skitter", 5.0F, 8.0F, 340.0, 20.0, 0.36, 3),
	/** A broad, heavy brute with tusks: one of the toughest. */
	BEHEMOTH("deep_behemoth", 8.0F, 14.0F, 680.0, 30.0, 0.22, 4),
	/** A horned brute, crests along its back: best taken from the side. */
	HORNCREST("deep_horncrest", 8.0F, 14.0F, 720.0, 32.0, 0.22, 5),
	/** The great one: the last and largest to rise. */
	MATRIARCH("deep_matriarch", 8.0F, 22.0F, 1400.0, 44.0, 0.2, 7);

	/**
	 * Andy (2026-12-11): every kind half as big again, with health and damage up as much; the box it stands in (what is hit,
	 * and what wedges on trees and houses) grows only half as much, so the giants still get about on land.
	 */
	public static final float DRAWN_SCALE = 1.5F, BOX_SCALE = 1.25F;
	public static final double STAT_SCALE = 1.5;

	public final String id;
	/** The width and height of the box it stands in (blocks). */
	public final float width, height;
	/** How wide and tall the body is drawn (blocks): bigger than its box. */
	public final float drawnWidth, drawnHeight;
	public final double health, damage, speed;
	/** The rising tier it first comes at ({@link Deeps#tier}). */
	public final int fromTier;

	DeepSpecies(String id, float width, float height, double health, double damage, double speed, int fromTier) {
		this.id = id;
		this.width = width * BOX_SCALE;
		this.height = height * BOX_SCALE;
		this.drawnWidth = width * DRAWN_SCALE;
		this.drawnHeight = height * DRAWN_SCALE;
		this.health = health * STAT_SCALE;
		this.damage = damage * STAT_SCALE;
		this.speed = speed;
		this.fromTier = fromTier;
	}
}
