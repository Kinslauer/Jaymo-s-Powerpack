package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairCuts;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jspecify.annotations.Nullable;

/**
 * Hair cut shorter ({@link HairCuts}): the first time MCA draws a {@code jaymoskingdoms:hair_cut/...} texture
 * ({@code McaHairCutMixin}), it is made from the original as this client's resource packs give it, with the body's rows
 * below the cut cleared and the last row left ragged, the way cut hair ends. A {@code jaymoskingdoms:hair_beard/...} texture is
 * the bangs (if any) with our beard for its stage painted over them, scaled to match. Render thread only.
 */
public final class HairCutTextures {
	/** Made (true), or can't be (false), by name. */
	private static final Map<Identifier, Boolean> MADE = new HashMap<>();

	private HairCutTextures() {
	}

	/** Whether {@code id} is hair we cut. */
	public static boolean ours(Identifier id) {
		return HairCuts.isCut(id.toString());
	}

	/** Makes {@code id}'s texture if it isn't made yet; whether it can be drawn. */
	public static boolean ready(Identifier id) {
		return MADE.computeIfAbsent(id, HairCutTextures::make);
	}

	public static void register() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(JaymosKingdoms.id("hair_cuts"),
			(ResourceManagerReloadListener)manager -> reset());
	}

	/** Forgets every cut (resource packs reloaded: the originals may have changed). */
	private static void reset() {
		for (Map.Entry<Identifier, Boolean> e : MADE.entrySet()) {
			if (e.getValue()) {
				Minecraft.getInstance().getTextureManager().release(e.getKey());
			}
		}
		MADE.clear();
	}

	private static boolean make(Identifier id) {
		int beard = HairCuts.beardOf(id.toString());
		if (beard >= 0) {
			return beard(id, beard);
		}
		Identifier original = Identifier.tryParse(HairCuts.original(id.toString()));
		int rows = HairCuts.rowsOf(id.toString());
		if (original == null || rows < 0) {
			return false;
		}
		NativeImage image = read(original);
		if (image == null) {
			return false;
		}
		int scale = Math.max(1, image.getWidth() / 64);
		for (int[] face : HairCuts.BODY_FACES) {
			for (int row = rows; row < HairCuts.BODY_ROWS; row++) {
				clearRow(image, face[0], face[1], face[2] + row, scale, false);
			}
			if (rows > 0) {
				// the ends of cut hair aren't straight
				clearRow(image, face[0], face[1], face[2] + rows - 1, scale, true);
			}
		}
		if (rows == 0) {
			for (int[] top : HairCuts.BODY_TOPS) {
				for (int y = top[2]; y < top[3]; y++) {
					clearRow(image, top[0], top[1], y, scale, false);
				}
			}
		}
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
		return true;
	}

	/** The bangs under {@code id} (or nothing) with the beard of {@code stage} over them. */
	private static boolean beard(Identifier id, int stage) {
		Identifier art = stage > 0 && stage < HairCuts.BEARD_TEXTURES.length ? Identifier.tryParse(HairCuts.BEARD_TEXTURES[stage]) : null;
		NativeImage beard = art == null ? null : read(art);
		if (beard == null) {
			return false;
		}
		String under = HairCuts.original(id.toString());
		Identifier bangsId = under.isBlank() ? null : Identifier.tryParse(under);
		NativeImage image = bangsId == null ? null : read(bangsId);
		if (image == null) {
			image = new NativeImage(beard.getWidth(), beard.getHeight(), true);
		}
		int scale = Math.max(1, image.getWidth() / Math.max(1, beard.getWidth()));
		int back = Math.max(1, beard.getWidth() / Math.max(1, image.getWidth()));
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int bx = x / scale * back, by = y / scale * back;
				if (bx < beard.getWidth() && by < beard.getHeight()) {
					int c = beard.getPixel(bx, by);
					if ((c >>> 24) > 0) {
						image.setPixel(x, y, c);
					}
				}
			}
		}
		beard.close();
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
		return true;
	}

	private static void clearRow(NativeImage image, int x0, int x1, int y, int scale, boolean ragged) {
		for (int x = x0; x < x1; x++) {
			if (ragged && Math.floorMod(x * 7 + y * 3, 3) != 0) {
				continue;
			}
			for (int dx = 0; dx < scale; dx++) {
				for (int dy = 0; dy < scale; dy++) {
					int px = x * scale + dx, py = y * scale + dy;
					if (px < image.getWidth() && py < image.getHeight()) {
						image.setPixel(px, py, 0);
					}
				}
			}
		}
	}

	private static @Nullable NativeImage read(Identifier texture) {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream in = resource.get().open()) {
			return NativeImage.read(in);
		} catch (Exception e) {
			JaymosKingdoms.LOGGER.debug("Couldn't read hair texture {}", texture, e);
			return null;
		}
	}
}
