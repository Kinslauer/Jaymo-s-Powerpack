package com.jaymospowers.client.power.nanite.cloud;

import java.util.LinkedHashMap;
import java.util.Map;
import com.jaymospowers.client.power.nanite.look.Pixels;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.jspecify.annotations.Nullable;

/**
 * A banner's face, worked out pixel by pixel from the game's own banner pictures: its base color, then each
 * pattern laid over it in its dye, the way the game paints a banner. 20 pixels across and 40 down, like the real one.
 * Used for a shield going into your nanites or forming out of them.
 */
public final class BannerPicture {
	private BannerPicture() {
	}

	public static final int WIDTH = 20;
	public static final int HEIGHT = 40;

	/** Banners worked out already (a handful at most). */
	private static final Map<String, int[]> CACHE = new LinkedHashMap<>(8, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(final Map.Entry<String, int[]> eldest) {
			return this.size() > 8;
		}
	};

	/** The banner on this shield (or banner) item, row by row, ARGB; null if it has none (a plain shield). */
	public static int @Nullable [] of(final ItemStack stack) {
		final BannerPatternLayers layers = stack.get(DataComponents.BANNER_PATTERNS);
		final DyeColor base = stack.get(DataComponents.BASE_COLOR);
		if (base == null && (layers == null || layers.layers().isEmpty())) {
			return null;
		}
		return of(base != null ? base : DyeColor.WHITE, layers != null ? layers : BannerPatternLayers.EMPTY);
	}

	public static int[] of(final DyeColor base, final BannerPatternLayers layers) {
		final String key = base.getName() + "|" + layers;
		synchronized (CACHE) {
			final int[] known = CACHE.get(key);
			if (known != null) {
				return known;
			}
		}
		final int[] face = new int[WIDTH * HEIGHT];
		paint(face, Identifier.withDefaultNamespace("textures/entity/banner/base.png"), dyed(base), true);
		for (BannerPatternLayers.Layer layer : layers.layers()) {
			final Identifier asset = layer.pattern().value().assetId();
			paint(face, asset.withPath(path -> "textures/entity/banner/" + path + ".png"), dyed(layer.color()), false);
		}
		synchronized (CACHE) {
			CACHE.put(key, face);
		}
		return face;
	}

	private static int dyed(final DyeColor dye) {
		return dye.getTextureDiffuseColor() & 0xFFFFFF;
	}

	/** Lays one picture's mask over the face in this color (the first one paints every pixel it covers outright). */
	private static void paint(final int[] face, final Identifier texture, final int rgb, final boolean first) {
		final Pixels.Image image = Pixels.read(texture);
		if (image == null || image.width() < 22) {
			if (first) {
				java.util.Arrays.fill(face, 0xFF000000 | rgb);
			}
			return;
		}
		final int scale = Math.max(1, image.width() / 64);
		final int r = rgb >> 16 & 0xFF;
		final int g = rgb >> 8 & 0xFF;
		final int b = rgb & 0xFF;
		for (int y = 0; y < HEIGHT; y++) {
			for (int x = 0; x < WIDTH; x++) {
				// the banner's front: 1 pixel in from the picture's corner, 20 across and 40 down
				final int texel = image.at(Math.min(image.width() - 1, (1 + x) * scale), Math.min(image.height() - 1, (1 + y) * scale));
				final float a = (texel >>> 24) / 255.0F;
				if (a <= 0.0F) {
					continue;
				}
				// the pictures are white where they paint (shaded a little): the dye times that
				final float shade = (texel >> 16 & 0xFF) / 255.0F;
				final int pr = Math.round(r * shade);
				final int pg = Math.round(g * shade);
				final int pb = Math.round(b * shade);
				final int was = face[y * WIDTH + x];
				if (first || was == 0) {
					face[y * WIDTH + x] = 0xFF000000 | pr << 16 | pg << 8 | pb;
					continue;
				}
				final int nr = Math.round((was >> 16 & 0xFF) * (1.0F - a) + pr * a);
				final int ng = Math.round((was >> 8 & 0xFF) * (1.0F - a) + pg * a);
				final int nb = Math.round((was & 0xFF) * (1.0F - a) + pb * a);
				face[y * WIDTH + x] = 0xFF000000 | nr << 16 | ng << 8 | nb;
			}
		}
	}
}
