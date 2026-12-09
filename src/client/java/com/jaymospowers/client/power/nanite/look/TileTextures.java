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

	private static final Map<Identifier, Optional<Tiles>> CACHE = new HashMap<>();
	private static final List<Identifier> REGISTERED = new ArrayList<>();
	private static @Nullable Tiles white;
	private static int made;

	/** The tiled copy of a picture (made the first time it's asked for), or null if the detail is off or it can't be read. */
	public static @Nullable Tiles of(final @Nullable Identifier source) {
		if (source == null || !NanoSettings.detail) {
			return null;
		}
		final Optional<Tiles> known = CACHE.get(source);
		if (known != null) {
			return known.orElse(null);
		}
		Optional<Tiles> built = Optional.empty();
		try {
			built = Optional.ofNullable(build(source));
		} catch (RuntimeException e) {
			NaniteBody.LOG.warn("Couldn't make the cube detail for {}: {}", source, e.toString());
		}
		CACHE.put(source, built);
		return built.orElse(null);
	}

	/** A single plain tile (light gray-white) for cubes that are given their color directly (block disguise, absorbing). */
	public static @Nullable Tiles white() {
		if (!NanoSettings.detail) {
			return null;
		}
		if (white == null) {
			final Identifier id = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tiles/plain");
			register(id, 1, 1, new int[] {0xFFE6E6E6});
			white = new Tiles(id, 1, 1);
		}
		return white;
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
		white = null;
	}

	private static @Nullable Tiles build(final Identifier source) {
		final Pixels.Image image = Pixels.read(source);
		if (image == null || image.width() > MAX_SOURCE || image.height() > MAX_SOURCE) {
			return null;
		}
		final Identifier id = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tiles/" + (made++));
		register(id, image.width(), image.height(), image.argb());
		return new Tiles(id, image.width(), image.height());
	}

	private static void register(final Identifier id, final int width, final int height, final int[] source) {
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
						full[row + x] = scale(color, SHADE[y * TILE + x]);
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
