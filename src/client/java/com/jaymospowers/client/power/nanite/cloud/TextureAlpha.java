package com.jaymospowers.client.power.nanite.cloud;

import java.util.HashMap;
import java.util.Map;
import com.jaymospowers.client.power.nanite.look.Pixels;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Which pixels of a texture are see-through. Skins and armor pictures have big empty areas
 * (the helmet's outer layer, a skin's jacket layer); cubes made from those pixels are invisible,
 * so forms shouldn't build themselves out of them.
 */
public final class TextureAlpha {
	private TextureAlpha() {
	}

	/** Matches the "cutout" drawing rule: anything fainter than this isn't drawn at all. */
	private static final int VISIBLE_ALPHA = 26;

	public static final Sampler UNKNOWN = new Sampler(0, 0, null);
	private static final Map<Identifier, Sampler> CACHE = new HashMap<>();

	public record Sampler(int width, int height, boolean @Nullable [] solid) {
		public boolean known() {
			return this.solid != null;
		}

		/** u and v run 0 to 1 across the whole texture. */
		public boolean solidAt(final float u, final float v) {
			if (this.solid == null) {
				return true;
			}
			final int x = Math.max(0, Math.min(this.width - 1, (int) (u * this.width)));
			final int y = Math.max(0, Math.min(this.height - 1, (int) (v * this.height)));
			return this.solid[y * this.width + x];
		}
	}

	public static Sampler of(final @Nullable Identifier id) {
		if (id == null) {
			return UNKNOWN;
		}
		return CACHE.computeIfAbsent(id, TextureAlpha::load);
	}

	public static void clear() {
		CACHE.clear();
	}

	private static Sampler load(final Identifier id) {
		final Pixels.Image image = Pixels.read(id);
		if (image == null) {
			return UNKNOWN;
		}
		final int width = image.width();
		final int height = image.height();
		final boolean[] solid = new boolean[width * height];
		for (int i = 0; i < solid.length; i++) {
			solid[i] = (image.argb()[i] >>> 24) >= VISIBLE_ALPHA;
		}
		return new Sampler(width, height, solid);
	}
}
