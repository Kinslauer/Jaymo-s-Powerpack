package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.conczin.mca.client.render.VillagerVisuals;
import net.conczin.mca.resources.FaceList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

/**
 * An MCA villager's eyes, glowing or painted (for {@link VillagerLooks} and {@link HeritageLooks}). MCA draws a villager's
 * eyes as their own face texture (the eye pixels alone, picked by their face gene, {@code FaceLayer}): dark lashes, white
 * whites and a grey iris that MCA tints by the eye colour gene. A copy of that face with some of its pixels painted is a
 * texture that lies exactly over their eyes. Only called with MCA loaded.
 * <p>
 * (Andy, 2026-12-11: "the stark glowing eyes on most sylvan and hollow doesnt look right") Painting every pixel one colour
 * and lighting it made each eye a solid lit block; a heritage's eyes now light the iris alone ({@link Paint#IRIS}), and
 * the eyes that don't glow are painted over without light ({@link HeritageLooks.Eyes#TINT}, DEAD, SOCKET).
 */
final class McaEyes {
	/** Which of the face's pixels are painted, and how. */
	enum Paint {
		/** Every eye pixel, one colour (the old stark look; kept for the werewolf's and the hunter's eyes). */
		WHOLE,
		/** The iris alone, in the colour, as bright as MCA's grey there. */
		IRIS,
		/** The iris washed out milky toward the whites: a dead eye. */
		DEAD,
		/** The whites and the iris dark: an empty socket. */
		SOCKET,
		/** The iris alone, pale: the point of light in a socket. */
		PINPRICK
	}

	/** By face texture, paint and colour: its painted copy (or null when it couldn't be read). */
	private static final Map<String, Identifier> MADE = new HashMap<>();
	/** MCA's iris grey at full brightness; the whites are lighter, the lashes darker. */
	static final int IRIS_FULL = 157, IRIS_MIN = 100, WHITE_MIN = 200;
	/** A dead eye's film, and how far the iris washes toward it; a socket's dark; a pinprick's light. */
	static final int DEAD_FILM = 0xFFE8ECEA, SOCKET_DARK = 0xFF141414, PINPRICK_LIGHT = 0xFFDCE4E4;
	static final float DEAD_WASH = 0.55F;

	private McaEyes() {
	}

	/** The glowing-iris texture for the MCA villager drawn with {@code state}, in {@code color}; null if it isn't one, or its face can't be read. */
	static @Nullable Identifier glowing(Object state, int color) {
		return painted(state, color, Paint.IRIS);
	}

	/** {@code state}'s MCA face with its eyes painted {@code paint} in {@code color}; null if it isn't an MCA body, or its face can't be read. */
	static @Nullable Identifier painted(Object state, int color, Paint paint) {
		Identifier face;
		try {
			FaceList faces = FaceList.getInstance();
			if (faces == null) {
				return null;
			}
			face = faces.pick("normal", VillagerVisuals.require(state).faceGene());
		} catch (RuntimeException e) {
			return null;
		}
		if (face == null) {
			return null;
		}
		String key = face + "#" + paint + "#" + Integer.toHexString(color);
		if (MADE.containsKey(key)) {
			return MADE.get(key);
		}
		Minecraft minecraft = Minecraft.getInstance();
		Optional<Resource> resource = minecraft.getResourceManager().getResource(face);
		Identifier made = null;
		if (resource.isPresent()) {
			try (InputStream in = resource.get().open(); NativeImage pixels = NativeImage.read(in)) {
				NativeImage eyes = new NativeImage(pixels.getWidth(), pixels.getHeight(), true);
				for (int x = 0; x < pixels.getWidth(); x++) {
					for (int y = 0; y < pixels.getHeight(); y++) {
						int p = pixels.getPixel(x, y);
						if (ARGB.alpha(p) > 0) {
							int out = paint(p, color, paint);
							if (out != 0) {
								eyes.setPixel(x, y, out);
							}
						}
					}
				}
				made = JaymosKingdoms.id("mca_eyes/" + Integer.toHexString(key.hashCode()) + "_" + MADE.size());
				minecraft.getTextureManager().register(made, new DynamicTexture(made::toString, eyes));
			} catch (IOException | RuntimeException e) {
				made = null;
			}
		}
		MADE.put(key, made);
		return made;
	}

	/** What one of the face's pixels becomes (0: left clear, so MCA's own shows). */
	static int paint(int pixel, int color, Paint paint) {
		int r = ARGB.red(pixel), g = ARGB.green(pixel), b = ARGB.blue(pixel);
		boolean grey = Math.abs(r - g) <= 6 && Math.abs(g - b) <= 6;
		boolean iris = grey && r >= IRIS_MIN && r < WHITE_MIN;
		boolean white = grey && r >= WHITE_MIN;
		return switch (paint) {
			case WHOLE -> color;
			case IRIS -> iris ? scaled(color, Math.min(1.0F, r / (float) IRIS_FULL)) : 0;
			case DEAD -> iris ? toward(color, DEAD_FILM, DEAD_WASH) : 0;
			case SOCKET -> iris || white ? SOCKET_DARK : 0;
			case PINPRICK -> iris ? PINPRICK_LIGHT : 0;
		};
	}

	private static int toward(int a, int b, float t) {
		return ARGB.color(255, (int) (ARGB.red(a) + (ARGB.red(b) - ARGB.red(a)) * t), (int) (ARGB.green(a) + (ARGB.green(b) - ARGB.green(a)) * t),
			(int) (ARGB.blue(a) + (ARGB.blue(b) - ARGB.blue(a)) * t));
	}

	private static int scaled(int color, float f) {
		return ARGB.color(255, (int) (ARGB.red(color) * f), (int) (ARGB.green(color) * f), (int) (ARGB.blue(color) * f));
	}
}
