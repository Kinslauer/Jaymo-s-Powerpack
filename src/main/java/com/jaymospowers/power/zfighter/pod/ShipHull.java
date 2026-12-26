package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.power.zfighter.pod.ShipHandling.Feel;

/**
 * What a keel makes: the pod, the Dart (a one-seat fighter, two guns in a forked nose, the quickest boost and the tightest turns,
 * little fuel and no room for cargo) or the Mule (a slow four-seat hauler whose cargo comes off as crates, and that can carry a
 * Dart or a wrecked pod home). All of these are built from the same parts round a found keel, and the keel says which
 * ({@code PodParts.HULL}). Never reorder: keels and ships are saved by number.
 */
public enum ShipHull {
	POD("pod", 2.0F, 2.0F, ShipHandling.POD, 1.0, 1.0, 16.0, 1.0F, 0, false, false, 1.0F, 8.0, 0.0,
		new double[][] {{0.0, 0.375}}),
	DART("dart", 2.6F, 1.9F, new Feel(7.4, 6.4, 1.15, 0.9, 0.62, 56.0, 0.11, 0.42, 1.35, 0.055, 0.16, 0.16, 0.010), 1.12, 1.28, 12.0, 0.5F, -1, true, false, 1.3F,
		9.0, -0.12, new double[][] {{0.0, 0.32}}),
	MULE("mule", 3.2F, 2.1F, new Feel(3.2, 2.5, 0.42, 0.9, 0.6, 16.0, 0.04, 0.13, 0.55, 0.05, 0.10, 0.08, 0.006), 0.82, 0.76, 34.0, 1.5F, 1, false, true, 1.0F,
		14.0, -0.15, new double[][] {{-0.42, 2.75}, {0.42, 2.75}, {-0.42, 2.1}, {0.42, 2.1}}),
	/** The Wayfarer, or any hull of blocks built round a star engine (Kingdoms' {@code sailing.StarShips}): heavy on the helm, and never leans. No keel makes one. */
	WAYFARER("wayfarer", 1.0F, 1.0F, new Feel(2.3, 1.8, 0.22, 0.9, 0.65, 0.0, 0.045, 0.12, 0.6, 0.05, 0.10, 0.08, 0.006), 0.92, 0.86, 70.0, 1.0F, 0, false, false, 1.0F,
		34.0, 0.0, new double[][] {{0.0, 0.0}});

	public final String key;
	/** Its box (blocks). */
	public final float width, height;
	final Feel feel;
	/** Its cruise and its boost against the pod's, the hull it has before its class's, and what its tank holds against the pod's. */
	public final double cruise, boost, hull;
	final float tank;
	/** What a lift off costs more or less than the pod's. */
	final int lift;
	/** Two guns of its own, without a module; a hold and a cradle of its own, without either. */
	public final boolean guns, hauls;
	/** How big its model is drawn. */
	public final float drawn;
	/** How far back the view from behind hangs (blocks). */
	public final double back;
	/** How far over its feet a rider sits (blocks), and each seat: to the right of the middle, and ahead of it. */
	public final double seatUp;
	final double[][] seats;

	ShipHull(String key, float width, float height, Feel feel, double cruise, double boost, double hull, float tank, int lift, boolean guns, boolean hauls, float drawn,
		double back, double seatUp, double[][] seats) {
		this.key = key;
		this.width = width;
		this.height = height;
		this.feel = feel;
		this.cruise = cruise;
		this.boost = boost;
		this.hull = hull;
		this.tank = tank;
		this.lift = lift;
		this.guns = guns;
		this.hauls = hauls;
		this.drawn = drawn;
		this.back = back;
		this.seatUp = seatUp;
		this.seats = seats;
	}

	public static ShipHull of(int number) {
		return number < 0 || number >= values().length ? POD : values()[number];
	}

	/** How far ahead of the middle the pilot sits (blocks): what the ship leans about. */
	public double ahead() {
		return this.seats[0][1];
	}
}
