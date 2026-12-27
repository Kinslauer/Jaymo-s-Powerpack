package com.jaymospowers.client.wet;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wet.Charred;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Clothes and armour burnt by speed ({@link Charred}), as they look: scorched patches with brown singed edges, spreading till
 * nearly all of it is black. Worn pictures (armour, a costume's sheets, MCA's clothes) are drawn from a burnt copy ({@link #worn});
 * a player's own skin, where clothes and body are one picture, gets the patches laid over its clothes ({@link #clothes}), hems and
 * cuffs first, and none on the head or on what is the colour of the face. Each copy is painted once and kept.
 */
public final class CharTextures {
	/** How many steps of burnt get their own picture, and the most pictures kept before all are painted afresh. */
	static final int STAGES = 10, MOST_KEPT = 300;
	/** Burnt right through, and the singed edge of a patch: colours, and how strongly each covers the cloth. */
	static final int BLACK = 0x16110E, SINGED = 0x4A2C18;
	static final float BLACK_COVERS = 0.93F, SINGED_COVERS = 0.6F;
	/** How much of the cloth the patches take at their worst, how wide the singed edge is, how big the patches (pixels), how much sooner a hem burns. */
	static final float MOST = 0.96F, EDGE = 0.09F, PATCH = 5.0F, HEM = 0.22F;
	/** How near the face's own colour (share of red and of green in it) a pixel of a skin is bare skin, and how near its brightness. */
	static final float BARE = 0.045F, BARE_LIGHT = 0.4F;

	/** On a drawn body: how burnt its own clothes are (none for not at all). */
	public static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymospowers:charred_clothes");

	private static final Map<String, Optional<Identifier>> MADE = new HashMap<>();
	private static int made;

	private CharTextures() {
	}

	public static void init() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(JaymosPowers.id("charred"),
			(ResourceManagerReloadListener) manager -> reset());
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> MADE.clear());
	}

	private static void reset() {
		for (Optional<Identifier> id : MADE.values()) {
			id.ifPresent(Minecraft.getInstance().getTextureManager()::release);
		}
		MADE.clear();
	}

	private static int stage(int charred) {
		return Mth.clamp(Mth.ceil(charred / (float) Charred.MAX * STAGES), 0, STAGES);
	}

	/** The picture {@code base} of something worn, burnt {@code charred}; {@code base} itself when it isn't, or can't be read. */
	public static Identifier worn(Identifier base, int charred) {
		int stage = stage(charred);
		return stage == 0 ? base : MADE.computeIfAbsent(base + "|" + stage, key -> paint(base, stage, false, false, true)).orElse(base);
	}

	/**
	 * Only the burnt patches of the clothes on the skin {@code base} ({@code layered}: with a player's outer layer), or null for
	 * none. {@code apart}: a picture of the clothes alone (MCA's), with no bare skin on it to leave be.
	 */
	public static @Nullable Identifier clothes(Identifier base, int charred, boolean layered, boolean apart) {
		int stage = stage(charred);
		if (stage == 0) {
			return null;
		}
		return MADE.computeIfAbsent(base + "|" + stage + (layered ? "|l" : "|s") + (apart ? "|a" : ""), key -> paint(base, stage, true, layered, apart)).orElse(null);
	}

	private static Optional<Identifier> paint(Identifier base, int stage, boolean skin, boolean layered, boolean apart) {
		NativeImage image = ArmourGrimeTextures.copy(base);
		if (image == null) {
			return Optional.empty();
		}
		int w = image.getWidth(), h = image.getHeight(), unit = Math.max(1, w / 64);
		boolean player = skin && w == h && w >= 64;
		float[] face = player && !apart ? face(image, unit) : null;
		float from = 1.0F - MOST * stage / STAGES;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int argb = image.getPixel(x, y), a = argb >>> 24;
				if (a == 0) {
					continue;
				}
				// an outer layer burns with the cloth under it
				int at = player && layered ? ArmourGrimeTextures.under(x, y, w) : y * w + x;
				int px = at % w / unit, py = at / w / unit;
				if (skin && !apart && py < 16 || face != null && bare(argb, face)) {
					image.setPixel(x, y, 0);
					continue;
				}
				float order = order(px, py, player);
				if (order <= from) {
					if (skin) {
						image.setPixel(x, y, 0);
					}
					continue;
				}
				float deep = Mth.clamp((order - from) / EDGE - 1.0F, 0.0F, 1.0F), covers = Mth.lerp(deep, SINGED_COVERS, BLACK_COVERS);
				// the weave still shows a little
				float light = 0.6F + 0.8F * (((argb >> 16 & 0xFF) * 0.3F + (argb >> 8 & 0xFF) * 0.59F + (argb & 0xFF) * 0.11F) / 255.0F);
				int r = channel(argb, 16, deep, covers, light, skin), g = channel(argb, 8, deep, covers, light, skin), b = channel(argb, 0, deep, covers, light, skin);
				image.setPixel(x, y, (skin ? Math.round(a * covers) : a) << 24 | r << 16 | g << 8 | b);
			}
		}
		if (MADE.size() >= MOST_KEPT) {
			// (let go next frame: this frame may have drawn with them already)
			Minecraft.getInstance().schedule(CharTextures::reset);
		}
		Identifier id = JaymosPowers.id("charred/" + made++);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, image));
		return Optional.of(id);
	}

	private static int channel(int argb, int shift, float deep, float covers, float light, boolean alone) {
		float burnt = Mth.lerp(deep, (float) (SINGED >> shift & 0xFF), (float) (BLACK >> shift & 0xFF)) * light;
		return Mth.clamp(Math.round(alone ? burnt : Mth.lerp(covers, (float) (argb >> shift & 0xFF), burnt)), 0, 255);
	}

	/** How early (1 first, 0 last) the pixel burns: in patches, their edges ragged, a player's hems and cuffs before the rest. */
	private static float order(int x, int y, boolean player) {
		float fx = x / PATCH, fy = y / PATCH;
		int x0 = Mth.floor(fx), y0 = Mth.floor(fy);
		float tx = fx - x0, ty = fy - y0;
		float patch = Mth.lerp(ty, Mth.lerp(tx, ArmourGrimeTextures.pit(x0, y0 + 97), ArmourGrimeTextures.pit(x0 + 1, y0 + 97)),
			Mth.lerp(tx, ArmourGrimeTextures.pit(x0, y0 + 98), ArmourGrimeTextures.pit(x0 + 1, y0 + 98)));
		float order = (0.7F * patch + 0.3F * ArmourGrimeTextures.pit(x, y) - 0.5F) * 1.6F + 0.5F;
		if (player && y % 16 >= 4) {
			// (the sides of a body, arm or leg are the lower twelve rows of its sixteen)
			order += HEM * ((y % 16 - 4) / 11.0F - 0.5F);
		}
		return Mth.clamp(order, 0.0F, 1.0F);
	}

	/**
	 * The face's colour on a player's skin: its share of red and of green, and its brightness; null when there's no telling. Taken
	 * from the lighter part of the face, but not its lightest: past the hair, the beard and the lips, short of the whites of the eyes.
	 */
	private static float @Nullable [] face(NativeImage image, int unit) {
		List<Integer> pixels = new ArrayList<>();
		for (int y = 9 * unit; y < 16 * unit; y++) {
			for (int x = 9 * unit; x < 15 * unit; x++) {
				int argb = image.getPixel(x, y);
				if (argb >>> 24 != 0) {
					pixels.add(argb);
				}
			}
		}
		pixels.sort(Comparator.comparingInt(argb -> (argb >> 16 & 0xFF) + (argb >> 8 & 0xFF) + (argb & 0xFF)));
		float r = 0.0F, g = 0.0F, b = 0.0F;
		int from = pixels.size() / 2, to = Math.max(from, pixels.size() * 85 / 100);
		for (int i = from; i < to; i++) {
			int argb = pixels.get(i);
			r += argb >> 16 & 0xFF;
			g += argb >> 8 & 0xFF;
			b += argb & 0xFF;
		}
		float sum = r + g + b;
		return sum <= 0.0F ? null : new float[] {r / sum, g / sum, sum / (to - from) / 765.0F};
	}

	private static boolean bare(int argb, float[] face) {
		float r = argb >> 16 & 0xFF, g = argb >> 8 & 0xFF, b = argb & 0xFF, sum = r + g + b;
		return sum > 0.0F && Math.abs(r / sum - face[0]) < BARE && Math.abs(g / sum - face[1]) < BARE && Math.abs(sum / 765.0F / face[2] - 1.0F) < BARE_LIGHT;
	}
}
