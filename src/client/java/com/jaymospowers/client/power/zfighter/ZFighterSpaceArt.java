package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.power.zfighter.sky.HighSkyClient;
import com.jaymospowers.client.power.zfighter.sky.HomeMapClient;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * (0.18.6) The pixel-art bodies of the star map and the flight screen: the sun, Home, the worlds the pod flies to and the Maw. A
 * world is drawn as a grid of square cells (bigger cells for a bigger world, so it keeps the blocky look), lit from the sun's side,
 * each with its own surface: Home's seas and land, the moon's craters, Rustfall's rust bands, Glacia's ice cracks, Cinder's lava,
 * the Verdant World's forests, the blue giant's cloud bands and its ring. The Maw is a world broken into pieces that have drifted apart round a smouldering heart, one piece
 * gone, its rubble hanging round it.
 */
final class ZFighterSpaceArt {
	/** How many cells across a world is drawn at most (above that the cells grow). */
	static final int CELLS = 28;

	private ZFighterSpaceArt() {
	}

	/** A world's look: its main colour, its second colour (land, craters, bands...), and how much of the second it shows. */
	record Look(int main, int second, int share, int shadow) {
	}

	static Look look(int index) {
		if (index == ZFighterSpace.HOME_INDEX) {
			return new Look(0xFF2F6FCF, 0xFF4E9E3E, 42, 0xFF0E1E3A);
		}
		return switch (index) {
			case ZFighterSpace.MOON -> new Look(0xFFB4B4B0, 0xFF85857F, 26, 0xFF2A2A2A);
			case ZFighterSpace.RUSTFALL -> new Look(0xFFB4492A, 0xFF7A2C18, 40, 0xFF2A0D06);
			case ZFighterSpace.GLACIA -> new Look(0xFFD8ECF6, 0xFF8FBFDC, 22, 0xFF26384A);
			case ZFighterSpace.CINDER -> new Look(0xFF3A2A26, 0xFFFF7A1E, 30, 0xFF120A08);
			case ZFighterSpace.VERDANT -> new Look(0xFF4FB84A, 0xFF2D7A2E, 45, 0xFF0E2A10);
			case ZFighterSpace.GIANT -> new Look(0xFF5A8FDA, 0xFF3563B0, 50, 0xFF0C1A38);
			// the Black Reef: black living stone, split red over the star it ate
			case ZFighterSpace.REEF -> new Look(0xFF1C1822, 0xFFC03A20, 14, 0xFF08060A);
			// Dimmet: a dark ball, and you'd not know it was there
			case ZFighterSpace.DIMMET -> new Look(0xFF17161C, 0xFF22202A, 30, 0xFF060608);
			// Solmere: one pale land in a carved blue sea
			case ZFighterSpace.SOLMERE -> new Look(0xFF2A7FB0, 0xFFE8DFC0, 34, 0xFF0A1E30);
			// the Far Shore's: burning and frozen, all sea, green and red, glass, hide and bone, iron
			case ZFighterSpace.HALFDAY -> new Look(0xFFD0682C, 0xFF9CC4E0, 45, 0xFF1C1420);
			case ZFighterSpace.FATHOM -> new Look(0xFF15566A, 0xFF3F7A3A, 24, 0xFF061C26);
			case ZFighterSpace.TWAIN -> new Look(0xFF5E9A48, 0xFFB45A34, 50, 0xFF1A2412);
			case ZFighterSpace.CULLET -> new Look(0xFFE2D6B0, 0xFF9FE8EC, 34, 0xFF3A3A40);
			case ZFighterSpace.LONGBONE -> new Look(0xFF7A4E3A, 0xFFE8DEC4, 24, 0xFF26120E);
			case ZFighterSpace.WORKS -> new Look(0xFF3A3638, 0xFFE07A2C, 16, 0xFF0C0A0C);
			// the other Overworlds: our own, gone another way
			case ZFighterSpace.HUSH -> new Look(0xFF2F7FA8, 0xFF3F8A34, 52, 0xFF0C2430);
			case ZFighterSpace.WROTH -> new Look(0xFF6E1418, 0xFF4A4044, 44, 0xFF1A0608);
			case ZFighterSpace.SPARED -> new Look(0xFF2A66A4, 0xFF6A8242, 42, 0xFF0E1E3A);
			default -> new Look(0xFF606060, 0xFF404040, 20, 0xFF101010);
		};
	}

