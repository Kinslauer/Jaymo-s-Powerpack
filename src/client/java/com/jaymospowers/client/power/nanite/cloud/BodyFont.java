package com.jaymospowers.client.power.nanite.cloud;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymospowers.power.nanite.form.BodyText;
import com.jaymospowers.client.power.nanite.look.Pixels;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The pixel letters and pictures the body can spell out ({@code /nano say}, {@code /nano emote}).
 * Letters are 7 pixels tall; pictures come with their own colors (the face is read from your skin).
 */
public final class BodyFont {
	private BodyFont() {
	}

	static final int HEIGHT = 7;
	/** Pixels between two letters, and between two lines. */
	private static final int LETTER_GAP = 1;
	private static final int LINE_GAP = 3;
	/** Longer than this, the text goes onto two lines (split at the space nearest the middle). */
	private static final int LINE_LENGTH = 8;

	/** A picture to build: its size, and every filled pixel (x from the left, y from the top) with its color (0 = keep the cube's own). */
	public record Picture(int width, int height, int[] xs, int[] ys, int[] colors) {
		public int count() {
			return this.xs.length;
		}
	}

	private static final Map<Character, String[]> GLYPHS = new HashMap<>();

	private static void put(final char c, final String... rows) {
		GLYPHS.put(c, rows);
	}

