package com.jaymospowers.client.power.arsenal;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A folded spine broadened into a piece of armour: a curved plate lying over a limb or the body, with the spine as the rib down its middle.
 * {@code over} is its face, in rows along the spine and points across it, and {@code under} the same points at the inside of its rim.
 * {@code from} is how far down the finger it starts (0-1). Everything is for the left side, in the space of what it lies on.
 */
record SpinePlate(double from, Vec3[] spine, Vec3[][] over, Vec3[][] under) {
	private static final int ROWS = 8, SPINE = 6;
	/** How far in a plate's rim reaches, so there is no looking in behind it, and how far the spine stands off its face. */
	private static final double RIM = 0.9, RIB = 0.25;
	/** A plate this many points across is fluted, as if of several spines locked side by side: every other point stands out by this much. */
	private static final int FLUTED = 6;
	private static final double FLUTE = 0.4;

	/**
	 * The rounded box a plate is bent over: its middle, half width and half depth, and the height above which it closes into a
	 * dome this tall (0 for none). A place on it is how far round it is (0 the front, 1 the outer side, 2 the back, -1 the inner side),
	 * how far down, and how far it stands off.
	 */
	record Form(double x, double wide, double deep, double top, double dome) {
		Vec3 at(double round, double y, double off) {
			double turn = round - 4.0 * Math.floor((round + 2.0) / 4.0);
			double w = wide + off, d = deep + off, q = Math.abs(turn);
			boolean back = q > 1.0;
			if (back) q = 2.0 - q;
			double r = Math.min(w, d) * 0.55, arc = r * Math.PI * 0.5;
			double go = q * (w - r + arc + d - r), px, pz;
			if (go < w - r) {
				px = go;
				pz = d;
			} else if (go < w - r + arc) {
				double a = (go - w + r) / r;
				px = w - r + r * Math.sin(a);
				pz = d - r + r * Math.cos(a);
			} else {
				px = w;
				pz = d - r - (go - w + r - arc);
			}
			double in = y >= top || dome <= 0.0 ? 1.0 : Math.sqrt(Math.max(0.0, 1.0 - Mth.square((top - y) / dome)));
			return new Vec3(x + Math.signum(turn) * px * in, y, (back ? pz : -pz) * in);
		}
	}

	/** One end of a plate, from its first long edge (round, down, off) to its second. */
	record End(double round0, double y0, double off0, double round1, double y1, double off1) {}

	/**
	 * Point is how far the far end narrows to the spine (0-1), waist how far the middle of its length is drawn in, and lead where
	 * the spine runs on its way from the wrist.
	 */
	static SpinePlate of(Form form, int across, End start, End end, double point, double waist, double from, Vec3... lead) {
		Vec3[][] over = new Vec3[ROWS + 1][across + 1], under = new Vec3[ROWS + 1][across + 1];
		for (int i = 0; i <= ROWS; i++) {
			for (int k = 0; k <= across; k++) {
				over[i][k] = on(form, start, end, point, waist, i / (double) ROWS, k / (double) across, across >= FLUTED && k % 2 == 1 ? FLUTE : 0.0);
				under[i][k] = on(form, start, end, point, waist, i / (double) ROWS, k / (double) across, -RIM);
			}
		}
		Vec3[] spine = new Vec3[lead.length + SPINE];
		System.arraycopy(lead, 0, spine, 0, lead.length);
		for (int i = 0; i < SPINE; i++) spine[lead.length + i] = on(form, start, end, point, waist, i / (SPINE - 1.0), 0.5, across >= FLUTED ? FLUTE : RIB);
		return new SpinePlate(from, spine, over, under);
	}

	/** How far across the painted plate (0-1) its {@code k}th point is. Flutes are lit along their ridges and dark between them. */
	float painted(int k) {
		int across = over[0].length - 1;
		return across < FLUTED || k == 0 || k == across ? k / (float) across : k % 2 == 1 ? 0.1F : 0.42F;
	}

	private static Vec3 on(Form form, End start, End end, double point, double waist, double s, double c, double off) {
		double tip = Mth.clamp((s - 0.7) / 0.3, 0.0, 1.0);
		double side = 0.5 + (c - 0.5) * (1.0 - point * tip * tip);
		return form.at(Mth.lerp(s, Mth.lerp(side, start.round0, start.round1), Mth.lerp(side, end.round0, end.round1)),
			Mth.lerp(s, Mth.lerp(side, start.y0, start.y1), Mth.lerp(side, end.y0, end.y1)),
			Mth.lerp(s, Mth.lerp(side, start.off0, start.off1), Mth.lerp(side, end.off0, end.off1)) - waist * Math.sin(Math.PI * s) + off);
	}
}