	/** A world: the disc at ({@code cx}, {@code cy}) of radius {@code r}, lit from ({@code lightX}, {@code lightY}). */
	static void world(GuiGraphicsExtractor graphics, int index, float cx, float cy, float r, float lightX, float lightY) {
		com.jaymospowers.power.zfighter.outer.OuterWorld outer = com.jaymospowers.power.zfighter.outer.OuterWorld.of(index);
		if (outer != null) {
			outer(graphics, outer, cx, cy, r);
			return;
		}
		if (index == ZFighterSpace.MAW) {
			maw(graphics, cx, cy, r, lightX, lightY, System.currentTimeMillis() / 1000.0F);
			return;
		}
		if (index == ZFighterSpace.GIANT) {
			// the far half of the ring goes behind the giant
			giantRing(graphics, cx, cy, r, false);
		}
		Look look = look(index);
		int cells = Math.max(3, Math.min(CELLS, Math.round(r * 2.0F)));
		float cell = r * 2.0F / cells;
		float lx = lightX - cx, ly = lightY - cy;
		float ll = (float)Math.sqrt(lx * lx + ly * ly);
		if (ll > 0.001F) {
			lx /= ll;
			ly /= ll;
		}
		int seed = index * 7919 + 13;
		for (int i = 0; i < cells; i++) {
			for (int j = 0; j < cells; j++) {
				float px = (i + 0.5F) / cells * 2.0F - 1.0F;
				float py = (j + 0.5F) / cells * 2.0F - 1.0F;
				float d = px * px + py * py;
				if (d > 1.0F) {
					continue;
				}
				int real = index == ZFighterSpace.HOME_INDEX ? HomeMapClient.look(px, py) : index == ZFighterSpace.SOLMERE ? HighSkyClient.solmere(px, py) : 0;
				// Solmere wears the picture it has in the sky, and
				// (Dege's picks) home shows its real land once its map has come, seen from above
				int colour = real != 0 ? real : pattern(index, i * CELLS / cells, j * CELLS / cells, seed) ? look.second() : look.main();
				// lit side, a soft rim, and the night side
				float light = px * lx + py * ly;
				if (light < -0.25F) {
					colour = blend(colour, look.shadow(), 0.78F);
				} else if (light < 0.05F) {
					colour = blend(colour, look.shadow(), 0.45F);
				} else if (light > 0.6F && d < 0.7F) {
					colour = blend(colour, 0xFFFFFFFF, 0.12F);
				}
				int x0 = Math.round(cx - r + i * cell), y0 = Math.round(cy - r + j * cell);
				int x1 = Math.round(cx - r + (i + 1) * cell), y1 = Math.round(cy - r + (j + 1) * cell);
				graphics.fill(x0, y0, Math.max(x0 + 1, x1), Math.max(y0 + 1, y1), colour);
			}
		}
		if (index == ZFighterSpace.HOME_INDEX || index == ZFighterSpace.VERDANT) {
			// a thin air glow
			ring(graphics, cx, cy, r + Math.max(1.0F, cell * 0.6F), 0x553F9FFF, Math.max(1, Math.round(cell * 0.6F)));
		}
		if (index == ZFighterSpace.GIANT) {
			giantRing(graphics, cx, cy, r, true);
		}
	}

	/** How wide and how open the blue giant's ring is (shares of its radius), and how far it leans (radians). */
	static final float GIANT_RING_WIDE = 1.45F, GIANT_RING_OPEN = 0.36F, GIANT_RING_LEAN = -0.35F;

