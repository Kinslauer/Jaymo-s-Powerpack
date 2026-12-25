package com.jaymoskingdoms;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * A walk-through of city walls ({@code CityWallPlan}) outside the game: lays rings round made-up towns on made-up land
 * (rolling hills, a slope, steep hills, a lake), places every block of them into a block grid as the wall piece does, then walks it
 * from the town's middle the way a player could (a block up at a time with headroom, ladders, down three) and reports
 * what can't be reached: tower roofs and floors, the wall walk, the gallery, the land outside each gate, and where the
 * realm's archers, gate guards and watch stand ({@code CityGates}), and the far end of each postern's footbridge; then
 * shuts every gate, bars every postern and checks the town is closed in;
 * then lays a siege on each side ({@code CitySieges}): fills the ditch and heaps the ramp before the front, brings the front
 * down, and checks the town can be walked into from where the party rallies (counting the fronts too tall for a ladder).
 *
 * <pre>
 *   javac -cp &lt;jspecify jar&gt; -d /tmp/wallwalk kingdoms/src/main/java/com/jaymoskingdoms/CityWallPlan.java tools/city_walls/WallWalk.java
 *   java -cp /tmp/wallwalk:&lt;jspecify jar&gt; com.jaymoskingdoms.WallWalk [first seed] [last seed] [png folder]
 * </pre>
 * It exits 1 if any ring has a part that can't be reached. With a folder it draws each ring from above.
 */
public final class WallWalk {
	static final int X0 = -200, Z0 = -200, W = 400, Y0 = 30, H = 120;
	static final byte AIR = 0, SOLID = 1, WATER = 2, STAIR = 3, TORCH = 4, LANTERN = 5, BARS = 6, FENCE = 7, SLAB = 8, HATCH = 9, LADDER = 10;
	static byte[] vox;
	/** Siege fronts tried, and those too tall for a ladder and for the great tower. */
	static final int[] FRONTS = {0}, TALL = {0, 0}, POSTERNS = {0};
	static int[] floor = new int[W * W], surface = new int[W * W];

	static int idx(int x, int y, int z) {
		return ((x - X0) * W + (z - Z0)) * H + (y - Y0);
	}

	static boolean in(int x, int y, int z) {
		return x >= X0 && x < X0 + W && z >= Z0 && z < Z0 + W && y >= Y0 && y < Y0 + H;
	}

	static byte get(int x, int y, int z) {
		return in(x, y, z) ? vox[idx(x, y, z)] : y < Y0 ? SOLID : AIR;
	}

	static void set(int x, int y, int z, byte b) {
		if (in(x, y, z)) {
			vox[idx(x, y, z)] = b;
		}
	}

	public static void main(String[] args) throws Exception {
		int first = args.length > 0 ? Integer.parseInt(args[0]) : 1, last = args.length > 1 ? Integer.parseInt(args[1]) : 12;
		String pngs = args.length > 2 ? args[2] : null;
		int failed = 0;
		for (int seed = first; seed <= last; seed++) {
			for (String land : new String[] {"hills", "slope", "steep", "lake"}) {
				String result = run(seed, land, pngs);
				System.out.println(seed + " " + land + ": " + result);
				if (result.startsWith("FAIL")) {
					failed++;
				}
			}
		}
		System.out.println(failed == 0 ? "all reachable" : failed + " rings with parts out of reach");
		System.out.println(POSTERNS[0] + " posterns out over the ditch");
		System.out.println(FRONTS[0] + " siege fronts breached into the town; " + TALL[0] + " too tall for ladders, " + TALL[1] + " for the great tower");
		System.exit(failed == 0 ? 0 : 1);
	}

