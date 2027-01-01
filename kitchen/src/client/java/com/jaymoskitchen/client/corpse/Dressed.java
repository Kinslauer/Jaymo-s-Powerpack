package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Wear;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/**
 * Andy: "Start work on 1 and 2" (show the work on the carcass). A carcass that's been skinned on the hook is drawn as
 * bare red flesh, and one that's been gutted with its ribs showing: its own texture is copied once (per model, texture
 * and state) and painted over, so it works for any animal whatever its model. Skinned: every solid pixel turns to
 * muscle, a little lighter or darker as the skin was, with short streaks of fat. Gutted: the faces of its body's main
 * box turn to a dark hollow crossed by ribs (the box's two smallest faces, its ends, stay plain). The body's renderer
 * draws with the copy (see {@code LivingEntityRendererMixin}), after {@link ClosedEyes} has had the texture.
 */
public final class Dressed {
	public static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:dressed");
	/** Muscle, darker muscle and fat; one pixel in this many is darker (in pairs down), one pair in this many is fat. */
	private static final int MUSCLE = 0x9E2C30, DARK_MUSCLE = 0x86222A, FAT = 0xDEBEAA;
	private static final int DARK_ONE_IN = 5, FAT_ONE_IN = 17;
	/** How much of the skin's light and dark shows through the flesh, around this much of full brightness. */
	private static final float SHADE_BASE = 0.84F, SHADE_SPAN = 0.28F;
	/** The hollow and its ribs; a rib every this many pixels along a face's long side. */
	private static final int HOLLOW = 0x54121A, RIB = 0xCEBCA2;
	private static final int RIB_EVERY = 3;
	/** The belly cut (its deep line and the raw lips either side) and the insides spilling out of an opened body (pink, darker pink). */
	private static final int CUT = 0x5E0F14, CUT_LIP = 0xB03038, GUT = 0xB86A72, GUT_DARK = 0x7E3F4A;
	/** Parts that are a body's trunk, in any case (Cube Animals' are Polish). */
	private static final String[] TRUNKS = {"body", "torso", "tulow", "chest"};

	/** Where a body's weathering ({@link Wear#PAINT_MASK}) sits in the dressed number. */
	public static final int WEAR_SHIFT = 12;
	static final int OPEN_RIBS = 1 << 5;
	/**
	 * Bones still with flesh on them ({@link Wear#SCRAPS}, 0 to {@link Wear#SCRAPS_MOST}): two bits beside the dressing's.
	 * Each level covers this share more of the bone in torn meat, and stains the rest this much toward dried blood.
	 */
	static final int SCRAPS_SHIFT = 6, SCRAPS_MASK = 3;
	private static final float SCRAPS_COVER = 0.17F, SCRAPS_STAIN = 0.14F;
	/** The scraps dried there as the body rotted ({@link Wear#DRY_BIT}): old hide, not raw meat. */
	static final int DRY_SCRAPS = 1 << 11;
	/** Bone shows where something ate it ({@link CorpseEntity#eatenInto}): the one bit over the scorched parts'. */
	static final int EATEN = 1 << 31;
	/** More painted copies than this (16 KB each, mostly) and they're all let go, to be painted again as they're seen. */
	private static final int MOST_COPIES = 2048;
	private static final int CHARCOAL = 0x1A1512;
	/** Lava's scorch: how far toward charcoal (its darker ring round each face, nearly all the way), and one ember-dark fleck in this many pixels. */
	private static final float SCORCH_SHARE = 0.82F, SCORCH_RING = 0.95F;
	private static final int EMBER = 0x3A1608, SCORCH_EMBER_ONE_IN = 9;
	/** Painted copies: per model, original texture and state to copy. */
	private static final Map<Object, Map<String, Identifier>> DONE = new IdentityHashMap<>();
	private static int made;

	private Dressed() {
	}