	/** One half of the blue giant's ring: the near half (in front of the giant) or the far half (behind it). */
	private static void giantRing(GuiGraphicsExtractor graphics, float cx, float cy, float r, boolean near) {
		int steps = Math.max(32, Math.round(r * 12.0F));
		int width = Math.max(1, Math.round(r / 9.0F));
		float c = (float)Math.cos(GIANT_RING_LEAN), s = (float)Math.sin(GIANT_RING_LEAN);
		for (int k = 0; k < steps; k++) {
			double a = Math.PI * 2.0 * k / steps;
			float sin = (float)Math.sin(a);
			if (sin > 0.0F != near) {
				continue;
			}
			float x = (float)Math.cos(a) * r * GIANT_RING_WIDE, y = sin * r * GIANT_RING_OPEN;
			int px = Math.round(cx + x * c - y * s), py = Math.round(cy + x * s + y * c);
			graphics.fill(px, py, px + width, py + width, k % 5 == 0 ? 0xFF9FB0C4 : 0xFFD6E2EE);
		}
	}

	/** Whether cell (i, j) of a world shows its second colour. */
	private static boolean pattern(int index, int i, int j, int seed) {
		return switch (index) {
			// bands across the world, broken up
			// night to one side, noon to the other; one land over, one under; ribs
			case ZFighterSpace.HALFDAY -> i < CELLS / 2 + hash(0, j, seed) % 3 - 1;
			case ZFighterSpace.TWAIN -> j > CELLS / 2;
			case ZFighterSpace.LONGBONE -> i % 5 == 0;
			case ZFighterSpace.RUSTFALL -> ((j / 3) % 2 == 0) != (hash(i / 4, j, seed) % 100 < 18);
			// cracks: thin crossing lines
			case ZFighterSpace.GLACIA -> (i + j * 2 + seed) % 9 == 0 || (i * 3 - j + seed) % 11 == 0;
			// craters: small round clusters
			case ZFighterSpace.MOON -> hash(i / 3, j / 3, seed) % 100 < 26 && hash(i, j, seed) % 3 != 0;
			// cloud bands across the giant, wavering
			case ZFighterSpace.GIANT -> ((j + (hash(i / 5, j / 4, seed) % 3)) / 3) % 2 == 0;
			// split: a long crack down it, and one off that
			case ZFighterSpace.REEF -> i == 8 + j / 2 + hash(0, j / 2, seed) % 3 || j > 13 && i == 27 - j / 2 - hash(1, j / 2, seed) % 3;
			// blobs of land, lava or forest at a coarse scale
			default -> smooth(i, j, seed) < look(index).share();
		};
	}

	/** A coarse blobby noise from 0 to 99. */
	private static int smooth(int i, int j, int seed) {
		int a = hash(i / 4, j / 4, seed) % 100, b = hash((i + 2) / 4, j / 4, seed) % 100, c = hash(i / 4, (j + 2) / 4, seed) % 100;
		return (a * 2 + b + c) / 4;
	}

	static int hash(int x, int y, int seed) {
		int h = x * 374761393 + y * 668265263 + seed * 982451653;
		h = (h ^ (h >>> 13)) * 1274126177;
		return (h ^ (h >>> 16)) & 0x7FFFFFFF;
	}

	/** The sun, with its glow. */
	static void sun(GuiGraphicsExtractor graphics, float cx, float cy, float r) {
		for (int k = 3; k >= 1; k--) {
			disc(graphics, cx, cy, r + k * 2.5F, ((0x22 * (4 - k)) << 24) | 0xFFC040);
		}
		disc(graphics, cx, cy, r, 0xFFFFD040);
		disc(graphics, cx - r * 0.2F, cy - r * 0.2F, r * 0.55F, 0xFFFFF0A0);
	}

	/** Where the Maw's pieces split (angles from its middle, radians), and the one piece that is gone (index into the gaps between them). */
	private static final float[] MAW_CRACKS = {0.35F, 1.45F, 2.55F, 3.95F, 5.15F};
	private static final int MAW_TORN = 2;
	/** How far its pieces have drifted from the middle (share of its radius), and how far they sway (pixels): almost static. */
	private static final float MAW_DRIFT = 0.05F, MAW_SWAY = 0.6F;