	static String run(long seed, String land, String pngs) throws Exception {
		vox = new byte[W * W * H];
		Random rnd = new Random(seed);
		for (int x = X0; x < X0 + W; x++) {
			for (int z = Z0; z < Z0 + W; z++) {
				double h = switch (land) {
					case "hills" -> 70 + 6 * Math.sin(x / 23.0) + 5 * Math.cos(z / 31.0) + 3 * Math.sin((x + z) / 11.0);
					case "slope" -> 70 + x / 8.0;
					case "steep" -> 74 + 14 * Math.sin(x / 19.0) + 9 * Math.cos(z / 27.0);
					default -> 64 + 2 * Math.sin(z / 17.0);
				};
				int f = (int)Math.floor(h), s = f;
				if (land.equals("lake") && x > 90) {
					f = 58 - (x - 90) / 10;
					s = 62;
				}
				floor[(x - X0) * W + (z - Z0)] = f;
				surface[(x - X0) * W + (z - Z0)] = s;
				for (int y = Y0; y <= f; y++) {
					set(x, y, z, SOLID);
				}
				for (int y = f + 1; y <= s; y++) {
					set(x, y, z, WATER);
				}
			}
		}
		CityWallPlan.Ground ground = new CityWallPlan.Ground() {
			@Override
			public int floor(int x, int z) {
				return floor[(x - X0) * W + (z - Z0)];
			}

			@Override
			public int surface(int x, int z) {
				return surface[(x - X0) * W + (z - Z0)];
			}
		};
		// a town: forty buildings scattered round its middle, wider one way than the other
		List<int[]> boxes = new ArrayList<>();
		int spread = 40 + rnd.nextInt(40);
		for (int i = 0; i < 40; i++) {
			double a = rnd.nextDouble() * Math.PI * 2, d = Math.sqrt(rnd.nextDouble()) * spread * (0.7 + 0.5 * Math.abs(Math.cos(a)));
			int x = 10 + (int)(Math.cos(a) * d), z = -5 + (int)(Math.sin(a) * d);
			boxes.add(new int[] {x, z, x + 5 + rnd.nextInt(8), z + 5 + rnd.nextInt(8)});
		}
		CityWallPlan plan = CityWallPlan.lay(boxes, new int[] {-120, -120, 135, 135}, ground, seed, 0, false);
		if (plan == null) {
			return "no ring";
		}
		CityWallPlan.Cell c = new CityWallPlan.Cell();
		for (int x = X0; x < X0 + W; x++) {
			for (int z = Z0; z < Z0 + W; z++) {
				if (!plan.classify(x, z, c)) {
					continue;
				}
				int g = ground.floor(x, z);
				boolean wet = ground.surface(x, z) > g;
				int low = plan.low(c, g), high = plan.high(c, g);
				for (int y = low; y <= high; y++) {
					int code = plan.code(c, y, g, wet);
					byte b = switch (CityWallPlan.kind(code)) {
						case CityWallPlan.KEEP -> -1;
						case CityWallPlan.AIR -> AIR;
						case CityWallPlan.WATER -> WATER;
						case CityWallPlan.STAIR -> STAIR;
						case CityWallPlan.TORCH -> TORCH;
						case CityWallPlan.LANTERN, CityWallPlan.HANGING -> LANTERN;
						case CityWallPlan.BARS -> BARS;
						case CityWallPlan.FENCE -> FENCE;
						case CityWallPlan.WOOD_SLAB -> SLAB;
						case CityWallPlan.HATCH -> HATCH;
						case CityWallPlan.LADDER -> LADDER;
						default -> SOLID;
					};
					if (b != -1) {
						set(x, y, z, b);
					}
				}
				if (CityWallPlan.footed(c)) {
					for (int y = low - 1; y > low - 25 && get(x, y, z) != SOLID; y--) {
						set(x, y, z, SOLID);
					}
				}
			}
		}
		BitSet seen = walk(plan.cx, ground.floor(plan.cx, plan.cz) + 1, plan.cz);
		List<String> out = new ArrayList<>();
		for (int t = 0; t < plan.towerCount(); t++) {
			int tx = plan.towers[t * 7], tz = plan.towers[t * 7 + 1], g = plan.towers[t * 7 + 3], roof = plan.towers[t * 7 + 4];
			if (!any(seen, tx, tz, CityWallPlan.TOWER_HALF, roof + 1) || !any(seen, tx, tz, CityWallPlan.TOWER_HALF - 1, g + 1)) {
				out.add("tower at " + tx + "," + tz);
			}
		}
		int walk = 0, walkSeen = 0, gallery = 0, gallerySeen = 0;
		for (int x = X0; x < X0 + W; x++) {
			for (int z = Z0; z < Z0 + W; z++) {
				if (!plan.classify(x, z, c) || c.kind != CityWallPlan.C_BAND) {
					continue;
				}
				int t = plan.top[c.spoke];
				if (c.d < CityWallPlan.WALK_OUT && passable(get(x, t + 1, z))) {
					walk++;
					walkSeen += seen.get(idx(x, t + 1, z)) ? 1 : 0;
				}
				if (c.d >= CityWallPlan.GALLERY_IN && c.d < CityWallPlan.GALLERY_OUT && passable(get(x, t - 6, z))) {
					gallery++;
					gallerySeen += seen.get(idx(x, t - 6, z)) ? 1 : 0;
				}
			}
		}
		if (walkSeen < walk) {
			out.add("walk " + walkSeen + "/" + walk);
		}
		if (gallerySeen < gallery) {
			out.add("gallery " + gallerySeen + "/" + gallery);
		}
		for (int g = 0; g < plan.gateCount(); g++) {
			int k = plan.gates[g * 4 + 1], u = plan.gates[g * 4 + 3] + 25;
			int ox = plan.cx + CityWallPlan.DX[k] * u, oz = plan.cz + CityWallPlan.DZ[k] * u;
			// (not counted where the land outside is lake)
			if (ground.surface(ox, oz) == ground.floor(ox, oz) && !seen.get(idx(ox, ground.floor(ox, oz) + 1, oz))) {
				out.add("outside gate " + g);
			}
		}
		// where the realm's folk stand in play (CityGates, GuardBeats): every tower post, guard room and stop on the watch's round
		for (int t = 0; t < plan.towerCount(); t++) {
			int[] p = plan.towerPost(t);
			if (!seen.get(idx(p[0], p[1], p[2]))) {
				out.add("tower post " + t);
			}
		}
		for (int g = 0; g < plan.gateCount(); g++) {
			int[] p = plan.guardRoom(g);
			if (!seen.get(idx(p[0], p[1], p[2]))) {
				out.add("guard room " + g);
			}
		}
		int stop = 0;
		for (int[] p : plan.rampart()) {
			if (!seen.get(idx(p[0], p[1], p[2]))) {
				out.add("watch stop " + stop);
			}
			stop++;
		}
		// (walled-city pick g2) each postern leads out over its bridge to the land past the bank
		for (int p = 0; p < plan.posternCount(); p++) {
			int[] end = plan.posternEnd(p);
			if (!seen.get(idx(end[0], end[1], end[2]))) {
				out.add("postern " + p + " leads nowhere");
			}
			POSTERNS[0]++;
		}
		// every gate shut (portcullis down, doors closed) and every postern barred: nothing outside the wall can be reached from the town
		for (int p = 0; p < plan.posternCount(); p++) {
			int[] leaf = plan.posternLeaf(p);
			for (int i = 0; i < leaf.length; i += 3) {
				if (get(leaf[i], leaf[i + 1], leaf[i + 2]) != AIR) {
					out.add("postern " + p + " not clear");
					break;
				}
				set(leaf[i], leaf[i + 1], leaf[i + 2], SOLID);
			}
		}
		for (int g = 0; g < plan.gateCount(); g++) {
			for (boolean doors : new boolean[] {false, true}) {
				int[] leaf = plan.gateLeaf(g, doors);
				for (int i = 0; i < leaf.length; i += 3) {
					if (get(leaf[i], leaf[i + 1], leaf[i + 2]) != AIR) {
						out.add("gate " + g + (doors ? " doors" : " portcullis") + " not clear");
						break;
					}
					set(leaf[i], leaf[i + 1], leaf[i + 2], doors ? SOLID : BARS);
				}
			}
		}
		BitSet shut = walk(plan.cx, ground.floor(plan.cx, plan.cz) + 1, plan.cz);
		for (int g = 0; g < plan.gateCount(); g++) {
			int k = plan.gates[g * 4 + 1], u = plan.gates[g * 4 + 3] + 25;
			int ox = plan.cx + CityWallPlan.DX[k] * u, oz = plan.cz + CityWallPlan.DZ[k] * u;
			if (shut.get(idx(ox, ground.floor(ox, oz) + 1, oz))) {
				out.add("outside gate " + g + " reached while shut");
			}
		}
		// (CitySieges) a siege on each side, gates shut: ladders fit its front, and once the ditch before it is filled and
		// it's breached, the town can be walked into from where the party rallies
		int fronts = 0, tall = 0;
		for (int q = 0; q < 4; q++) {
			int spoke = plan.frontSpoke(q * Math.PI / 2.0 + 0.3, WallWalk::surface);
			double[] rally = plan.out(spoke, CityWallPlan.SIEGE_RALLY_OUT);
			int[] foot = plan.foot(spoke);
			int fx = foot[0], fz = foot[1], rx = (int)Math.floor(rally[0]), rz = (int)Math.floor(rally[1]);
			if (ground.surface(rx, rz) > ground.floor(rx, rz)) {
				// (the land before it is lake: no party rallies there)
				continue;
			}
			fronts++;
			byte[] before = vox.clone();
			CityWallPlan.Assault assault = plan.assault(spoke, CityWallPlan.SIEGE_HALF, WallWalk::surface);
			for (int i = 0; i < assault.fill.length; i += 3) {
				for (int y = assault.fill[i + 2] - 1; y > Y0 && (get(assault.fill[i], y, assault.fill[i + 1]) == AIR
					|| get(assault.fill[i], y, assault.fill[i + 1]) == WATER); y--) {
					set(assault.fill[i], y, assault.fill[i + 1], SOLID);
				}
			}
			int footY = standing(fx, fz);
			// (on hills a front's face can stand taller than any ladder: counted, not failed; the breach and the gate still serve)
			if (!ladder(plan, spoke, footY)) {
				tall++;
				TALL[0]++;
			}
			if (!tower(plan, spoke, footY)) {
				TALL[1]++;
			}
			FRONTS[0]++;
			plan.breach(spoke, assault, 1.0, CityWallPlan.SIEGE_HALF, CityWallPlan.SIEGE_BREACH_SLOPE, (x, y, z) -> set(x, y, z, AIR));
			BitSet in = walk(rx, standing(rx, rz), rz);
			if (!in.get(idx(plan.cx, ground.floor(plan.cx, plan.cz) + 1, plan.cz))) {
				out.add("breach at front " + q + " leads nowhere");
			}
			vox = before;
		}
		if (pngs != null) {
			draw(pngs + "/wall-" + seed + "-" + land + ".png");
		}
		String what = plan.gateCount() + " gates, " + plan.towerCount() + " towers, " + plan.posternCount() + " posterns, walk " + walk + ", gallery " + gallery + ", fronts " + fronts + (tall > 0 ? " (" + tall + " too tall for ladders)" : "")
			+ (plan.water != CityWallPlan.NONE ? ", moat" : "");
		return out.isEmpty() ? "ok (" + what + ")" : "FAIL " + out + " (" + what + ")";
	}