	static {
		put('A', ".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#");
		put('B', "####.", "#...#", "#...#", "####.", "#...#", "#...#", "####.");
		put('C', ".###.", "#...#", "#....", "#....", "#....", "#...#", ".###.");
		put('D', "####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####.");
		put('E', "#####", "#....", "#....", "####.", "#....", "#....", "#####");
		put('F', "#####", "#....", "#....", "####.", "#....", "#....", "#....");
		put('G', ".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".####");
		put('H', "#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#");
		put('I', "###", ".#.", ".#.", ".#.", ".#.", ".#.", "###");
		put('J', "..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##..");
		put('K', "#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#");
		put('L', "#....", "#....", "#....", "#....", "#....", "#....", "#####");
		put('M', "#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#");
		put('N', "#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#");
		put('O', ".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.");
		put('P', "####.", "#...#", "#...#", "####.", "#....", "#....", "#....");
		put('Q', ".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#");
		put('R', "####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#");
		put('S', ".####", "#....", "#....", ".###.", "....#", "....#", "####.");
		put('T', "#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#..");
		put('U', "#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.");
		put('V', "#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#..");
		put('W', "#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#.");
		put('X', "#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#");
		put('Y', "#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#..");
		put('Z', "#####", "....#", "...#.", "..#..", ".#...", "#....", "#####");
		put('0', ".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###.");
		put('1', "..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.");
		put('2', ".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####");
		put('3', "#####", "...#.", "..#..", "...#.", "....#", "#...#", ".###.");
		put('4', "...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.");
		put('5', "#####", "#....", "####.", "....#", "....#", "#...#", ".###.");
		put('6', "..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###.");
		put('7', "#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#...");
		put('8', ".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###.");
		put('9', ".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##..");
		put('!', "#", "#", "#", "#", "#", ".", "#");
		put('?', ".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#..");
		put('.', ".", ".", ".", ".", ".", ".", "#");
		put(',', "..", "..", "..", "..", "..", ".#", "#.");
		put('\'', "#", "#", ".", ".", ".", ".", ".");
		put('"', "#.#", "#.#", "...", "...", "...", "...", "...");
		put('-', "...", "...", "...", "###", "...", "...", "...");
		put('+', ".....", "..#..", "..#..", "#####", "..#..", "..#..", ".....");
		put(':', ".", "#", ".", ".", ".", "#", ".");
		put('=', "....", "....", "####", "....", "####", "....", "....");
		put('/', "....#", "....#", "...#.", "..#..", ".#...", "#....", "#....");
		put('(', "..#", ".#.", "#..", "#..", "#..", ".#.", "..#");
		put(')', "#..", ".#.", "..#", "..#", "..#", ".#.", "#..");
		put('<', "...#", "..#.", ".#..", "#...", ".#..", "..#.", "...#");
		put('>', "#...", ".#..", "..#.", "...#", "..#.", ".#..", "#...");
		put(BodyText.HEART, ".....", ".#.#.", "#####", "#####", ".###.", "..#..", ".....");
		put(' ', "...", "...", "...", "...", "...", "...", "...");
	}

	/** Text, laid out on one or two centered lines. */
	public static Picture text(final String text) {
		final List<String> lines = lines(text);
		int width = 0;
		for (String line : lines) {
			width = Math.max(width, lineWidth(line));
		}
		final int height = lines.size() * HEIGHT + (lines.size() - 1) * LINE_GAP;
		final List<int[]> pixels = new ArrayList<>();
		final List<Integer> colors = new ArrayList<>();
		for (int l = 0; l < lines.size(); l++) {
			final String line = lines.get(l);
			int x = (width - lineWidth(line)) / 2;
			final int top = l * (HEIGHT + LINE_GAP);
			for (int c = 0; c < line.length(); c++) {
				final String[] glyph = glyph(line.charAt(c));
				// letters keep the cubes' own colors; a heart is red
				final int color = line.charAt(c) == BodyText.HEART ? RED : 0;
				for (int row = 0; row < HEIGHT; row++) {
					for (int col = 0; col < glyph[row].length(); col++) {
						if (glyph[row].charAt(col) == '#') {
							pixels.add(new int[] {x + col, top + row});
							colors.add(color);
						}
					}
				}
				x += glyph[0].length() + LETTER_GAP;
			}
		}
		final int[] flat = new int[colors.size()];
		for (int i = 0; i < flat.length; i++) {
			flat[i] = colors.get(i);
		}
		return build(width, height, pixels, flat);
	}

	private static String[] glyph(final char c) {
		final String[] glyph = GLYPHS.get(c);
		return glyph != null ? glyph : GLYPHS.get('?');
	}

	private static int lineWidth(final String line) {
		int width = 0;
		for (int c = 0; c < line.length(); c++) {
			width += glyph(line.charAt(c))[0].length() + (c > 0 ? LETTER_GAP : 0);
		}
		return width;
	}

	private static List<String> lines(final String text) {
		if (text.length() <= LINE_LENGTH || text.indexOf(' ') < 0) {
			return List.of(text);
		}
		int best = -1;
		for (int i = 0; i < text.length(); i++) {
			if (text.charAt(i) == ' ' && (best < 0 || Math.abs(i - text.length() / 2) < Math.abs(best - text.length() / 2))) {
				best = i;
			}
		}
		return List.of(text.substring(0, best), text.substring(best + 1));
	}

	// ------------------------------------------------------------------ pictures

	private static final int RED = 0xFFE0283C;
	private static final int DARK_RED = 0xFF9E1228;
	private static final int PINK = 0xFFFF8E9E;
	private static final int YELLOW = 0xFFFFD43C;
	private static final int GOLD = 0xFFD9921A;
	private static final int PALE = 0xFFFFF2B0;
	private static final int BROWN = 0xFF3B2A14;

	/**
	 * One of the {@code /nano emote} pictures (or null if the name isn't one). The face is your own,
	 * read off your skin (with your hat layer on top); if the skin can't be read, it's a heart.
	 */
	static @Nullable Picture picture(final String name, final @Nullable Identifier skin) {
		return switch (name) {
			case "heart" -> grid(new String[] {
				".DDD...DDD.",
				"DRRRD.DRRRD",
				"DRLRRDRRRRD",
				"DRLRRRRRRRD",
				"DRRRRRRRRRD",
				".DRRRRRRRD.",
				"..DRRRRRD..",
				"...DRRRD...",
				"....DRD....",
				".....D.....",
			}, Map.of('R', RED, 'D', DARK_RED, 'L', PINK));
			case "smile" -> grid(new String[] {
				"...OOOOO...",
				".OOYYYYYOO.",
				".OYYYYYYYO.",
				"OYYKYYYKYYO",
				"OYYKYYYKYYO",
				"OYYYYYYYYYO",
				"OYKYYYYYKYO",
				"OYYKKKKKYYO",
				".OYYYYYYYO.",
				".OOYYYYYOO.",
				"...OOOOO...",
			}, Map.of('Y', YELLOW, 'O', GOLD, 'K', BROWN));
			case "star" -> grid(new String[] {
				".....O.....",
				"....OYO....",
				"....OYO....",
				"...OYYYO...",
				"OOOOYWYOOOO",
				".OYYYWYYYO.",
				"..OYYYYYO..",
				"..OYYOYYO..",
				".OYYO.OYYO.",
				".OYO...OYO.",
				".OO.....OO.",
			}, Map.of('Y', YELLOW, 'O', GOLD, 'W', PALE));
			case "face" -> {
				final Picture face = face(skin);
				yield face != null ? face : picture("heart", null);
			}
			default -> null;
		};
	}

	/** The nanites' own amethyst, a darker edge and its palest shade. */
	private static final int NANITE = 0xFFD27FFF;
	private static final int NANITE_DARK = 0xFF8E48C8;
	private static final int NANITE_PALE = 0xFFF2E6FF;

	/** A digital firework's picture (see FireworkLook): the banner on the shield inside them, or a star of amethyst. */
	public static Picture firework(final net.minecraft.world.item.ItemStack shield) {
		final int[] banner = shield.isEmpty() ? null : BannerPicture.of(shield);
		if (banner == null) {
			return grid(new String[] {
				".....O.....",
				"....OYO....",
				"....OYO....",
				"...OYYYO...",
				"OOOOYWYOOOO",
				".OYYYWYYYO.",
				"..OYYYYYO..",
				"..OYYOYYO..",
				".OYYO.OYYO.",
				".OYO...OYO.",
				".OO.....OO.",
			}, Map.of('Y', NANITE, 'O', NANITE_DARK, 'W', NANITE_PALE));
		}
		// half size: a cube for each 2 x 2 of the banner's pixels
		final int w = BannerPicture.WIDTH / 2;
		final int h = BannerPicture.HEIGHT / 2;
		final List<int[]> pixels = new ArrayList<>();
		final int[] colors = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				colors[y * w + x] = average(banner, x * 2, y * 2);
				pixels.add(new int[] {x, y});
			}
		}
		return build(w, h, pixels, colors);
	}

	private static int average(final int[] banner, final int x0, final int y0) {
		int r = 0;
		int g = 0;
		int b = 0;
		for (int dy = 0; dy < 2; dy++) {
			for (int dx = 0; dx < 2; dx++) {
				final int argb = banner[(y0 + dy) * BannerPicture.WIDTH + x0 + dx];
				r += argb >> 16 & 0xFF;
				g += argb >> 8 & 0xFF;
				b += argb & 0xFF;
			}
		}
		return 0xFF000000 | (r / 4) << 16 | (g / 4) << 8 | b / 4;
	}

	private static Picture grid(final String[] rows, final Map<Character, Integer> palette) {
		final List<int[]> pixels = new ArrayList<>();
		final List<Integer> colors = new ArrayList<>();
		for (int y = 0; y < rows.length; y++) {
			for (int x = 0; x < rows[y].length(); x++) {
				final Integer color = palette.get(rows[y].charAt(x));
				if (color != null) {
					pixels.add(new int[] {x, y});
					colors.add(color);
				}
			}
		}
		final int[] flat = new int[colors.size()];
		for (int i = 0; i < flat.length; i++) {
			flat[i] = colors.get(i);
		}
		return build(rows[0].length(), rows.length, pixels, flat);
	}

	/** Your face, 8 x 8, from the front of your skin's head (the hat layer wins where it's painted). */
	private static @Nullable Picture face(final @Nullable Identifier skin) {
		final Pixels.Image image = Pixels.read(skin);
		if (image == null || image.width() < 64 || image.height() < 32) {
			return null;
		}
		final int scale = image.width() / 64;
		final List<int[]> pixels = new ArrayList<>();
		final int[] colors = new int[64];
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 8; x++) {
				final int base = image.at((8 + x) * scale, (8 + y) * scale);
				final int hat = image.at((40 + x) * scale, (8 + y) * scale);
				colors[y * 8 + x] = 0xFF000000 | ((hat >>> 24) >= 26 ? hat : base) & 0xFFFFFF;
				pixels.add(new int[] {x, y});
			}
		}
		return build(8, 8, pixels, colors);
	}

	private static Picture build(final int width, final int height, final List<int[]> pixels, final int @Nullable [] colors) {
		final int[] xs = new int[pixels.size()];
		final int[] ys = new int[pixels.size()];
		for (int i = 0; i < xs.length; i++) {
			xs[i] = pixels.get(i)[0];
			ys[i] = pixels.get(i)[1];
		}
		return new Picture(width, height, xs, ys, colors != null ? colors : new int[xs.length]);
	}
}