	/**
	 * The Maw: a world in pieces that have drifted apart round its smouldering heart, the rock along every crack fused orange, one
	 * piece gone with its rubble flung out on that side, and a slow ring of rubble round it all, lit from ({@code lightX}, {@code lightY}).
	 */
	static void maw(GuiGraphicsExtractor graphics, float cx, float cy, float r, float lightX, float lightY, float time) {
		mawRubble(graphics, cx, cy, r, time, true);
		disc(graphics, cx, cy, r * 0.36F, 0x40FF6A1A);
		disc(graphics, cx, cy, r * 0.26F, 0xFFE0501A);
		disc(graphics, cx, cy, r * 0.13F, 0xFFFFC870);
		int cells = Math.max(5, Math.min(CELLS, Math.round(r * 2.0F)));
		float cell = r * 2.0F / cells;
		float lx = lightX - cx, ly = lightY - cy;
		float ll = (float)Math.sqrt(lx * lx + ly * ly);
		if (ll > 0.001F) {
			lx /= ll;
			ly /= ll;
		}
		float glass = 1.1F / cells;
		for (int i = 0; i < cells; i++) {
			for (int j = 0; j < cells; j++) {
				float px = (i + 0.5F) / cells * 2.0F - 1.0F;
				float py = (j + 0.5F) / cells * 2.0F - 1.0F;
				float d = px * px + py * py;
				if (d > 1.0F || d < 0.1F) {
					continue;
				}
				float angle = (float)Math.atan2(py, px);
				if (angle < 0.0F) {
					angle += (float)(Math.PI * 2.0);
				}
				int piece = MAW_CRACKS.length - 1;
				float nearest = Float.MAX_VALUE;
				for (int k = 0; k < MAW_CRACKS.length; k++) {
					if (angle >= MAW_CRACKS[k] && (k + 1 == MAW_CRACKS.length || angle < MAW_CRACKS[k + 1])) {
						piece = k;
					}
					float off = Math.abs(angle - MAW_CRACKS[k]);
					off = Math.min(off, (float)(Math.PI * 2.0) - off);
					nearest = Math.min(nearest, off * (float)Math.sqrt(d));
				}
				if (piece == MAW_TORN) {
					continue;
				}
				int h = hash(i, j, 4021);
				int colour = nearest < glass ? (h % 2 == 0 ? 0xFFFF9A2A : 0xFFFFD050)
					: d > 0.72F ? (h % 5 == 0 ? 0xFF4E4036 : 0xFF6B5A4A) : d > 0.4F ? 0xFF55504C : d > 0.2F ? 0xFF3A3532 : h % 4 == 0 ? 0xFFB0401A : 0xFF4A2A1E;
				float light = px * lx + py * ly;
				if (nearest >= glass) {
					if (light < -0.25F) {
						colour = blend(colour, 0xFF120E0C, 0.75F);
					} else if (light < 0.05F) {
						colour = blend(colour, 0xFF120E0C, 0.4F);
					}
				}
				float[] shift = mawDrift(piece, r, time);
				float x0 = cx - r + i * cell + shift[0], y0 = cy - r + j * cell + shift[1];
				int ix = Math.round(x0), iy = Math.round(y0);
				graphics.fill(ix, iy, Math.max(ix + 1, Math.round(x0 + cell)), Math.max(iy + 1, Math.round(y0 + cell)), colour);
			}
		}
		// the piece that is gone, in rubble flung out on its side
		float mid = (MAW_CRACKS[MAW_TORN] + MAW_CRACKS[MAW_TORN + 1]) * 0.5F;
		for (int k = 0; k < 9; k++) {
			float a = mid + ((hash(k, 1, 4022) % 100) / 100.0F - 0.5F) * 0.9F;
			float out = r * (1.1F + (hash(k, 2, 4022) % 70) / 100.0F) + (float)Math.sin(time * 0.3F + k) * MAW_SWAY;
			int size = Math.max(1, Math.round(cell * (k % 3 == 0 ? 1.5F : 1.0F)));
			int x = Math.round(cx + (float)Math.cos(a) * out), y = Math.round(cy + (float)Math.sin(a) * out);
			graphics.fill(x, y, x + size, y + size, k % 4 == 0 ? 0xFFFF9A2A : 0xFF55504C);
		}
		mawRubble(graphics, cx, cy, r, time, false);
	}