	/** Over the top of column {@code x, z}, water and all. */
	static int surface(int x, int z) {
		int y = Y0 + H - 1;
		while (y > Y0 && !solidBelow(get(x, y, z)) && get(x, y, z) != WATER) {
			y--;
		}
		return y + 1;
	}

	/** Where one stands on top of column {@code x, z}. */
	static int standing(int x, int z) {
		int y = Y0 + H - 1;
		while (y > Y0 && !solidBelow(get(x, y, z))) {
			y--;
		}
		return y + 1;
	}

	/**
	 * Whether a ladder ({@code SiegeLadder}, {@code Escalade}) stands somewhere on the berm before the front at
	 * {@code spoke}: a wall face {@code CityWallPlan.SIEGE_LADDER_LOW} to fifteen high behind a free column, its foot at
	 * {@code footY} or within the ladder's drop of it.
	 */
	static boolean ladder(CityWallPlan plan, int spoke, int footY) {
		return face(plan, spoke, footY, CityWallPlan.SIEGE_LADDER_LOW, CityWallPlan.SIEGE_LADDER_HIGH);
	}

	/** Whether the great tower meets the wall before the front: a face {@code CityWallPlan.SIEGE_TOWER_LOW..TOWER_HIGH} high. */
	static boolean tower(CityWallPlan plan, int spoke, int footY) {
		return face(plan, spoke, footY, CityWallPlan.SIEGE_TOWER_LOW, CityWallPlan.SIEGE_TOWER_HIGH);
	}

