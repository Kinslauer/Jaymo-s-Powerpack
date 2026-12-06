package com.jaymospowers.power.chrono.future;

/**
 * The future's four cars (Patch 8: "exactly four cars", ported from the Cars mod's hatchback, pickup, muscle car and roadster
 * by {@code tools/car_port.py}, MIT, Pokato; our names). The numbers are in blocks and ticks: {@link #top} the fastest it
 * goes on the flat (blocks a tick, 1.0 is 72 km/h), {@link #accel} how hard it picks up, the axles, the wheels' radius and track
 * where its arches are, and {@link #width}/{@link #height} the box it takes up.
 */
public enum CarKind {
	/** The little hatchback: handy, slow to get going, forgiving. */
	RUNABOUT("future_runabout", "runabout", 0.85, 0.034, 2.0F, 1.9F, 1.37F, -1.32F, 0.44F, 0.83F),
	/** The pickup: the slowest, the best on a slope, the most room. */
	HAULER("future_hauler", "hauler", 0.65, 0.026, 2.36F, 2.2F, 1.90F, -1.55F, 0.50F, 0.95F),
	/** The muscle car: the quickest to pick up and the worst to hold. */
	BRUISER("future_bruiser", "bruiser", 1.05, 0.042, 2.24F, 1.5F, 1.56F, -1.52F, 0.50F, 0.92F),
	/** The roadster: the fastest, and light. */
	DASHER("future_dasher", "dasher", 1.2, 0.045, 2.12F, 1.4F, 1.36F, -1.46F, 0.44F, 0.89F);

	public final String id, mesh;
	public final double top, accel;
	public final float width, height;
	/** Where the front and rear axles are along the car (blocks from its middle), the wheels' radius, and how far out
	 * from the middle each wheel's centre sits (all read off the arches by {@code tools/car_port.py}). */
	public final float front, rear, wheel, track;

	CarKind(String id, String mesh, double top, double accel, float width, float height, float front, float rear, float wheel, float track) {
		this.id = id;
		this.mesh = mesh;
		this.top = top;
		this.accel = accel;
		this.width = width;
		this.height = height;
		this.front = front;
		this.rear = rear;
		this.wheel = wheel;
		this.track = track;
	}
}