	/** How far piece {@code piece} of the Maw has drifted from its middle (x, y pixels), swaying a little. */
	private static float[] mawDrift(int piece, float r, float time) {
		float mid = (MAW_CRACKS[piece] + (piece + 1 < MAW_CRACKS.length ? MAW_CRACKS[piece + 1] : MAW_CRACKS[0] + (float)(Math.PI * 2.0))) * 0.5F;
		float out = r * MAW_DRIFT * (piece % 2 == 0 ? 1.0F : 1.5F) + (float)Math.sin(time * 0.4F + piece * 1.7F) * MAW_SWAY;
		return new float[] {(float)Math.cos(mid) * out, (float)Math.sin(mid) * out};
	}

	/** The slow tilted ring of rubble round the Maw: its far half ({@code back}, drawn behind) or its near half. */
	private static void mawRubble(GuiGraphicsExtractor graphics, float cx, float cy, float r, float time, boolean back) {
		int count = Math.max(14, Math.round(r * 2.5F));
		int size = Math.max(1, Math.round(r / 10.0F));
		for (int k = 0; k < count; k++) {
			double a = Math.PI * 2.0 * k / count + time * 0.05 + (hash(k, 3, 4023) % 100) / 400.0;
			if ((Math.sin(a) < 0.0) != back) {
				continue;
			}
			float rr = r * (1.3F + (hash(k, 4, 4023) % 40) / 100.0F);
			int x = Math.round(cx + (float)Math.cos(a) * rr * 1.25F), y = Math.round(cy + (float)Math.sin(a) * rr * 0.4F);
			int shade = hash(k, 5, 4023) % 3;
			graphics.fill(x, y, x + size, y + size, shade == 0 ? 0xFF6B5A4A : shade == 1 ? 0xFF55504C : 0xFF3A3532);
		}
	}

	/**
	 * The Hollow, the black hole past the outer worlds: a faint glow, the far half of its burning disc, the dark itself with a
	 * thin bright rim where the light is bent round it, and the near half of the disc across its face, turning slowly.
	 */
	static void hollow(GuiGraphicsExtractor graphics, float cx, float cy, float r, float time) {
		for (int k = 3; k >= 1; k--) {
			disc(graphics, cx, cy, r * (1.0F + 0.45F * k), ((0x12 * (4 - k)) << 24) | 0xFF9040);
		}
		hollowDisc(graphics, cx, cy, r, time, false);
		disc(graphics, cx, cy, r, 0xFF000000);
		ring(graphics, cx, cy, r + 0.5F, 0xFFFFE6B8, 1);
		hollowDisc(graphics, cx, cy, r, time, true);
	}

	/** One half of the Hollow's burning disc, tilted flat: the near half ({@code front}) or the far one. */
	private static void hollowDisc(GuiGraphicsExtractor graphics, float cx, float cy, float r, float time, boolean front) {
		int count = Math.max(24, Math.round(r * 10.0F));
		int size = Math.max(1, Math.round(r / 6.0F));
		for (int k = 0; k < count; k++) {
			double a = Math.PI * 2.0 * k / count + time * 0.6;
			if ((Math.sin(a) > 0.0) != front) {
				continue;
			}
			float rr = r * (1.4F + (hash(k, 6, 4031) % 60) / 100.0F);
			int x = Math.round(cx + (float)Math.cos(a) * rr * 1.3F), y = Math.round(cy + (float)Math.sin(a) * rr * 0.28F);
			int shade = hash(k, 7, 4031) % 3;
			graphics.fill(x, y, x + size, y + size, shade == 0 ? 0xFFFFF0C0 : shade == 1 ? 0xFFFFA040 : 0xFFE05A18);
		}
	}

