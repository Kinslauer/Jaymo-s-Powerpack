package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.Looks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The "machined" look of every cube: a copy of a skin or armor picture where each pixel becomes
 * a little beveled tile (a bright top edge, a darker bottom edge, slightly darker sides), so each
 * cube face reads like a tiny metal plate instead of a flat square.
 *
 * Far away those details would flicker, so the copy has smaller versions built in ("mipmaps"),
 * the smallest being the original picture: at a distance the cubes look exactly like before.
 */
public final class TileTextures {
	private TileTextures() {
	}

	/** Pixels per original pixel in the most detailed version. */
	private static final int TILE = 8;
	/** 8x8, 4x4, 2x2, then 1x1 (the original). */
	private static final int LEVELS = 4;
	/** Biggest picture we turn into tiles (anything larger is an unusual HD texture: left as it is). */
	private static final int MAX_SOURCE = 256;

	/** Brightness of each spot of a tile (top row first). The top edge catches the light, the bottom edge is in shade. */
	private static final float[] SHADE = new float[TILE * TILE];

	static {
		for (int y = 0; y < TILE; y++) {
			for (int x = 0; x < TILE; x++) {
				final float f;
				if (y == 0) {
					f = x == 0 || x == TILE - 1 ? 1.1F : 1.24F;
				} else if (y == TILE - 1) {
					f = x == 0 || x == TILE - 1 ? 0.62F : 0.68F;
				} else if (x == 0 || x == TILE - 1) {
					f = 0.9F;
				} else if (y == 1) {
					f = 1.08F; // a soft second line under the bright edge
				} else {
					// the flat middle: a whisper of a top-to-bottom gradient, like brushed metal under a ceiling light
					f = 1.03F - (y - 2) * 0.012F;
				}
				SHADE[y * TILE + x] = f;
			}
		}
	}

	/** A picture turned into tiles: where it's registered, and the original picture's size. */
	public record Tiles(Identifier id, int width, int height) {
		/** Half the width of one original pixel, in texture coordinates (0 to 1 across the picture). */
		public float halfU() {
			return 0.5F / this.width;
		}

		public float halfV() {
			return 0.5F / this.height;
		}
	}

	private static final Map<Styled, Optional<Tiles>> CACHE = new HashMap<>();
	private static final List<Identifier> REGISTERED = new ArrayList<>();
	private static final Map<Integer, Tiles> WHITE = new HashMap<>();
	private static int made;

	/** A picture, and the style of the suit's plates its tiles are shaded in (0: the usual, everything else's too). */
	private record Styled(Identifier source, int style) {
	}

	/** The styles with tiles of their own (Looks.HEAVY, SCALES, SYMBIOTE); 0 for the rest. */
	private static int shaded(final int style) {
		return style == Looks.HEAVY || style == Looks.SCALES || style == Looks.SYMBIOTE ? style : 0;
	}

	/** The tiled copy of a picture (made the first time it's asked for), or null if the detail is off or it can't be read. */
	public static @Nullable Tiles of(final @Nullable Identifier source) {
		return of(source, 0);
	}

	/** The tiled copy of a picture, its tiles shaded in this style of the suit's plates. */
	public static @Nullable Tiles of(final @Nullable Identifier source, final int style) {
		if (source == null || !NanoSettings.detail) {
			return null;
		}
		final Styled key = new Styled(source, shaded(style));
		final Optional<Tiles> known = CACHE.get(key);
		if (known != null) {
			return known.orElse(null);
		}
		Optional<Tiles> built = Optional.empty();
		try {
			built = Optional.ofNullable(build(source, key.style()));
		} catch (RuntimeException e) {
			NaniteBody.LOG.warn("Couldn't make the cube detail for {}: {}", source, e.toString());
		}
		CACHE.put(key, built);
		return built.orElse(null);
	}

	/** A single plain tile (light gray-white) for cubes that are given their color directly (block disguise, absorbing). */
	public static @Nullable Tiles white() {
		return white(0);
	}

