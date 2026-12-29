package com.jaymospowers.client.wreaths;

import com.geckolib.cache.GeckoLibResources;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.wreaths.SigilWreath;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The nine wreaths' suits as armour (Andy, 2026-12-28: "what if the wreath imbued the actual armor sets the watchers wear?"): each is the Fantasy
 * Armor set nearest to what its element's people wear, darkened or lightened in the wreath's colour, with its trim alight. Nothing of that mod
 * is copied here (it's all rights reserved): its model and texture are read as the game has them loaded, and the colouring is done in memory.
 * No headgear. Without Fantasy Armor {@link #renderBone} says no and {@link WreathLayer} draws {@link WreathSuitMesh}'s suit.
 *
 * <p>Cost: two draws a bone and at most 198 quads each time over, for a wearer alone; a set's textures are coloured once, when it's first seen.
 */
final class WreathFantasyArmor {
	private static final String MOD = "fantasy_armor";
	private static final float SLIM_SCALE = 0.78F;

	/** Where our bones turn: {@link WreathSuitMesh#PIVOTS}. */
	private static final float[][] PIVOTS = WreathSuitMesh.PIVOTS;

	private record Style(
		String set,
		float valueScale,
		float valueLift,
		int tintR, int tintG, int tintB,
		float tintStrength,
		int glowLowR, int glowLowG, int glowLowB,
		int glowHighR, int glowHighG, int glowHighB,
		float glowShare,
		float trimLumMin
	) {
	}

	/** Each wreath's set and colouring, in {@link SigilWreath}'s order. None of the sets named after other games' characters. */
	private static final Style[] STYLES = {
		// RESOLVE (Earth — Hillside / Druid Farwatcher)
		new Style("forgotten_trace", 0.68F, 0.0F, 36, 130, 58, 0.45F, 48, 195, 86, 205, 255, 210, 0.075F, 0.40F),
		// HOPE (Water — Sea / Mage Farwatcher)
		new Style("wandering_wizard", 0.72F, 0.0F, 28, 118, 210, 0.48F, 45, 175, 255, 215, 248, 255, 0.085F, 0.42F),
		// WRATH (Fire — Burning Mountain / Ash)
		new Style("dark_lord", 0.62F, 0.0F, 175, 38, 22, 0.42F, 235, 78, 28, 255, 228, 165, 0.080F, 0.38F),
		// DREAD (Lightning — Storm / High Peaks)
		new Style("golden_horns", 0.68F, 0.0F, 195, 145, 24, 0.40F, 245, 192, 42, 255, 250, 210, 0.080F, 0.46F),
		// AVARICE (Blood — Vampire Hold / Hunters)
		new Style("evening_ghost", 0.64F, 0.0F, 175, 66, 20, 0.44F, 238, 114, 38, 255, 222, 172, 0.095F, 0.36F),
		// MERCY (Air — Sky Folk Wind-Faith)
		new Style("wind_worshipper", 0.74F, 0.0F, 75, 86, 215, 0.48F, 105, 120, 255, 225, 232, 255, 0.085F, 0.44F),
		// DEVOTION (Ice — Glacia / Mist-Guard)
		new Style("fog_guard", 1.08F, 18.0F, 168, 128, 240, 0.40F, 168, 95, 255, 242, 228, 255, 0.080F, 0.52F),
		// ECLIPSE (Death — Deep Dark / Barrow Wardens)
		new Style("grave_sentinel", 0.52F, 0.0F, 58, 44, 96, 0.35F, 138, 86, 240, 236, 222, 255, 0.075F, 0.40F),
		// DAWN (Restoration — Solmere / Dawnwatch)
		new Style("dawncrest", 1.18F, 28.0F, 255, 244, 214, 0.42F, 245, 200, 92, 255, 252, 236, 0.085F, 0.58F),
	};

	/** One face: its four corners as x, y, z (blocks, from the bone's pivot as its model part has them), u and v. */
	private record Quad(float[] corners, float nx, float ny, float nz) {
	}

	/** {@code front}: how far (pixels) the breastplate comes out before the body's middle, where the wreath hangs. */
	private record Baked(Quad[][] byBone, Identifier baseTex, Identifier glowTex, float front) {
	}

	private static final Baked[] CACHE = new Baked[SigilWreath.values().length];
	private static final boolean[] TRIED = new boolean[SigilWreath.values().length];

	private WreathFantasyArmor() {
	}

	static void init() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(JaymosPowers.id("wreath_armor"), (ResourceManagerReloadListener) manager -> forget());
	}

	/** The packs were loaded anew: make every set again from what they have now. */
	private static void forget() {
		for (Baked baked : CACHE) {
			if (baked != null) {
				Minecraft.getInstance().getTextureManager().release(baked.baseTex);
				Minecraft.getInstance().getTextureManager().release(baked.glowTex);
			}
		}
		Arrays.fill(CACHE, null);
		Arrays.fill(TRIED, false);
	}

	/** How far out (pixels) the wreath has to hang to be seen over {@code wreath}'s breastplate, or 0 without one. */
	static float front(SigilWreath wreath) {
		Baked baked = load(wreath);
		return baked == null ? 0.0F : baked.front;
	}

	/**
	 * Draws one bone of {@code wreath}'s suit, {@code clock} seconds into its forming: the body first, then the arms, then the legs, whole as
	 * the suit closes ({@link WreathLayer#UP}).
	 *
	 * @return false if there's no Fantasy Armor to draw it from
	 */
	static boolean renderBone(PoseStack poseStack, SubmitNodeCollector collector, SigilWreath wreath, int bone,
		boolean slim, float clock, float time, int lightCoords) {
		Baked baked = load(wreath);
		if (baked == null) {
			return false;
		}
		Quad[] quads = baked.byBone[bone];
		if (quads.length == 0) {
			return true;
		}
		float start = bone == WreathSuitMesh.BODY ? 0.0F : bone <= WreathSuitMesh.LEFT_ARM ? 0.28F : 0.55F;
		float p = Mth.clamp((clock / WreathLayer.UP - start) / 0.45F, 0.0F, 1.0F);
		if (p <= 0.001F) {
			return true;
		}
		float ease = p * p * (3.0F - 2.0F * p);
		float flash = p < 1.0F ? (1.0F - p) * 0.65F : 0.0F;
		float pulse = Math.min(1.0F, 0.86F + 0.14F * Mth.sin(time * 2.5F + bone * 0.7F) + flash);

		poseStack.pushPose();
		if (ease < 0.999F) {
			float swell = 1.0F + 0.10F * Mth.sin(ease * Mth.PI);
			poseStack.scale(swell, ease, swell);
		}
		if (slim && (bone == WreathSuitMesh.RIGHT_ARM || bone == WreathSuitMesh.LEFT_ARM)) {
			poseStack.scale(SLIM_SCALE, 1.0F, 1.0F);
		}

		int glowColor = argb(pulse);
		collector.submitCustomGeometry(poseStack, RenderTypes.armorCutoutNoCull(baked.baseTex),
			(pose, to) -> emit(to, pose, quads, 0xFFFFFFFF, lightCoords));
		collector.order(1).submitCustomGeometry(poseStack, RenderTypes.eyes(baked.glowTex),
			(pose, to) -> emit(to, pose, quads, glowColor, LightCoordsUtil.FULL_BRIGHT));
		poseStack.popPose();
		return true;
	}

	private static void emit(VertexConsumer to, PoseStack.Pose pose, Quad[] quads, int color, int light) {
		for (Quad q : quads) {
			float[] c = q.corners;
			for (int i = 0; i < 20; i += 5) {
				to.addVertex(pose, c[i], c[i + 1], c[i + 2]).setColor(color).setUv(c[i + 3], c[i + 4]).setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(light).setNormal(pose, q.nx, q.ny, q.nz);
			}
		}
	}

	private static int argb(float brightness) {
		int c = Mth.clamp((int) (255.0F * brightness), 0, 255);
		return 0xFF000000 | (c << 16) | (c << 8) | c;
	}

	// ---- loading & runtime imbuing ------------------------------------------------------------------------------------

	private static @Nullable Baked load(SigilWreath wreath) {
		int idx = wreath.ordinal();
		if (TRIED[idx]) {
			return CACHE[idx];
		}
		TRIED[idx] = true;
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return null;
		}
		Style style = STYLES[idx];
		Minecraft mc = Minecraft.getInstance();
		Optional<Resource> texture = mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath(MOD, "textures/armor/" + style.set + "_armor.png"));
		try {
			Quad[][] byBone = Plates.of(style.set);
			if (byBone == null || texture.isEmpty()) {
				return null;
			}
			Identifier baseOut = JaymosPowers.id("wreath_armor/" + wreath.id);
			Identifier glowOut = JaymosPowers.id("wreath_armor/" + wreath.id + "_glow");
			try (InputStream in = texture.get().open(); NativeImage src = NativeImage.read(in)) {
				NativeImage[] pair = imbue(src, style);
				mc.getTextureManager().register(baseOut, new DynamicTexture(baseOut::toString, pair[0]));
				mc.getTextureManager().register(glowOut, new DynamicTexture(glowOut::toString, pair[1]));
			}
			return CACHE[idx] = new Baked(byBone, baseOut, glowOut, front(byBone[WreathSuitMesh.BODY]));
		} catch (IOException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("No {} for the {} wreath's suit", style.set, wreath.id, e);
			return null;
		}
	}

	/** The furthest forward (pixels) of the faces that cross the middle of the chest. */
	private static float front(Quad[] body) {
		float down = (PIVOTS[WreathSuitMesh.BODY][1] - WreathSuitMesh.CHEST_Y) / 16.0F, front = 0.0F;
		for (Quad q : body) {
			float left = 9.0F, right = -9.0F, top = 9.0F, bottom = -9.0F, near = 9.0F;
			for (int i = 0; i < 20; i += 5) {
				left = Math.min(left, q.corners[i]);
				right = Math.max(right, q.corners[i]);
				top = Math.min(top, q.corners[i + 1]);
				bottom = Math.max(bottom, q.corners[i + 1]);
				near = Math.min(near, q.corners[i + 2]);
			}
			// (the wreath is about three pixels round)
			if (left < 0.15F && right > -0.15F && top < down + 0.15F && bottom > down - 0.15F) {
				front = Math.max(front, -near * 16.0F);
			}
		}
		return front;
	}

	private static NativeImage[] imbue(NativeImage src, Style s) {
		int w = src.getWidth(), h = src.getHeight();
		NativeImage base = new NativeImage(w, h, true);
		NativeImage glow = new NativeImage(w, h, true);
		float[][] lums = new float[h][w];
		int visible = 0;

		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int px = src.getPixel(x, y);
				if (ARGB.alpha(px) < 128) {
					continue;
				}
				visible++;
				int r = ARGB.red(px), g = ARGB.green(px), b = ARGB.blue(px);
				float lum = (0.299F * r + 0.587F * g + 0.114F * b) / 255.0F;
				lums[y][x] = lum;

				float nr = r * s.valueScale + s.valueLift;
				float ng = g * s.valueScale + s.valueLift;
				float nb = b * s.valueScale + s.valueLift;
				float t = s.tintStrength * (0.4F + 0.6F * lum);
				float lumScale = 0.35F + 0.85F * lum;
				nr = nr * (1.0F - t) + s.tintR * t * lumScale;
				ng = ng * (1.0F - t) + s.tintG * t * lumScale;
				nb = nb * (1.0F - t) + s.tintB * t * lumScale;

				base.setPixel(x, y, ARGB.color(255,
					Mth.clamp((int) nr, 0, 255),
					Mth.clamp((int) ng, 0, 255),
					Mth.clamp((int) nb, 0, 255)));
			}
		}

		// Score trim/bevel highlight pixels so only the top ~8% sharpest trim/engraving ridges glow
		int[] scores = new int[w * h];
		int[] coords = new int[w * h];
		int count = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				if (ARGB.alpha(base.getPixel(x, y)) == 0) {
					continue;
				}
				float lum = lums[y][x];
				if (lum < s.trimLumMin) {
					continue;
				}
				int px = src.getPixel(x, y);
				float warm = Math.max(0.0F, (Math.min(ARGB.red(px), ARGB.green(px)) - ARGB.blue(px)) / 255.0F);
				float ridge = 0.0F;
				if (x > 0) ridge = Math.max(ridge, ARGB.alpha(base.getPixel(x - 1, y)) == 0 ? 0.22F : lum - lums[y][x - 1]);
				if (x + 1 < w) ridge = Math.max(ridge, ARGB.alpha(base.getPixel(x + 1, y)) == 0 ? 0.22F : lum - lums[y][x + 1]);
				if (y > 0) ridge = Math.max(ridge, ARGB.alpha(base.getPixel(x, y - 1)) == 0 ? 0.22F : lum - lums[y - 1][x]);
				if (y + 1 < h) ridge = Math.max(ridge, ARGB.alpha(base.getPixel(x, y + 1)) == 0 ? 0.22F : lum - lums[y + 1][x]);
				float score = lum * 0.55F + ridge * 0.85F + warm * 1.15F;
				scores[count] = (int) (score * 10000.0F);
				coords[count] = (y << 16) | x;
				count++;
			}
		}

		// Partial selection of top `keep` pixels by score
		Integer[] order = new Integer[count];
		for (int i = 0; i < count; i++) {
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Integer.compare(scores[b], scores[a]));
		int keep = Math.min(count, Math.max(20, (int) (visible * s.glowShare)));
		for (int rank = 0; rank < keep; rank++) {
			int packed = coords[order[rank]];
			int x = packed & 0xFFFF, y = packed >>> 16;
			float k = 1.0F - (rank / (float) Math.max(1, keep - 1));
			int gr = (int) Mth.lerp(k, s.glowLowR, s.glowHighR);
			int gg = (int) Mth.lerp(k, s.glowLowG, s.glowHighG);
			int gb = (int) Mth.lerp(k, s.glowLowB, s.glowHighB);
			glow.setPixel(x, y, ARGB.color(255, gr, gg, gb));
		}
		return new NativeImage[] {base, glow};
	}

	// ---- its model ------------------------------------------------------------------------------------------------------

	/**
	 * A set's plates from GeckoLib's own reading of its model, so they sit and tilt as they do on somebody wearing the set. On its own, so
	 * GeckoLib is only asked for once Fantasy Armor is known to be here.
	 */
	private static final class Plates {
		/** The model's bones that go with each of ours. */
		private static final String[] BIPED = {"bipedBody", "bipedRightArm", "bipedLeftArm", "bipedRightLeg", "bipedLeftLeg"};

		/** {@code set}'s plates for each bone, or null if it has no such model. */
		static Quad @Nullable [][] of(String set) {
			BakedGeoModel model = GeckoLibResources.getBakedModels().getModel(Identifier.fromNamespaceAndPath(MOD, set + "_armor"));
			if (model == null || model.isMissingno()) {
				return null;
			}
			Quad[][] byBone = new Quad[BIPED.length][];
			for (int bone = 0; bone < BIPED.length; bone++) {
				List<Quad> quads = new ArrayList<>();
				float[] pivot = PIVOTS[bone];
				model.getBone(BIPED[bone]).ifPresent(from -> add(from, new Matrix4f(), pivot, quads));
				byBone[bone] = quads.toArray(Quad[]::new);
			}
			return byBone;
		}

		private static void add(GeoBone bone, Matrix4f parent, float[] pivot, List<Quad> quads) {
			if (bone.name().equals("armorCapeEpicFight")) {
				return;
			}
			Matrix4f at = turned(parent, bone.pivotX(), bone.pivotY(), bone.pivotZ(), bone.baseRotX(), bone.baseRotY(), bone.baseRotZ());
			if (bone instanceof CuboidGeoBone cubes) {
				for (GeoCube cube : cubes.cubes) {
					Matrix4f its = turned(at, (float) cube.pivot().x, (float) cube.pivot().y, (float) cube.pivot().z,
						(float) cube.rotation().x, (float) cube.rotation().y, (float) cube.rotation().z);
					for (GeoQuad quad : cube.quads()) {
						if (quad != null) {
							quads.add(quad(quad, its, pivot));
						}
					}
				}
			}
			for (GeoBone child : bone.children()) {
				add(child, at, pivot, quads);
			}
		}

		/** Pivots are in pixels, turns in radians. */
		private static Matrix4f turned(Matrix4f from, float x, float y, float z, float turnX, float turnY, float turnZ) {
			return new Matrix4f(from).translate(x / 16.0F, y / 16.0F, z / 16.0F).rotateZYX(turnZ, turnY, turnX).translate(-x / 16.0F, -y / 16.0F, -z / 16.0F);
		}

		/** GeckoLib's x runs to the wearer's right and its y up from the feet; a model part's run left, and down from its pivot. */
		private static Quad quad(GeoQuad quad, Matrix4f at, float[] pivot) {
			float[] corners = new float[20];
			for (int i = 0; i < 4; i++) {
				GeoVertex v = quad.vertices()[i];
				Vector3f p = at.transformPosition(new Vector3f(v.posX(), v.posY(), v.posZ()));
				corners[i * 5] = -p.x - pivot[0] / 16.0F;
				corners[i * 5 + 1] = pivot[1] / 16.0F - p.y;
				corners[i * 5 + 2] = p.z - pivot[2] / 16.0F;
				corners[i * 5 + 3] = v.texU();
				corners[i * 5 + 4] = v.texV();
			}
			Vector3f normal = at.transformDirection(quad.normalVec()).normalize();
			return new Quad(corners, -normal.x, -normal.y, normal.z);
		}
	}
}