	/** A filled disc in one colour (rows of fills). */
	/** One of the outer worlds: its low and high ground in patches, a sea or fire among them, and a shadow down one side. */
	private static void outer(GuiGraphicsExtractor graphics, com.jaymospowers.power.zfighter.outer.OuterWorld world, float cx, float cy, float r) {
		int size = Math.max(2, Math.round(r));
		int[] of = world.colours();
		boolean banded = world.kind == com.jaymospowers.power.zfighter.outer.OuterKind.GIANT;
		for (int y = -size; y <= size; y++) {
			for (int x = -size; x <= size; x++) {
				double u = x / (double) r, v = y / (double) r, off = u * u + v * v;
				if (off > 1.0) {
					continue;
				}
				double wave = Math.sin(u * 4.1 + world.ordinal() * 2.3 + Math.sin(v * 3.7 + world.ordinal())) + Math.sin(v * 5.3 - u * 1.9 + world.ordinal() * 0.7);
				int rgb = banded ? of[Math.hypot(u - 0.3, (v - 0.3) * 1.8) < 0.24 ? 2 : Math.sin(v * 9.0 + world.ordinal() + u * 0.8) > 0.0 ? 1 : 0] : wave < -0.75 ? of[2] : wave < 0.35 ? of[0] : wave > 1.55 ? of[3] : of[1];
				double lit = Math.clamp(0.95 - 0.5 * (u + v) * 0.7 - 0.25 * off, 0.18, 1.0);
				int px = Math.round(cx) + x, py = Math.round(cy) + y;
				graphics.fill(px, py, px + 1, py + 1, 0xFF000000 | (int) ((rgb >> 16 & 0xFF) * lit) << 16 | (int) ((rgb >> 8 & 0xFF) * lit) << 8 | (int) ((rgb & 0xFF) * lit));
			}
		}
	}

	static void disc(GuiGraphicsExtractor graphics, float cx, float cy, float r, int colour) {
		int top = Math.round(cy - r), bottom = Math.round(cy + r);
		for (int y = top; y < bottom; y++) {
			float dy = y + 0.5F - cy;
			float half = (float)Math.sqrt(Math.max(0.0F, r * r - dy * dy));
			int x0 = Math.round(cx - half), x1 = Math.round(cx + half);
			if (x1 > x0) {
				graphics.fill(x0, y, x1, y + 1, colour);
			}
		}
	}

	/** A ring of {@code width} round a disc of radius {@code r}. */
	static void ring(GuiGraphicsExtractor graphics, float cx, float cy, float r, int colour, int width) {
		int steps = Math.max(16, Math.round(r * 5.0F));
		for (int k = 0; k < steps; k++) {
			double a = Math.PI * 2.0 * k / steps;
			int x = Math.round(cx + (float)Math.cos(a) * r), y = Math.round(cy + (float)Math.sin(a) * r);
			graphics.fill(x, y, x + width, y + width, colour);
		}
	}

	/** A dotted orbit. */
	static void orbit(GuiGraphicsExtractor graphics, float cx, float cy, float r, int colour) {
		int steps = Math.max(24, Math.round(r * 1.2F));
		for (int k = 0; k < steps; k++) {
			double a = Math.PI * 2.0 * k / steps;
			int x = Math.round(cx + (float)Math.cos(a) * r), y = Math.round(cy + (float)Math.sin(a) * r);
			graphics.fill(x, y, x + 1, y + 1, colour);
		}
	}

	/** A field of still stars over the box (seeded, so they don't jump about). */
	static void stars(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int count, int seed) {
		for (int k = 0; k < count; k++) {
			int sx = x + hash(k, 1, seed) % Math.max(1, w), sy = y + hash(k, 2, seed) % Math.max(1, h);
			int b = hash(k, 3, seed) % 3;
			graphics.fill(sx, sy, sx + 1, sy + 1, b == 0 ? 0xFFFFFFFF : b == 1 ? 0xA0C8D8FF : 0x60FFFFFF);
		}
	}

	static int blend(int a, int b, float t) {
		int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		int r = Math.round(ar + (br - ar) * t), g = Math.round(ag + (bg - ag) * t), bl = Math.round(ab + (bb - ab) * t);
		return (a & 0xFF000000) | (r << 16) | (g << 8) | bl;
	}
}