	static boolean face(CityWallPlan plan, int spoke, int footY, int low, int high) {
		double a = CityWallPlan.angle(spoke);
		double[] mid = plan.out(spoke, CityWallPlan.THICK);
		CityWallPlan.Cell c = new CityWallPlan.Cell();
		for (int x = (int)Math.floor(mid[0]) - 5; x <= (int)Math.floor(mid[0]) + 5; x++) {
			for (int z = (int)Math.floor(mid[1]) - 5; z <= (int)Math.floor(mid[1]) + 5; z++) {
				if (Math.abs(plan.across(spoke, x, z)) > 3.0) {
					continue;
				}
				plan.classify(x, z, c);
				if (c.kind == CityWallPlan.C_BAND || c.kind == CityWallPlan.C_TOWER || c.kind == CityWallPlan.C_GATE) {
					continue;
				}
				int y = standing(x, z);
				if (Math.abs(y - footY) > 2 || !passable(get(x, y, z))) {
					continue;
				}
				for (int d = 0; d < 4; d++) {
					// (the face looks out from the town)
					if (CityWallPlan.DX[d] * Math.cos(a) + CityWallPlan.DZ[d] * Math.sin(a) <= 0) {
						continue;
					}
					int wx = x - CityWallPlan.DX[d], wz = z - CityWallPlan.DZ[d], h = 0;
					while (h <= high && solidBelow(get(wx, y + h, wz)) && get(wx, y + h, wz) != HATCH) {
						h++;
					}
					if (h >= low && h <= high) {
						return true;
					}
				}
			}
		}
		return false;
	}

