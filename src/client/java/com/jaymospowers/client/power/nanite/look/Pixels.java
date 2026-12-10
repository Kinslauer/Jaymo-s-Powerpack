package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import com.jaymospowers.power.nanite.NaniteBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jspecify.annotations.Nullable;

/** Reads the pixels of a texture the game has (a downloaded skin, a default skin, an armor picture). */
public final class Pixels {
	private Pixels() {
	}

	/** A picture's size and its pixels, row by row, as ARGB. */
	public record Image(int width, int height, int[] argb) {
		public int at(final int x, final int y) {
			return this.argb[y * this.width + x];
		}
	}

	public static @Nullable Image read(final @Nullable Identifier id) {
		if (id == null) {
			return null;
		}
		final Minecraft minecraft = Minecraft.getInstance();
		try {
			// Downloaded skins keep their pixels in memory.
			final AbstractTexture texture = minecraft.getTextureManager().getTexture(id);
			if (texture instanceof DynamicTexture dynamic && dynamic.getPixels() != null && !dynamic.getPixels().isClosed()) {
				return copy(dynamic.getPixels());
			}
			// Everything else (default skins, armor) comes from the game's resources.
			final Optional<Resource> resource = minecraft.getResourceManager().getResource(id);
			if (resource.isPresent()) {
				try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
					return copy(image);
				}
			}
		} catch (IOException | RuntimeException e) {
			NaniteBody.LOG.debug("Couldn't read pixels of {}: {}", id, e.toString());
		}
		return null;
	}

	private static Image copy(final NativeImage image) {
		return new Image(image.getWidth(), image.getHeight(), image.getPixels());
	}
}
