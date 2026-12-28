package com.jaymospowers.client.wreaths;

import com.jaymospowers.wreaths.SigilWreath;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * A sigil wreath's shapes, and how its suit comes together: the wreath itself ({@link #sigil}, cells of a 25 by 25 grid) and its suit
 * ({@link #texels}, a skin of single pixels over the body and limbs, with shoulders and trims of its own for each element). Nothing here is
 * on the head: a suit is only ever the suit.
 *
 * <p>Everything is in pixels with the feet at 0, y up, x to the wearer's left and z out in front; {@link #PIVOTS} are the bones' own.
 * Where a pixel is while the suit forms is worked out from the clock alone ({@link #move}), so everyone sees the same.
 */
final class WreathSuitMesh {
	/** The bones a suit is on, and where each turns. */
	static final int BODY = 0, RIGHT_ARM = 1, LEFT_ARM = 2, RIGHT_LEG = 3, LEFT_LEG = 4, BONES = 5;
	static final float[][] PIVOTS = {{0, 24, 0}, {-5, 22, 0}, {5, 22, 0}, {-2, 12, 0}, {2, 12, 0}};
	/** Each bone's box: from, then size. */
	static final float[][] LIMBS = {{-4, 12, -2, 8, 12, 4}, {-8, 12, -2, 4, 12, 4}, {4, 12, -2, 4, 12, 4}, {-4, 0, -2, 4, 12, 4}, {0, 0, -2, 4, 12, 4}};
	/** How far off the skin the suit sits: over a skin's own second layer. */
	static final float OFF = 0.45F;
	/** Where the wreath hangs (the middle of the chest, before it). */
	static final float CHEST_Y = 20.0F, CHEST_Z = 3.5F;
	/** How wide a slim arm is against a wide one. */
	private static final float SLIM = 0.75F;
	/** By when (seconds) every shoulder and trim has started in. */
	private static final float LAST = 1.55F;
	private static final float TAU = Mth.TWO_PI;

	/** Each wreath's four tones, deep to white, and the mark in its middle (nine rows of nine). */
	private record Look(int[] tones, String... mark) {
	}

	private static final Look[] LOOKS = {
		new Look(new int[] {0x0F3D1F, 0x2F9A4A, 0x7FE08A, 0xE8FFE2},
			"....1....", "...111...", "...1.1...", "..11.11..", "..1...1..", ".11.1.11.", ".1.111.1.", "111111111", "........."),
		new Look(new int[] {0x0D3566, 0x2B86E0, 0x7CC6FF, 0xEAFAFF},
			"....1....", "....1....", "...111...", "...1.1...", "..11.11..", "..1...1..", "..1..11..", "..11111..", "...111..."),
		new Look(new int[] {0x5A0D08, 0xD8321F, 0xFF9A3A, 0xFFF3C4},
			"....1....", "...11....", "...111...", "..1111.1.", "..11.111.", ".11...11.", ".11.1.11.", "..11111..", "...111..."),
		new Look(new int[] {0x5C4300, 0xE8B41C, 0xFFE66B, 0xFFFFF0},
			".....11..", "....11...", "...11....", "..11111..", "....11...", "...11....", "..11.....", "..1......", "........."),
		new Look(new int[] {0x4D1503, 0xC2500F, 0xFF8A3C, 0xFFE0BD},
			".1.....1.", ".11...11.", ".111.111.", "..11111..", "...1.1...", "...111...", "....1....", "....1....", "........."),
		new Look(new int[] {0x1C1F66, 0x5560E6, 0xA5B0FF, 0xF3F4FF},
			"..11111..", ".1.....1.", "1..111..1", "1.1...1.1", "1.1.1.1.1", "1.1.11..1", "1..1...1.", ".1...11..", "..111...."),
		new Look(new int[] {0x3A1A63, 0x9A55E0, 0xD3A8FF, 0xFBF3FF},
			"....1....", ".1..1..1.", "..1.1.1..", "...111...", "111111111", "...111...", "..1.1.1..", ".1..1..1.", "....1...."),
		new Look(new int[] {0x101015, 0x3D3947, 0x8A8399, 0xE6DEFA},
			"..11111..", ".111..11.", "111....11", "11.....11", "11.....11", "11.....11", "111....11", ".111..11.", "..11111.."),
		new Look(new int[] {0x8A7440, 0xE8CF8A, 0xFFF2C9, 0xFFFFFF},
			"....1....", ".1..1..1.", "..1...1..", "...111...", "1.11111.1", "..11111..", "111111111", ".........", "..11111.."),
	};

	/** What each suit adds on its right side, mirrored on the left: the bone, then from and size. */
	private static final float[][][] TRIMS = {
		// earth: slabs on the shoulders and forearms, a greave
		{{1, -9.4F, 20.5F, -3, 5.4F, 4.6F, 6}, {1, -9, 14, -2.8F, 1.6F, 4, 5.6F}, {3, -4.6F, 4.5F, 1.6F, 4.8F, 3, 1.8F}},
		// water: rounded shoulders, fins down the arms, one at the calf
		{{1, -9.2F, 21.5F, -2.8F, 5.2F, 3, 5.6F}, {1, -10.6F, 14, -1.2F, 2, 6, 1}, {1, -11.8F, 16, -1, 1.4F, 5, 0.8F}, {3, -5.2F, 2, -3.6F, 1, 5, 1.4F}},
		// fire: shoulders with tongues of flame standing on them
		{{1, -9.2F, 21.5F, -2.6F, 5, 3, 5.2F}, {1, -9.8F, 24, -1.4F, 2, 3.4F, 2.4F}, {1, -8, 24.4F, -1, 1.6F, 2.2F, 1.8F}},
		// lightning: forks out from the shoulders
		{{1, -10.6F, 22.6F, -1.6F, 6, 1.8F, 3.2F}, {1, -12.4F, 24, -1, 2.4F, 1.6F, 2}, {1, -13.4F, 25.4F, -0.6F, 1.4F, 2.8F, 1.2F}},
		// blood: thorns
		{{1, -9.2F, 21.8F, -2.6F, 5, 2.6F, 5.2F}, {1, -10.4F, 24.2F, -0.6F, 1.2F, 2.6F, 1.2F}, {1, -8, 24.4F, -0.6F, 1.2F, 3.6F, 1.2F},
			{1, -9.8F, 16, -0.5F, 1.6F, 1, 1}, {1, -9.8F, 13, -0.5F, 1.6F, 1, 1}, {3, -5.4F, 6, -0.5F, 1.4F, 1, 1}},
		// air: thin shoulders, and feathers of wind off the back
		{{1, -9, 22.4F, -2.4F, 4.8F, 1.8F, 4.8F}, {0, -7, 20, -4.6F, 4, 1.4F, 1}, {0, -10.5F, 21.4F, -5, 4.4F, 1.4F, 1}, {0, -13.5F, 23, -5.4F, 3.8F, 1.4F, 1},
			{0, -6, 17, -4.6F, 3.4F, 1.2F, 0.8F}, {0, -9, 16, -5, 3.4F, 1.2F, 0.8F}},
		// ice: crystals off the shoulders and elbows
		{{1, -9.2F, 21.4F, -2.6F, 5, 3, 5.2F}, {1, -9.6F, 24, -1.8F, 2, 4.6F, 2}, {1, -7.4F, 24, -0.4F, 1.8F, 3, 1.8F}, {1, -10, 17, -1, 1.6F, 3.6F, 2}},
		// death: shoulders, and tatters hanging off the arms, the back and the legs
		{{1, -9.2F, 21.6F, -2.8F, 5, 2.8F, 5.6F}, {1, -9.8F, 17, -2.4F, 1, 4.6F, 1.6F}, {1, -9.6F, 15.4F, 0.8F, 1, 6, 1.4F},
			{0, -3.8F, 6, -3.4F, 2.4F, 6.4F, 0.8F}, {0, -1.4F, 4, -3.4F, 1.4F, 8.4F, 0.8F}, {3, -4.8F, 7, -1, 1, 5, 2}},
		// restoration: shoulders with a small rise to them
		{{1, -9.2F, 21.8F, -2.6F, 5, 2.6F, 5.2F}, {1, -9.6F, 24.4F, -0.8F, 3, 1, 1.6F}},
	};

	/** One cell of the wreath: its place from the middle, its tone, how far round it is (0-1), and whether it's the mark (which doesn't turn). */
	record Cell(int x, int y, int tone, float round, boolean mark) {
	}

	/** One pixel of a suit, or of a trim. */
	static final class Texel {
		/** Its corners (x, y, z each), the way it faces, and its middle. */
		final float[] at;
		final float nx, ny, nz, cx, cy, cz;
		final int bone, tone;
		/** Which trim it's part of, or -1. */
		final int trim;
		/** The piece it comes in with: that piece's middle, when it starts in and over how long (seconds), and two numbers of its own. */
		float mx, my, mz, start, over, one, two;

		Texel(float[] at, float nx, float ny, float nz, int bone, int tone, int trim) {
			this.at = at;
			this.nx = nx;
			this.ny = ny;
			this.nz = nz;
			this.bone = bone;
			this.tone = tone;
			this.trim = trim;
			this.cx = (at[0] + at[3] + at[6] + at[9]) / 4.0F;
			this.cy = (at[1] + at[4] + at[7] + at[10]) / 4.0F;
			this.cz = (at[2] + at[5] + at[8] + at[11]) / 4.0F;
		}
	}

	/** Where a texel's piece is just now: moved by this, this much of its size, turned round the body this far, and how white-hot. */
	static final class Move {
		float x, y, z, size, turn, hot;
	}

	private interface Paint {
		/** The tone at {@code u} across and {@code v} down a face {@code w} wide, or -1 for none. */
		int at(int face, int u, int v, int w, int h);
	}

	private static final Texel[][] SUITS = new Texel[SigilWreath.values().length * 2][];
	private static final Cell[][] SIGILS = new Cell[SigilWreath.values().length][];

	private WreathSuitMesh() {
	}

	static int[] tones(SigilWreath wreath) {
		return LOOKS[wreath.ordinal()].tones;
	}

	private static float unit(double n) {
		double s = Math.sin(n * 127.1 + 31.7) * 43758.5453;
		return (float) (s - Math.floor(s));
	}

	private static float share(float x) {
		return Mth.clamp(x, 0.0F, 1.0F);
	}

	// ---- the wreath ---------------------------------------------------------------------------------------------------

	static Cell[] sigil(SigilWreath wreath) {
		Cell[] made = SIGILS[wreath.ordinal()];
		if (made == null) {
			SIGILS[wreath.ordinal()] = made = weave(wreath);
		}
		return made;
	}

	private static Cell[] weave(SigilWreath wreath) {
		List<Cell> cells = new ArrayList<>();
		for (int y = -12; y <= 12; y++) {
			for (int x = -12; x <= 12; x++) {
				int tone = border(wreath, (float) Math.hypot(x, y), (float) (Math.atan2(y, x) + Math.PI));
				if (tone > 0) {
					cells.add(cell(x, -y, tone, false));
				}
			}
		}
		String[] mark = LOOKS[wreath.ordinal()].mark;
		for (int y = 0; y < mark.length; y++) {
			for (int x = 0; x < mark[y].length(); x++) {
				if (mark[y].charAt(x) == '1') {
					cells.add(cell(x - 4, 4 - y, 3, true));
				}
			}
		}
		return cells.toArray(Cell[]::new);
	}

	private static Cell cell(int x, int y, int tone, boolean mark) {
		return new Cell(x, y, tone, Mth.frac((float) (Math.atan2(x, y) / TAU) + 1.0F), mark);
	}

	/** The tone of the wreath's border {@code r} out from its middle at angle {@code a}, or 0 for nothing there. */
	private static int border(SigilWreath wreath, float r, float a) {
		switch (wreath) {
			case RESOLVE -> {
				// leaves
				float l = Mth.frac(a * 11 / TAU), off = Math.abs(r - 9.2F);
				return off < 2.7F * Mth.sin(Mth.PI * l) ? off < 0.6F ? 3 : l < 0.4F ? 1 : 2 : 0;
			}
			case HOPE -> {
				// two waves plaited
				float wave = 1.9F * Mth.sin(a * 6);
				return Math.abs(r - 9.2F - wave) < 0.85F ? 3 : Math.abs(r - 9.2F + wave) < 0.95F ? 1 : 0;
			}
			case WRATH -> {
				// tongues of flame
				float l = Mth.frac(a * 10 / TAU), top = 8.6F + 3.6F * (float) Math.pow(1.0F - l, 1.4);
				return r > 7.4F && r < top ? r < 8.6F ? 3 : r < top - 1.2F ? 2 : 1 : 0;
			}
			case DREAD -> {
				// a jagged ring
				float off = Math.abs(r - 7.4F - 4.0F * Math.abs(Mth.frac(a * 9 / TAU) * 2.0F - 1.0F));
				return off < 0.85F ? 3 : off < 1.6F ? 1 : 0;
			}
			case AVARICE -> {
				// a bramble, thorned out and in
				float l = Math.abs(Mth.frac(a * 12 / TAU) - 0.5F);
				boolean out = Mth.floor(a * 12 / TAU) % 2 != 0;
				if (r > 8.1F && r < 9.7F) {
					return r < 8.9F ? 2 : 1;
				}
				return l < 0.2F * share(out ? (12.6F - r) / 3.0F : (r - 5.6F) / 3.0F) && (out ? r > 9.0F : r < 9.0F) ? 3 : 0;
			}
			case MERCY -> {
				// three arms of a wind
				float l = Mth.frac(a * 3 / TAU);
				return Math.abs(r - 6.9F - 4.8F * l) < 1.5F * (0.35F + l * 0.75F) ? l > 0.7F ? 3 : l > 0.35F ? 2 : 1 : 0;
			}
			case DEVOTION -> {
				// a six-sided crystal, a spike at each corner
				float third = Mth.PI / 3.0F, side = (a + Mth.PI / 6.0F) % third - Mth.PI / 6.0F, corner = Math.abs(a % third - Mth.PI / 6.0F);
				if (r > 8.0F && r < 12.4F && corner * r < (12.6F - r) * 0.55F) {
					return 3;
				}
				return Math.abs(r * Mth.cos(side) - 8.1F) < 0.75F ? 2 : 0;
			}
			case ECLIPSE -> {
				// a broken ring, crumbling outward
				if (r >= 9.6F) {
					return r < 9.6F + 3.0F * unit(Mth.floor(a * 26 / TAU) + 9) ? 1 : 0;
				}
				return r > 7.6F && unit(Mth.floor(a * 9 / TAU) + 4) > 0.22F ? r < 8.5F ? 2 : 1 : 0;
			}
			case DAWN -> {
				// rays off a ring
				boolean out = Mth.floor(a * 16 / TAU) % 2 != 0;
				if (r > 7.4F && r < 8.7F) {
					return 3;
				}
				return r > 9.3F && r < (out ? 12.4F : 10.8F) && Math.abs(Mth.frac(a * 16 / TAU) - 0.5F) < 0.26F ? 2 : 0;
			}
		}
		return 0;
	}

	// ---- the suit -----------------------------------------------------------------------------------------------------

	static Texel[] texels(SigilWreath wreath, boolean slim) {
		int key = wreath.ordinal() * 2 + (slim ? 1 : 0);
		Texel[] made = SUITS[key];
		if (made == null) {
			SUITS[key] = made = build(wreath, slim);
		}
		return made;
	}

	private static Texel[] build(SigilWreath wreath, boolean slim) {
		List<Texel> all = new ArrayList<>();
		for (int bone = 0; bone < BONES; bone++) {
			float[] b = LIMBS[bone];
			box(all, bone, b[0], b[1], b[2], b[3], b[4], b[5], OFF, bone == BODY ? WreathSuitMesh::torso : bone <= LEFT_ARM ? WreathSuitMesh::arm : WreathSuitMesh::leg, -1);
		}
		int trim = 0;
		for (float[] t : TRIMS[wreath.ordinal()]) {
			int bone = (int) t[0];
			box(all, bone, t[1], t[2], t[3], t[4], t[5], t[6], 0.0F, WreathSuitMesh::edged, trim++);
			box(all, bone == BODY ? BODY : bone + 1, -t[1] - t[4], t[2], t[3], t[4], t[5], t[6], 0.0F, WreathSuitMesh::edged, trim++);
		}
		time(wreath, all);
		if (slim) {
			all.forEach(WreathSuitMesh::narrow);
		}
		return all.toArray(Texel[]::new);
	}

	/** The faces, in order: front, back, left, right, top, bottom. */
	private static final float[][] FACES = {{0, 0, 1}, {0, 0, -1}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

	private static void box(List<Texel> to, int bone, float x, float y, float z, float w, float h, float d, float off, Paint paint, int trim) {
		float x0 = x - off, x1 = x + w + off, y0 = y - off, y1 = y + h + off, z0 = z - off, z1 = z + d + off;
		for (int face = 0; face < 6; face++) {
			float across = face < 2 ? w : face < 4 ? d : w, down = face < 4 ? h : d;
			int us = Mth.ceil(across), vs = Mth.ceil(down);
			for (int v = 0; v < vs; v++) {
				for (int u = 0; u < us; u++) {
					int tone = paint.at(face, u, v, us, vs);
					if (tone < 0) {
						continue;
					}
					float[] at = new float[12];
					for (int i = 0; i < 4; i++) {
						float a = Math.min((u + (i == 1 || i == 2 ? 1 : 0)) / across, 1.0F), b = Math.min((v + (i > 1 ? 1 : 0)) / down, 1.0F);
						at[i * 3] = switch (face) {
							case 1 -> Mth.lerp(a, x1, x0);
							case 2 -> x1;
							case 3 -> x0;
							default -> Mth.lerp(a, x0, x1);
						};
						at[i * 3 + 1] = face == 4 ? y1 : face == 5 ? y0 : Mth.lerp(b, y1, y0);
						at[i * 3 + 2] = switch (face) {
							case 0 -> z1;
							case 1 -> z0;
							case 2 -> Mth.lerp(a, z1, z0);
							case 3 -> Mth.lerp(a, z0, z1);
							case 4 -> Mth.lerp(b, z0, z1);
							default -> Mth.lerp(b, z1, z0);
						};
					}
					to.add(new Texel(at, FACES[face][0], FACES[face][1], FACES[face][2], bone, tone, trim));
				}
			}
		}
	}

	private static int torso(int face, int u, int v, int w, int h) {
		if (face > 3) {
			return 1;
		}
		if (face > 1) {
			return v == 11 ? 2 : v % 4 == 3 ? 0 : 1;
		}
		float m = Math.abs(u - 3.5F);
		if (v == 0) {
			return m > 2.0F ? 2 : -1;
		}
		if (v < 7) {
			return face == 0 && Math.round(m) == Math.round(6.4F - v) ? 3 : v == 6 ? 2 : m > 3.0F ? 2 : 1;
		}
		if (v == 7) {
			return 0;
		}
		return v == 11 ? 1 : v == 10 ? m < 1.0F ? 3 : 2 : m < 1.0F ? 0 : v == 8 ? 2 : 1;
	}

	private static int arm(int face, int u, int v, int w, int h) {
		if (face > 3) {
			return 1;
		}
		return v < 3 ? 1 : v == 3 ? 2 : v < 6 ? 0 : v == 6 ? 3 : v == 11 || u == 0 || u == w - 1 ? 2 : 1;
	}

	private static int leg(int face, int u, int v, int w, int h) {
		if (face > 3) {
			return 1;
		}
		if (v < 4) {
			return u == 0 || u == w - 1 ? 2 : 1;
		}
		return switch (v) {
			case 4, 7 -> 0;
			case 5 -> face == 0 ? 3 : 1;
			case 6 -> face == 0 ? 2 : 1;
			case 8 -> face == 0 && u > 0 && u < w - 1 ? 1 : 2;
			case 11 -> 2;
			default -> 1;
		};
	}

	private static int edged(int face, int u, int v, int w, int h) {
		return v == 0 ? 3 : u == 0 || u == w - 1 || v == h - 1 ? 2 : 1;
	}

	/** Draws an arm's pixels in to a slim arm's width, from the shoulder's inner side. */
	private static void narrow(Texel t) {
		if (t.bone != RIGHT_ARM && t.bone != LEFT_ARM) {
			return;
		}
		float inner = t.bone == RIGHT_ARM ? -4.0F : 4.0F;
		for (int i = 0; i < 12; i += 3) {
			t.at[i] = inner + (t.at[i] - inner) * SLIM;
		}
		t.mx = inner + (t.mx - inner) * SLIM;
	}

	/** Gathers the pixels into the pieces they come in as (slabs of earth, facets of ice, single drops of water), and times each. */
	private static void time(SigilWreath wreath, List<Texel> all) {
		int piece = switch (wreath) {
			case RESOLVE, DREAD -> 4;
			case DEVOTION -> 3;
			case MERCY -> 2;
			default -> 1;
		};
		Map<String, List<Texel>> pieces = new LinkedHashMap<>();
		for (Texel t : all) {
			String key = t.trim >= 0 ? "trim" + t.trim : t.bone + "/" + t.nx + "/" + t.ny + "/" + t.nz + "/" + Mth.floor((t.cx + 0.01F) / piece) + "/"
				+ Mth.floor((t.cy + 0.01F) / piece) + "/" + Mth.floor((t.cz + 0.01F) / piece);
			pieces.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
		}
		int n = 0;
		for (List<Texel> group : pieces.values()) {
			float mx = 0.0F, my = 0.0F, mz = 0.0F;
			for (Texel t : group) {
				mx += t.cx / group.size();
				my += t.cy / group.size();
				mz += t.cz / group.size();
			}
			float one = unit(++n + wreath.ordinal() * 77), two = unit(n * 3.3 + wreath.ordinal());
			float far = (float) Math.sqrt(mx * mx + (my - CHEST_Y) * (my - CHEST_Y) + (mz - 2.5F) * (mz - 2.5F)) / 22.0F, high = my / 25.0F;
			float start, over = 0.35F;
			switch (wreath) {
				case RESOLVE -> {
					start = high * 1.5F + one * 0.14F;
					over = 0.42F;
				}
				case HOPE -> {
					start = far * 1.6F + 0.13F * Mth.sin(mx * 0.8F + my * 0.6F);
					over = 0.4F;
				}
				case WRATH -> {
					start = far * 1.2F + one * 0.5F;
					over = 0.2F;
				}
				case DREAD -> {
					// (WreathFx.STRIKES, in seconds: the body, right arm, left leg, left arm, right leg)
					start = switch (group.get(0).bone) {
						case BODY -> 0.0F;
						case RIGHT_ARM -> 0.35F;
						case LEFT_LEG -> 0.7F;
						case LEFT_ARM -> 1.05F;
						default -> 1.4F;
					};
					over = 0.04F;
				}
				case AVARICE -> {
					// the veins first, the plates between them after
					boolean vein = Math.abs(Mth.sin(mx * 1.1F + my * 0.7F + mz * 0.9F + Mth.sin(my * 0.5F) * 2.0F)) < 0.34F;
					start = far * 1.1F + (vein ? 0.0F : 0.7F + one * 0.3F);
				}
				case MERCY -> {
					start = (1.0F - high) * 0.95F + one * 0.25F;
					over = 0.95F;
				}
				case DEVOTION -> {
					start = far * 1.4F + one * 0.2F;
					over = 0.3F;
				}
				case ECLIPSE -> {
					start = one * 1.1F;
					over = 1.0F;
				}
				default -> {
					start = high * 1.6F;
					over = 0.2F;
				}
			}
			if (group.get(0).trim >= 0 && (wreath == SigilWreath.AVARICE || wreath == SigilWreath.DEVOTION || wreath == SigilWreath.ECLIPSE || wreath == SigilWreath.WRATH)) {
				start = LAST + one * 0.3F;
				over = 0.4F;
			}
			for (Texel t : group) {
				t.mx = mx;
				t.my = my;
				t.mz = mz;
				t.start = start;
				t.over = over;
				t.one = one;
				t.two = two;
			}
		}
	}

	/** Where {@code t} is {@code clock} seconds into the suit's forming, into {@code to}; null while it hasn't started in. */
	static @Nullable Move move(SigilWreath wreath, Texel t, float clock, Move to) {
		float age = clock - t.start;
		if (age < 0.0F) {
			return null;
		}
		float p = share(age / t.over), left = 1.0F - p;
		to.x = to.y = to.z = to.turn = to.hot = 0.0F;
		to.size = 1.0F;
		switch (wreath) {
			case RESOLVE -> {
				float k = 1.0F - past(p);
				to.x = t.mx * 0.8F * k;
				to.y = (-t.my - 2.0F) * k;
				to.z = t.mz * 1.6F * k;
				to.hot = p == 1.0F ? 0.7F * share(1.0F - (age - t.over) / 0.25F) : 0.0F;
			}
			case HOPE -> {
				float k = left * left * left;
				to.x = -t.mx * 0.22F * k + t.nx * 1.6F * k;
				to.y = (CHEST_Y - t.my) * 0.22F * k + 0.7F * Mth.sin(age * 9.0F + t.mx) * k;
				to.z = t.nz * 1.8F * k;
				to.hot = share(1.0F - age / 0.45F) * 1.1F;
			}
			case WRATH -> {
				to.size = 0.4F + 0.6F * p;
				to.y = 0.5F * Mth.sin(age * 20.0F + t.one * 9.0F) * share(1.0F - age / 0.5F);
				to.hot = share(1.0F - age / 0.6F) * 1.25F;
			}
			case DREAD -> {
				if (age < 0.16F && Mth.frac(age * 18.0F) > 0.6F) {
					return null;
				}
				to.hot = share(1.0F - age / 0.38F) * 1.5F;
			}
			case AVARICE -> {
				if (t.trim >= 0) {
					to.size = 1.0F - left * left * left;
					to.x = (Math.signum(t.mx) * 6.0F - t.mx) * 0.4F * left;
					to.y = -1.5F * left;
				} else {
					to.size = 0.3F + 0.7F * p;
				}
				to.hot = share(1.0F - age / 0.4F) * 0.8F;
			}
			case MERCY -> {
				float k = left * left * left;
				to.turn = k * 5.2F;
				to.x = t.mx * k * 2.3F;
				to.y = k * 7.0F * Mth.sin(t.one * 6.0F);
				to.z = t.mz * (0.5F + k * 3.45F) * k;
				to.size = share(p * 3.0F);
				to.hot = k * 0.8F;
			}
			case DEVOTION -> {
				to.size = past(p);
				to.x = t.nx * 2.6F * left;
				to.y = t.ny * 2.6F * left;
				to.z = t.nz * 2.6F * left;
				to.hot = Math.max(share(1.0F - age / 0.5F) * 0.8F, clock > 2.05F ? share(1.0F - (clock - 2.05F) / 0.3F) * 0.9F : 0.0F);
			}
			case ECLIPSE -> {
				float k = left * left, a = t.one * TAU + k * 2.0F;
				to.x = Mth.cos(a) * 17.0F * k;
				to.y = (t.two * 16.0F - 5.0F) * k;
				to.z = Mth.sin(a) * 17.0F * k;
				to.size = share(p * 2.0F) * (0.6F + 0.4F * p);
			}
			case DAWN -> to.hot = share(1.0F - age / 0.5F) * 1.4F;
		}
		return to;
	}

	/** 0 to 1, a little past it and back. */
	private static float past(float p) {
		float q = p - 1.0F;
		return 1.0F + 2.4F * q * q * q + 1.4F * q * q;
	}
}