	/**
	 * A whole beast roasting on the great spit: browning, cooked through, charred (bits beside the dressing's, client-only),
	 * from its doneness ({@code SpitBlockEntity}: 1 cooked, 2 burnt). The flesh is painted toward a roast's browns.
	 */
	public static final int ROAST_BROWNING = 1 << 8, ROAST_COOKED = 1 << 9, ROAST_CHARRED = 1 << 10;
	/** How far the flesh goes toward each roast's colour. */
	private static final int ROAST = 0x9A5A24, CHAR = 0x2E1A10;

	public static int roasted(float doneness) {
		return doneness >= 1.6F ? ROAST_CHARRED : doneness >= 1.0F ? ROAST_COOKED : doneness >= 0.4F ? ROAST_BROWNING : 0;
	}

	public static void mark(EntityRenderState state, int dressed) {
		state.setData(KEY, dressed == 0 ? null : dressed);
	}

	/** The texture to draw a body with: {@code texture} skinned or gutted if the state is such a carcass's. */
	public static Identifier texture(Model<?> model, Object state, Identifier texture) {
		Integer dressed = state instanceof EntityRenderState renderState ? renderState.getData(KEY) : null;
		if (dressed == null) {
			return texture;
		}
		return DONE.computeIfAbsent(model, m -> new HashMap<>()).computeIfAbsent(texture + "#" + dressed, k -> paint(model, texture, dressed, RotPaint.Coat.SKIN));
	}

	/**
	 * As above, for a body drawn without the game's model parts (Jaymo's Powers' dinosaurs, Andy 2026-12-01: "do they
	 * decompose"): rot, bare bone, char, ice, a roast and a skinned hide are painted on the same; a belly cut and gutted
	 * ribs, which need the model's trunk, aren't.
	 */
	public static Identifier texture(Object state, Identifier texture) {
		Integer dressed = state instanceof EntityRenderState renderState ? renderState.getData(KEY) : null;
		if (dressed == null) {
			return texture;
		}
		return DONE.computeIfAbsent(texture, m -> new HashMap<>()).computeIfAbsent(texture + "#" + dressed, k -> paint(null, texture, dressed, RotPaint.Coat.SKIN));
	}