	/** The plain tile, shaded in this style of the suit's plates. */
	public static @Nullable Tiles white(final int style) {
		if (!NanoSettings.detail) {
			return null;
		}
		final int shaded = shaded(style);
		Tiles tiles = WHITE.get(shaded);
		if (tiles == null) {
			final Identifier id = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, shaded == 0 ? "tiles/plain" : "tiles/plain_" + shaded);
			register(id, 1, 1, new int[] {0xFFE6E6E6}, shaded);
			tiles = new Tiles(id, 1, 1);
			WHITE.put(shaded, tiles);
		}
		return tiles;
	}

	/** How bright each spot of a tile is in a style of the suit's plates. */
	private static float[] shades(final int style) {
		if (style == 0) {
			return SHADE;
		}
		final float[] out = new float[TILE * TILE];
		final float mid = (TILE - 1) * 0.5F;
		for (int y = 0; y < TILE; y++) {
			for (int x = 0; x < TILE; x++) {
				final float f;
				if (style == Looks.HEAVY) {
					// deep machined edges, two spots wide, round a plate (the top and left sides catch the light)
					final int fromEdge = Math.min(Math.min(x, y), Math.min(TILE - 1 - x, TILE - 1 - y));
					final boolean lit = fromEdge == x || fromEdge == y;
					f = fromEdge == 0 ? lit ? 1.45F : 0.36F : fromEdge == 1 ? lit ? 1.16F : 0.58F : 0.94F - (y - 2) * 0.012F;
				} else if (style == Looks.SCALES) {
					// a scale, rounded at the bottom: lit at the top, a dark rim along its curve, and the next scale's shadow
					// in the corners below it
					final float u = (x - mid) / (mid + 0.5F);
					final float v = (y + 0.5F) / TILE;
					final float edge = 0.55F + 0.45F * (float) Math.sqrt(Math.max(0.0F, 1.0F - u * u));
					f = v > edge ? 0.42F : edge - v < 0.16F ? 0.62F : 1.38F - 0.55F * v - 0.2F * Math.abs(u);
				} else {
					// a symbiote's: smooth and glossy, a sheen along the top, the faintest of edges, the rest even
					f = y == 0 ? 1.55F : y == 1 ? 1.25F : y == TILE - 1 ? 0.86F : 1.06F - (y - 2) * 0.01F;
				}
				out[y * TILE + x] = f;
			}
		}
		return out;
	}

	/** Forget every tiled copy (leaving a world, or the detail switched off). */
	public static void clear() {
		if (REGISTERED.isEmpty() && CACHE.isEmpty()) {
			return;
		}
		final Minecraft minecraft = Minecraft.getInstance();
		for (Identifier id : REGISTERED) {
			minecraft.getTextureManager().release(id);
		}
		REGISTERED.clear();
		CACHE.clear();
		WHITE.clear();
	}

	private static @Nullable Tiles build(final Identifier source, final int style) {
		final Pixels.Image image = Pixels.read(source);
		if (image == null || image.width() > MAX_SOURCE || image.height() > MAX_SOURCE) {
			return null;
		}
		final Identifier id = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tiles/" + (made++));
		register(id, image.width(), image.height(), image.argb(), style);
		return new Tiles(id, image.width(), image.height());
	}

	private static void register(final Identifier id, final int width, final int height, final int[] source, final int style) {
		final float[] shade = shades(style);
		final int[][] levels = new int[LEVELS][];
		final int w0 = width * TILE;
		final int h0 = height * TILE;

		// Most detailed: every pixel becomes a shaded tile (see-through pixels stay see-through).
		final int[] full = new int[w0 * h0];
		for (int ty = 0; ty < height; ty++) {
			for (int tx = 0; tx < width; tx++) {
				final int color = source[ty * width + tx];
				if ((color >>> 24) == 0) {
					continue;
				}
				for (int y = 0; y < TILE; y++) {
					final int row = (ty * TILE + y) * w0 + tx * TILE;
					for (int x = 0; x < TILE; x++) {
						full[row + x] = scale(color, shade[y * TILE + x]);
					}
				}
			}
		}
		levels[0] = full;
		// Smaller versions: each pixel the average of four (never mixing two tiles), and the smallest is the original.
		for (int level = 1; level < LEVELS - 1; level++) {
			levels[level] = halve(levels[level - 1], w0 >> (level - 1), h0 >> (level - 1));
		}
		levels[LEVELS - 1] = source.clone();

		final GpuDevice device = RenderSystem.getDevice();
		final GpuTexture texture = device.createTexture(
			id.toString(), GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, w0, h0, 1, LEVELS
		);
		final CommandEncoder encoder = device.createCommandEncoder();
		for (int level = 0; level < LEVELS; level++) {
			final int lw = Math.max(1, w0 >> level);
			final int lh = Math.max(1, h0 >> level);
			try (NativeImage picture = new NativeImage(lw, lh, false)) {
				final int[] pixels = levels[level];
				for (int y = 0; y < lh; y++) {
					for (int x = 0; x < lw; x++) {
						picture.setPixel(x, y, pixels[y * lw + x]);
					}
				}
				encoder.writeToTexture(texture, picture, level, 0, 0, 0);
			}
		}
		Minecraft.getInstance().getTextureManager().register(id, new TileTexture(texture, device));
		REGISTERED.add(id);
	}

	private static int[] halve(final int[] pixels, final int width, final int height) {
		final int w = Math.max(1, width / 2);
		final int h = Math.max(1, height / 2);
		final int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int a = 0;
				int r = 0;
				int g = 0;
				int b = 0;
				for (int dy = 0; dy < 2; dy++) {
					for (int dx = 0; dx < 2; dx++) {
						final int c = pixels[Math.min(height - 1, y * 2 + dy) * width + Math.min(width - 1, x * 2 + dx)];
						a += c >>> 24;
						r += (c >> 16) & 0xFF;
						g += (c >> 8) & 0xFF;
						b += c & 0xFF;
					}
				}
				out[y * w + x] = ((a / 4) << 24) | ((r / 4) << 16) | ((g / 4) << 8) | (b / 4);
			}
		}
		return out;
	}

	private static int scale(final int color, final float factor) {
		final int r = Math.min(255, Math.round(((color >> 16) & 0xFF) * factor));
		final int g = Math.min(255, Math.round(((color >> 8) & 0xFF) * factor));
		final int b = Math.min(255, Math.round((color & 0xFF) * factor));
		return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
	}

	/** A texture with its smaller versions already filled in, sampled without blurring. */
	private static final class TileTexture extends AbstractTexture {
		TileTexture(final GpuTexture texture, final GpuDevice device) {
			this.texture = texture;
			this.textureView = device.createTextureView(texture);
			this.sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST, true);
		}
	}
}
