package com.jaymoskingdoms.client.wings;

import com.jaymoskingdoms.client.dragons.GrownWings.Mesh;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A fae's wings: two or three clear panes a side off the back, a butterfly's or a dragonfly's, each a bent sheet whose beat runs
 * down it to the tip. Shapes in {@code wings/<name>.json}, painted one column of the skin to a pane by
 * {@code tools/gen_creature_wings.py}. Lengths are the body's pixels (x out to the side, y down, z behind).
 */
public final class PaneWings {
	/** The sheet's rows and strips. */
	private static final int ROWS = 6, STRIPS = 3;

	private static final class Form {
		double dense = 1.0;
		Pane[] panes;
	}

	private static final class Pane {
		double[] root;
		double len, w, rise, sweep, chord;
	}

	/**
	 * How they're held: shut by {@code close} degrees (swung back together), beating {@code beat} degrees either way, {@code phase}
	 * through it (radians), twisting {@code twist} degrees with it, {@code lag} behind at the tip, and risen {@code lift} of their own.
	 */
	public record Flutter(double close, double beat, double phase, double twist, double lag, double lift) {
	}

	private final Form form;
	private final int[] x, width, length;
	private final int sheetWidth, sheetHeight;

	private PaneWings(Form form) {
		this.form = form;
		int n = form.panes.length, at = 1, tall = 0;
		this.x = new int[n];
		this.width = new int[n];
		this.length = new int[n];
		for (int i = 0; i < n; i++) {
			this.x[i] = at;
			this.width[i] = (int) Math.round(form.panes[i].w * form.dense);
			this.length[i] = (int) Math.round(form.panes[i].len * form.dense);
			at += this.width[i] + 1;
			tall = Math.max(tall, this.length[i]);
		}
		this.sheetWidth = at;
		this.sheetHeight = tall + 2;
	}

	/** The wings of {@code assets/jaymoskingdoms/wings/<name>.json}. */
	public static PaneWings load(String name) {
		return new PaneWings(FeatherWings.read(name, Form.class));
	}

	/** Both wings in the body's space (y down), {@code out} pixels further behind it. */
	public Mesh held(Flutter f, double out) {
		Mesh mesh = new Mesh();
		for (int side = 1; side >= -1; side -= 2) {
			for (int i = 0; i < this.form.panes.length; i++) {
				pane(mesh, f, i, side, out);
			}
		}
		return mesh.trim();
	}

	private void pane(Mesh mesh, Flutter f, int i, int side, double out) {
		Pane p = this.form.panes[i];
		Vec3[][] at = new Vec3[ROWS + 1][STRIPS + 1];
		Vec3[] facing = new Vec3[ROWS + 1];
		Vec3 middle = new Vec3(p.root[0], p.root[1], p.root[2] + out);
		for (int a = 0; a <= ROWS; a++) {
			double s = a / (double) ROWS, place = f.phase - f.lag * s * 1.1 - i * 0.55;
			Vec3 way = FeatherWings.way(p.rise * f.lift - 6.0 * s, Math.min(88.0, p.sweep + f.close + f.beat * Math.sin(place) * (1.0 + 0.25 * s)));
			double chord = (p.chord + f.twist * Math.cos(place) * s) * Mth.DEG_TO_RAD;
			Vec3 n = way.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), down = n.cross(way).normalize();
			Vec3 across = (down.y > 0.0 ? down : down.reverse()).scale(Math.cos(chord)).add(way.scale(Math.sin(chord) * 0.6)).normalize();
			if (a > 0) {
				middle = middle.add(way.scale(p.len / ROWS));
			}
			for (int c = 0; c <= STRIPS; c++) {
				double u = c / (double) STRIPS;
				at[a][c] = middle.add(across.scale((u - 0.28) * p.w)).add(n.scale(-0.05 * i + Math.sin(Math.PI * u) * 0.35 * s));
			}
			facing[a] = n;
		}
		for (int a = 0; a < ROWS; a++) {
			for (int c = 0; c < STRIPS; c++) {
				corner(mesh, at, facing, i, a, c, side);
				corner(mesh, at, facing, i, a + 1, c, side);
				corner(mesh, at, facing, i, a + 1, c + 1, side);
				corner(mesh, at, facing, i, a, c + 1, side);
			}
		}
	}

	private void corner(Mesh mesh, Vec3[][] at, Vec3[] facing, int i, int a, int c, int side) {
		Vec3 p = at[a][c], n = facing[a];
		mesh.corner(p.x * side / 16.0, p.y / 16.0, p.z / 16.0, (this.x[i] + c / (double) STRIPS * this.width[i]) / this.sheetWidth,
			(1.0 + a / (double) ROWS * this.length[i]) / this.sheetHeight, n.x * side, n.y, n.z);
	}
}