	static boolean solidBelow(byte b) {
		return b == SOLID || b == STAIR || b == SLAB || b == HATCH || b == FENCE;
	}

	static boolean passable(byte b) {
		return b == AIR || b == TORCH || b == LADDER;
	}

	/** Everywhere a player standing at {@code x, y, z} (feet) can get to. */
	static BitSet walk(int sx, int sy, int sz) {
		BitSet seen = new BitSet(vox.length);
		ArrayDeque<int[]> queue = new ArrayDeque<>();
		queue.add(new int[] {sx, sy, sz});
		seen.set(idx(sx, sy, sz));
		while (!queue.isEmpty()) {
			int[] p = queue.poll();
			// down a hatch and its ladder
			if (get(p[0], p[1] - 1, p[2]) == HATCH && get(p[0], p[1] - 2, p[2]) == LADDER) {
				int y = p[1] - 2;
				while (get(p[0], y - 1, p[2]) == LADDER) {
					y--;
				}
				visit(seen, queue, p[0], y, p[2]);
			}
			for (int d = 0; d < 4; d++) {
				int nx = p[0] + CityWallPlan.DX[d], nz = p[2] + CityWallPlan.DZ[d];
				for (int dy = 1; dy >= -3; dy--) {
					int ny = p[1] + dy;
					if (!in(nx, ny, nz) || !in(nx, ny + 1, nz) || !passable(get(nx, ny, nz)) || !passable(get(nx, ny + 1, nz))
						|| !solidBelow(get(nx, ny - 1, nz))) {
						continue;
					}
					if (dy == 1 && !passable(get(p[0], p[1] + 2, p[2]))) {
						continue;
					}
					boolean clear = true;
					for (int k = 0; k > dy; k--) {
						clear &= passable(get(nx, p[1] + k + 1, nz)) && passable(get(nx, p[1] + k, nz));
					}
					if (clear) {
						visit(seen, queue, nx, ny, nz);
					}
				}
			}
		}
		return seen;
	}

	static void visit(BitSet seen, ArrayDeque<int[]> queue, int x, int y, int z) {
		if (in(x, y, z) && !seen.get(idx(x, y, z))) {
			seen.set(idx(x, y, z));
			queue.add(new int[] {x, y, z});
		}
	}

	static boolean any(BitSet seen, int cx, int cz, int half, int y) {
		for (int x = cx - half; x <= cx + half; x++) {
			for (int z = cz - half; z <= cz + half; z++) {
				if (in(x, y, z) && seen.get(idx(x, y, z))) {
					return true;
				}
			}
		}
		return false;
	}

	static void draw(String path) throws Exception {
		int scale = 3;
		BufferedImage img = new BufferedImage(W * scale, W * scale, BufferedImage.TYPE_INT_RGB);
		for (int x = X0; x < X0 + W; x++) {
			for (int z = Z0; z < Z0 + W; z++) {
				int y = Y0 + H - 1;
				while (y > Y0 && get(x, y, z) == AIR) {
					y--;
				}
				int shade = Math.max(0, Math.min(255, (y - 40) * 3));
				int rgb = switch (get(x, y, z)) {
					case WATER -> 0x3060c0;
					case STAIR -> 0xffaa00;
					case TORCH, LANTERN -> 0xffff00;
					case SLAB, FENCE, HATCH -> 0x8b5a2b;
					default -> shade << 16 | shade << 8 | shade;
				};
				for (int i = 0; i < scale; i++) {
					for (int j = 0; j < scale; j++) {
						img.setRGB((x - X0) * scale + i, (z - Z0) * scale + j, rgb);
					}
				}
			}
		}
		ImageIO.write(img, "png", new File(path));
	}
}
