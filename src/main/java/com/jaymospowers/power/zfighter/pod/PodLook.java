package com.jaymospowers.power.zfighter.pod;

/**
 * What somebody else's craft looks like when it comes down into a world (Andy's picks): the space pod it always was, or one of
 * the ships met out in space, or a drop pod. Only a look and a size: whatever wears one is never a ship a player can take, fuel or
 * take apart. Never reorder: saved by number.
 */
public enum PodLook {
	/** What its hull makes it ({@link ShipHull}). */
	OWN(null, 0.0F, 0.0F, 1.0F, 0xFFFFFFFF, 0.0F, 0.0F),
	/** The raiders' hunter, and a chief's, bigger and brighter. */
	HUNTER("raider", 2.4F, 1.9F, 1.35F, 0xFFFFFFFF, 13.5F, -32.0F),
	CHIEF("raider", 3.0F, 2.4F, 1.75F, 0xFFFFC890, 13.5F, -32.0F),
	/** The Patrol's cutter. */
	CUTTER("cutter", 2.6F, 2.4F, 1.35F, 0xFFFFFFFF, 13.0F, -33.0F),
	/** The raiders' lander and a strike team's pod: both fall feet first on their thrusters, and open on every side. */
	LANDER("lander", 2.9F, 4.0F, 1.0F, 0xFFFFFFFF, 13.5F, 23.0F),
	DROP("drop", 2.0F, 4.0F, 1.0F, 0xFFFFFFFF, 8.0F, 15.0F),
	/** The Solmeri's outrider: a Dart in their copper. */
	OUTRIDER("dart", 2.6F, 1.9F, 1.5F, 0xFFF0A070, 13.0F, -32.0F);

	/** Where a drop pod's sides are hinged, over its feet, and how far they fall (degrees): until their tops are on the ground. */
	public static final float HINGE_UP = 8.0F, FALLS = 101.0F;

	/** Its model (null: none of its own). */
	public final String model;
	/** Its box (blocks), how big it is drawn, and its tint. */
	public final float width, height, drawn;
	public final int tint;
	/** The mouth of its engine: how far up and back (pixels). A drop pod's: how far out each of its four thrusters is, and its sides. */
	public final float fireUp, fireBack;

	PodLook(String model, float width, float height, float drawn, int tint, float fireUp, float fireBack) {
		this.model = model;
		this.width = width;
		this.height = height;
		this.drawn = drawn;
		this.tint = tint;
		this.fireUp = fireUp;
		this.fireBack = fireBack;
	}

	/** Whether it falls feet first rather than flying in nose first. */
	public boolean drops() {
		return this == LANDER || this == DROP;
	}

	/** How far out from its middle whoever steps out of it stands (blocks): clear of its wings, or at the foot of a fallen side. */
	public double beside() {
		return this == OWN ? 2.0 : this.width * 0.5 + (this.drops() ? 0.9 : 1.9);
	}

	static PodLook of(int number) {
		return number < 0 || number >= values().length ? OWN : values()[number];
	}
}