	private static Identifier paint(@org.jspecify.annotations.Nullable Model<?> model, Identifier texture, int dressed, RotPaint.Coat coat) {
		NativeImage painted = ClosedEyes.pixels(texture);
		if (painted == null) {
			return texture;
		}
		if ((dressed & CorpseEntity.DRESSED_SKINNED) != 0) {
			flesh(painted);
		}
		if (model == null) {
			// no trunk to find: no cut or ribs
		} else if ((dressed & CorpseEntity.DRESSED_GUTTED) != 0) {
			ribs(painted, trunkFaces(model.root()), (dressed & OPEN_RIBS) != 0);
		} else if ((dressed >> CorpseEntity.DRESSED_CUT_SHIFT & CorpseEntity.DRESSED_CUT_MASK) != 0) {
			cut(painted, trunkFaces(model.root()), dressed >> CorpseEntity.DRESSED_CUT_SHIFT & CorpseEntity.DRESSED_CUT_MASK);
		}
		if ((dressed & ROAST_CHARRED) != 0) {
			roast(painted, CHAR, 0.8F);
		} else if ((dressed & ROAST_COOKED) != 0) {
			roast(painted, ROAST, 0.7F);
		} else if ((dressed & ROAST_BROWNING) != 0) {
			roast(painted, ROAST, 0.35F);
		}
		if ((dressed >> WEAR_SHIFT & Wear.PAINT_MASK) != 0) {
			RotPaint.Regions regions = model == null ? null : regions(model.root(), painted.getWidth(), painted.getHeight());
			repaint(painted, pixels -> RotPaint.weather(pixels, painted.getWidth(), regions, dressed >> WEAR_SHIFT & Wear.PAINT_MASK, coat,
				(dressed & EATEN) != 0));
		}
		if ((dressed >> SCRAPS_SHIFT & SCRAPS_MASK) != 0) {
			int level = dressed >> SCRAPS_SHIFT & SCRAPS_MASK;
			repaint(painted, pixels -> RotPaint.scraps(pixels, painted.getWidth(), SCRAPS_COVER * level, SCRAPS_STAIN * level, (dressed & DRY_SCRAPS) != 0));
		}
		int scorched = dressed >> com.jaymoskitchen.corpse.Scorch.SHIFT & com.jaymoskitchen.corpse.Scorch.MASK;
		if (model != null && scorched != 0) {
			scorch(painted, model.root(), scorched);
		}
		Identifier id = JaymosKitchen.id("dressed/" + texture.getNamespace() + "/" + texture.getPath().replace(".png", "") + "_" + made++);
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(id::toString, painted));
		return id;
	}

	/**
	 * One of the layers MCA draws a person with (it draws no body of its own under them): its skin, clothes, hair or face,
	 * each rotting its own way ({@link RotPaint.Coat}). {@code texture} itself for anyone alive.
	 */
	static Identifier layer(Model<?> model, Object state, Identifier texture, RotPaint.Coat coat) {
		Integer dressed = state instanceof EntityRenderState renderState ? renderState.getData(KEY) : null;
		if (dressed == null || (dressed & Wear.PAINT_MASK << WEAR_SHIFT) == 0) {
			return texture;
		}
		int wear = dressed & (Wear.PAINT_MASK << WEAR_SHIFT | EATEN);
		return DONE.computeIfAbsent(model, m -> new HashMap<>()).computeIfAbsent(texture + "#" + wear + coat, k -> paint(model, texture, wear, coat));
	}

	/** {@code tint} (a skin's or hair's own colour, which MCA lays over a pale texture) as the rot takes it: gone by bare bone. */
	static int tint(Object state, int tint) {
		Integer dressed = state instanceof EntityRenderState renderState ? renderState.getData(KEY) : null;
		if (dressed == null) {
			return tint;
		}
		int wear = dressed >> WEAR_SHIFT;
		float k = Math.max(Wear.get(wear, Wear.DARK) * 0.05F, Math.min(Wear.get(wear, Wear.BARE), Wear.LEVELS) / (float) Wear.LEVELS);
		return k <= 0.0F ? tint : ARGB.srgbLerp(Math.min(1.0F, k), tint, tint | 0xFFFFFF);
	}

	/** Between frames: the painted copies are let go if there are too many ({@link #MOST_COPIES}). */
	public static void trim() {
		int copies = 0;
		for (Map<String, Identifier> each : DONE.values()) {
			copies += each.size();
		}
		if (copies > MOST_COPIES) {
			clear();
		}
	}

	/** Every painted copy let go. */
	public static void clear() {
		for (Map<String, Identifier> copies : DONE.values()) {
			for (Identifier id : copies.values()) {
				if (id.getPath().startsWith("dressed/")) {
					Minecraft.getInstance().getTextureManager().release(id);
				}
			}
		}
		DONE.clear();
	}

	private static void repaint(NativeImage image, java.util.function.Consumer<int[]> painter) {
		int w = image.getWidth(), h = image.getHeight();
		int[] pixels = new int[w * h];
		for (int i = 0; i < pixels.length; i++) {
			pixels[i] = image.getPixel(i % w, i / w);
		}
		painter.accept(pixels);
		for (int i = 0; i < pixels.length; i++) {
			image.setPixel(i % w, i / w, pixels[i]);
		}
	}

	/** The parts of a player's second layer of skin: clothes or hair, painted as such. */
	private static final java.util.Set<String> COVERS = java.util.Set.of("jacket", "right_sleeve", "left_sleeve", "right_pants", "left_pants", "hat");

	/** Which part of the body each pixel of {@code root}'s texture is drawn on, and how late the rot gets there ({@link RotPaint.Regions}). */
	static RotPaint.Regions regions(ModelPart root, int width, int height) {
		RotPaint.Regions regions = new RotPaint.Regions(width * height);
		boolean person = Severed.part(root, 1) != null && root.hasChild("right_arm");
		root.visit(new PoseStack(), (pose, path, index, cube) -> {
			int bit = scorchPart(path);
			if (bit == 0) {
				return;
			}
			int part = bit == com.jaymoskitchen.corpse.Scorch.TRUNK ? RotPaint.TRUNK : bit == com.jaymoskitchen.corpse.Scorch.HEAD ? RotPaint.HEAD : RotPaint.LIMB;
			int cover = COVERS.contains(path.substring(path.lastIndexOf('/') + 1)) ? RotPaint.COVER : 0;
			for (ModelPart.Polygon polygon : cube.polygons) {
				float[] uv = rect(polygon);
				int x0 = Math.max(0, Math.round(uv[0] * width)), y0 = Math.max(0, Math.round(uv[1] * height));
				int x1 = Math.min(width, Math.round(uv[2] * width)), y1 = Math.min(height, Math.round(uv[3] * height));
				boolean end = y1 - y0 <= x1 - x0;
				boolean face = person && part == RotPaint.HEAD && cover == 0 && path.endsWith("head") && polygon.normal().z() < -0.5F;
				for (int y = y0; y < y1; y++) {
					for (int x = x0; x < x1; x++) {
						float across = Math.abs((x + 0.5F - x0) / (x1 - x0) * 2.0F - 1.0F), down = (y + 0.5F - y0) / (y1 - y0);
						int i = y * width + x;
						boolean eye = face && down > 0.42F && down < 0.68F && across > 0.22F && across < 0.8F;
						regions.part[i] = (byte) (part | cover | (eye ? RotPaint.EYE : 0));
						// a belly from its middle out, a skull all over, a limb from where it joins down to the hand or foot
						regions.far[i] = part == RotPaint.TRUNK ? Math.min(1.0F, (float) Math.hypot(across, down * 2.0F - 1.1F) * 0.8F)
							: part == RotPaint.HEAD ? 0.2F : end ? 0.8F : down;
					}
				}
			}
		});
		return regions;
	}

	/** A face's place on the texture (u0, v0, u1, v1, shares of it). */
	private static float[] rect(ModelPart.Polygon polygon) {
		float u0 = Float.MAX_VALUE, v0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
		for (ModelPart.Vertex vertex : polygon.vertices()) {
			u0 = Math.min(u0, vertex.u());
			v0 = Math.min(v0, vertex.v());
			u1 = Math.max(u1, vertex.u());
			v1 = Math.max(v1, vertex.v());
		}
		return new float[] {u0, v0, u1, v1};
	}

	private static int hash(int x, int y, int salt) {
		int n = x * 374761393 + y * 668265263 + salt * 1274126177;
		n = (n ^ n >>> 13) * 1274126177;
		return (n ^ n >>> 16) & 0xFFFF;
	}

	private static void flesh(NativeImage image) {
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getPixel(x, y);
				if (ARGB.alpha(argb) == 0) {
					continue;
				}
				int lum = (ARGB.red(argb) * 299 + ARGB.green(argb) * 587 + ARGB.blue(argb) * 114) / 1000;
				float shade = SHADE_BASE + SHADE_SPAN * lum / 255.0F + (hash(x, y, 0) % 5 - 2) * 0.015F;
				int colour = hash(x / 2, y, 1) % FAT_ONE_IN == 0 ? FAT : hash(x, y / 2, 2) % DARK_ONE_IN == 0 ? DARK_MUSCLE : MUSCLE;
				image.setPixel(x, y, ARGB.color(ARGB.alpha(argb), Math.min(255, (int) ((colour >> 16 & 0xFF) * shade)),
					Math.min(255, (int) ((colour >> 8 & 0xFF) * shade)), Math.min(255, (int) ((colour & 0xFF) * shade))));
			}
		}
	}

	/** {@code texture} (a skeleton's, drawn without its model's parts) with the scraps of {@code dressed} on it ({@link CorpseRenderer#scraps}); as it is at 0. */
	static Identifier withScraps(Identifier texture, int dressed) {
		if (dressed == 0) {
			return texture;
		}
		return DONE.computeIfAbsent(texture, m -> new HashMap<>()).computeIfAbsent(texture + "#" + dressed, k -> paint(null, texture, dressed, RotPaint.Coat.SKIN));
	}

	private static void roast(NativeImage image, int colour, float amount) {
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getPixel(x, y);
				if (ARGB.alpha(argb) == 0) {
					continue;
				}
				float a = amount + (hash(x, y, 4) % 7 - 3) * 0.03F;
				image.setPixel(x, y, ARGB.color(ARGB.alpha(argb), (int) net.minecraft.util.Mth.lerp(a, ARGB.red(argb), colour >> 16 & 0xFF),
					(int) net.minecraft.util.Mth.lerp(a, ARGB.green(argb), colour >> 8 & 0xFF), (int) net.minecraft.util.Mth.lerp(a, ARGB.blue(argb), colour & 0xFF)));
			}
		}
	}

	private static void ribs(NativeImage image, List<float[]> faces, boolean open) {
		List<int[]> rects = new ArrayList<>();
		int smallest = Integer.MAX_VALUE;
		for (float[] face : faces) {
			int[] rect = {Math.max(0, Math.round(face[0] * image.getWidth())), Math.max(0, Math.round(face[1] * image.getHeight())),
				Math.min(image.getWidth(), Math.round(face[2] * image.getWidth())), Math.min(image.getHeight(), Math.round(face[3] * image.getHeight()))};
			if (rect[2] > rect[0] && rect[3] > rect[1]) {
				rects.add(rect);
				smallest = Math.min(smallest, (rect[2] - rect[0]) * (rect[3] - rect[1]));
			}
		}
		for (int[] rect : rects) {
			boolean wide = rect[2] - rect[0] >= rect[3] - rect[1];
			boolean end = (rect[2] - rect[0]) * (rect[3] - rect[1]) <= smallest;
			for (int y = rect[1]; y < rect[3]; y++) {
				for (int x = rect[0]; x < rect[2]; x++) {
					int argb = image.getPixel(x, y);
					if (ARGB.alpha(argb) == 0) {
						continue;
					}
					boolean edge = x == rect[0] || x == rect[2] - 1 || y == rect[1] || y == rect[3] - 1;
					int along = wide ? x - rect[0] : y - rect[1];
					if (open && !end && !edge && along * 4 < (wide ? rect[2] - rect[0] : rect[3] - rect[1]) * 3) {
						image.setPixel(x, y, 0);
						continue;
					}
					int colour = !end && !edge && along % RIB_EVERY == 1 ? RIB : HOLLOW + (hash(x, y, 3) % 5 * 4 << 16);
					// the insides slump out along the lower side of the opening
					boolean low = (wide ? y - rect[1] : x - rect[0]) * 5 >= (wide ? rect[3] - rect[1] : rect[2] - rect[0]) * 3;
					if (!end && !edge && low && colour != RIB && hash(x / 2, y, 9) % 3 != 0) {
						colour = (x + y) % 3 == 0 ? GUT_DARK : GUT;
					}
					image.setPixel(x, y, ARGB.color(ARGB.alpha(argb), colour >> 16 & 0xFF, colour >> 8 & 0xFF, colour & 0xFF));
				}
			}
		}
	}

	/**
	 * The cut along the belly after {@code strokes} strokes of {@link com.jaymoskitchen.corpse.Gutting#CUT_STROKES}: a dark line
	 * along the middle of the long side of each face of the trunk's box (but its two ends), with a raw lip each side, as long
	 * as the strokes made so far.
	 */
	private static void cut(NativeImage image, List<float[]> faces, int strokes) {
		float reach = Math.min(1.0F, strokes / (float) com.jaymoskitchen.corpse.Gutting.CUT_STROKES);
		int smallest = Integer.MAX_VALUE;
		List<int[]> rects = new ArrayList<>();
		for (float[] face : faces) {
			int[] rect = {Math.max(0, Math.round(face[0] * image.getWidth())), Math.max(0, Math.round(face[1] * image.getHeight())),
				Math.min(image.getWidth(), Math.round(face[2] * image.getWidth())), Math.min(image.getHeight(), Math.round(face[3] * image.getHeight()))};
			if (rect[2] > rect[0] && rect[3] > rect[1]) {
				rects.add(rect);
				smallest = Math.min(smallest, (rect[2] - rect[0]) * (rect[3] - rect[1]));
			}
		}
		for (int[] rect : rects) {
			if ((rect[2] - rect[0]) * (rect[3] - rect[1]) <= smallest) {
				continue;
			}
			boolean wide = rect[2] - rect[0] >= rect[3] - rect[1];
			int length = wide ? rect[2] - rect[0] : rect[3] - rect[1];
			int mid = wide ? (rect[1] + rect[3]) / 2 : (rect[0] + rect[2]) / 2;
			for (int along = 0; along < Math.round(length * reach); along++) {
				for (int across = -1; across <= 1; across++) {
					int x = wide ? rect[0] + along : mid + across, y = wide ? mid + across : rect[1] + along;
					if (x < rect[0] || x >= rect[2] || y < rect[1] || y >= rect[3]) {
						continue;
					}
					int argb = image.getPixel(x, y);
					if (ARGB.alpha(argb) == 0) {
						continue;
					}
					int colour = across == 0 ? CUT : CUT_LIP;
					image.setPixel(x, y, ARGB.color(ARGB.alpha(argb), colour >> 16 & 0xFF, colour >> 8 & 0xFF, colour & 0xFF));
				}
			}
		}
	}

	/**
	 * Where lava touched it ({@link com.jaymoskitchen.corpse.Scorch}): every face of the scorched parts' boxes (head, an arm,
	 * a leg, the trunk; a part's own overlay, a sleeve or a hat, with it) turned to charcoal, ragged with ember-dark flecks,
	 * and a darker ring round the edge of each face where the burn stops. The rest of the body is left as it was.
	 */
	private static void scorch(NativeImage image, ModelPart root, int scorched) {
		List<float[]> faces = new ArrayList<>();
		root.visit(new PoseStack(), (pose, path, index, cube) -> {
			int part = scorchPart(path);
			if (part != 0 && (scorched & part) != 0) {
				for (ModelPart.Polygon polygon : cube.polygons) {
					float u0 = Float.MAX_VALUE, v0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
					for (ModelPart.Vertex vertex : polygon.vertices()) {
						u0 = Math.min(u0, vertex.u());
						v0 = Math.min(v0, vertex.v());
						u1 = Math.max(u1, vertex.u());
						v1 = Math.max(v1, vertex.v());
					}
					faces.add(new float[] {u0, v0, u1, v1});
				}
			}
		});
		for (float[] face : faces) {
			int x0 = Math.max(0, Math.round(face[0] * image.getWidth())), y0 = Math.max(0, Math.round(face[1] * image.getHeight()));
			int x1 = Math.min(image.getWidth(), Math.round(face[2] * image.getWidth())), y1 = Math.min(image.getHeight(), Math.round(face[3] * image.getHeight()));
			for (int y = y0; y < y1; y++) {
				for (int x = x0; x < x1; x++) {
					int argb = image.getPixel(x, y);
					if (ARGB.alpha(argb) == 0) {
						continue;
					}
					float lum = (ARGB.red(argb) * 299 + ARGB.green(argb) * 587 + ARGB.blue(argb) * 114) / 1000.0F;
					float shade = 0.75F + 0.25F * lum / 255.0F;
					boolean ring = x == x0 || x == x1 - 1 || y == y0 || y == y1 - 1;
					float k = ring ? SCORCH_RING : Math.min(1.0F, SCORCH_SHARE + (hash(x, y, 21) % 7 - 3) * 0.03F);
					int colour = !ring && hash(x, y, 22) % SCORCH_EMBER_ONE_IN == 0 ? EMBER : CHARCOAL;
					float r = ARGB.red(argb), g = ARGB.green(argb), b = ARGB.blue(argb);
					r += ((colour >> 16 & 0xFF) * shade - r) * k;
					g += ((colour >> 8 & 0xFF) * shade - g) * k;
					b += ((colour & 0xFF) * shade - b) * k;
					image.setPixel(x, y, ARGB.color(ARGB.alpha(argb), Math.min(255, (int) r), Math.min(255, (int) g), Math.min(255, (int) b)));
				}
			}
		}
	}

	/**
	 * The scorch bit of the part a box at {@code path} belongs to: the deepest name along it that's a head, an arm, a leg
	 * ({@link Severed}'s names) or a trunk; 0 if none is.
	 */
	private static int scorchPart(String path) {
		String[] names = path.split("/");
		for (int i = names.length - 1; i >= 0; i--) {
			for (int bit = 0; bit < 5; bit++) {
				for (String name : Severed.names(bit)) {
					if (names[i].equals(name)) {
						return 1 << bit;
					}
				}
			}
			for (String trunk : TRUNKS) {
				if (names[i].equalsIgnoreCase(trunk)) {
					return com.jaymoskitchen.corpse.Scorch.TRUNK;
				}
			}
		}
		return 0;
	}

	/** The texture rectangles (u0, v0, u1, v1, as shares of the texture) of every face of the trunk's biggest box. */
	private static List<float[]> trunkFaces(ModelPart root) {
		String[] trunk = {null};
		root.visit(new PoseStack(), (pose, path, index, cube) -> {
			String at = trunkPath(path);
			if (at != null && (trunk[0] == null || at.length() < trunk[0].length())) {
				trunk[0] = at;
			}
		});
		List<float[]> faces = new ArrayList<>();
		if (trunk[0] == null) {
			return faces;
		}
		ModelPart.Cube[] biggest = {null};
		root.visit(new PoseStack(), (pose, path, index, cube) -> {
			if (path.equals(trunk[0]) && (biggest[0] == null || volume(cube) > volume(biggest[0]))) {
				biggest[0] = cube;
			}
		});
		if (biggest[0] == null) {
			return faces;
		}
		for (ModelPart.Polygon polygon : biggest[0].polygons) {
			float u0 = Float.MAX_VALUE, v0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				u0 = Math.min(u0, vertex.u());
				v0 = Math.min(v0, vertex.v());
				u1 = Math.max(u1, vertex.u());
				v1 = Math.max(v1, vertex.v());
			}
			faces.add(new float[] {u0, v0, u1, v1});
		}
		return faces;
	}

	private static float volume(ModelPart.Cube cube) {
		return (cube.maxX - cube.minX) * (cube.maxY - cube.minY) * (cube.maxZ - cube.minZ);
	}

	/** The path up to the first part named as a trunk; null if there's none. */
	private static String trunkPath(String path) {
		int from = 0;
		while (from <= path.length()) {
			int slash = path.indexOf('/', from);
			int to = slash < 0 ? path.length() : slash;
			String name = path.substring(from, to);
			for (String trunk : TRUNKS) {
				if (name.equalsIgnoreCase(trunk)) {
					return path.substring(0, to);
				}
			}
			if (slash < 0) {
				return null;
			}
			from = slash + 1;
		}
		return null;
	}
}
