package com.jaymoskingdoms.deep;

/**
 * The deep beasts' kinds (Andy, 2026-11-25: sea beasts out of the Abyssal Chasm, in Rim's body shapes repainted and renamed;
 * the shapes are ported by {@code tools/rim_port.py}). Each is its own entity type on {@link DeepBeast}. Sizes are the
 * box the beast stands in (blocks); the model is drawn to stand {@link #height} tall (Andy, 2026-12-05: Rim 1.4's seven kinds, rising from world tier Dread).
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

	public final String id;
	/** The width and height of the box it stands in (blocks). */
	public final float width, height;
	public final double health, damage, speed;
	/** The rising tier it first comes at ({@link Deeps#tier}). */
	public final int fromTier;

	DeepSpecies(String id, float width, float height, double health, double damage, double speed, int fromTier) {
		this.id = id;
		this.width = width;
		this.height = height;
		this.health = health;
		this.damage = damage;
		this.speed = speed;
		this.fromTier = fromTier;
	}
}
