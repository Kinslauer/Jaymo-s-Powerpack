package com.jaymoskingdoms.client.starlight;

import com.geckolib.cache.GeckoLibResources;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.cache.model.GeoQuad;
import com.geckolib.cache.model.GeoVertex;
import com.geckolib.cache.model.cuboid.CuboidGeoBone;
import com.geckolib.cache.model.cuboid.GeoCube;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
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
 * What the Gatekeeper wears, stage by stage: Fantasy Armor's sets in his own colours (Andy, 2026-12-28). Nothing of that mod is copied here (it's
 * all rights reserved): its models and textures are read as the game has them loaded, and recoloured in memory. No helms, as his own dark face
 * and pale eyes show, and none of the sets' capes, as he has his own ({@link GatekeeperCloak}). His hood isn't part of a set either:
 * {@link TheGatekeeperRenderer} draws it. Without Fantasy Armor {@link #render} says no, and he has on what he always had.
 *
 * <p>Cost: two draws a bone at most and under 200 quads, for him and each false one in view; a look is coloured once, when it's first seen.
 */
final class GatekeeperOutfits {
	private static final String MOD = "fantasy_armor";
	private static final int BODY = 0, RIGHT_ARM = 1, LEFT_ARM = 2, RIGHT_LEG = 3, LEFT_LEG = 4, BONES = 5;

	/** Where {@link TheGatekeeperModel}'s parts turn, in pixels (x to his left, y up from the feet). His body turns at the waist. */
	private static final float[][] PIVOTS = {
		{0.0F, 12.0F, 0.0F},
		{-5.0F, 22.0F, 0.0F},
		{5.0F, 22.0F, 0.0F},
		{-2.0F, 12.0F, 0.0F},
		{2.0F, 12.0F, 0.0F},
	};

	enum Look {
		/** His first stage: black cloth and dark steel, silver trim. */
		DARK("eclipse_soldier", PaletteMode.DARK),
		/** His second stage: white and pale grey, black trim. */
		WHITE("redeemer", PaletteMode.WHITE),
		/** His last, the Kingslayer's: red, white and gold. */
		THRONE("dawncrest", PaletteMode.THRONE),
		/** A master mage's: deep purple cloth. */
		MAGE_ROBES("wandering_wizard", PaletteMode.MAGE);

		final String fantasySet;
		final PaletteMode mode;

		Look(String fantasySet, PaletteMode mode) {
			this.fantasySet = fantasySet;
			this.mode = mode;
		}
	}

	private enum PaletteMode {
		DARK, WHITE, THRONE, MAGE
	}

	/** One face: its four corners as x, y, z (blocks, from the bone's pivot as its model part has them), u and v. */
	private record Quad(float[] corners, float nx, float ny, float nz) {
	}

	private record Baked(Quad[][] byBone, Identifier baseTex, @Nullable Identifier glowTex) {
	}

	private static final Baked[] CACHE = new Baked[Look.values().length];
	private static final boolean[] TRIED = new boolean[Look.values().length];

	private GatekeeperOutfits() {
	}

	static void init() {
		ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(JaymosKingdoms.id("gatekeeper_outfits"), (ResourceManagerReloadListener) manager -> forget());
	}

	/** The packs were loaded anew: make every look again from what they have now. */
	private static void forget() {
		for (Baked baked : CACHE) {
			if (baked != null) {
				Minecraft.getInstance().getTextureManager().release(baked.baseTex);
				if (baked.glowTex != null) {
					Minecraft.getInstance().getTextureManager().release(baked.glowTex);
				}
			}
		}
		Arrays.fill(CACHE, null);
		Arrays.fill(TRIED, false);
	}

	/**
	 * Draws {@code look} on {@code model} as it's posed.
	 *
	 * @return false if there's no Fantasy Armor to draw it from
	 */
	static boolean render(PoseStack poseStack, SubmitNodeCollector collector, TheGatekeeperModel model, Look look, int lightCoords, int overlay) {
		Baked baked = load(look);
		if (baked == null) {
			return false;
		}
		ModelPart root = model.rootPart();
		ModelPart body = model.bodyPart();
		for (int bone = 0; bone < BONES; bone++) {
			Quad[] quads = baked.byBone[bone];
			if (quads.length == 0) {
				continue;
			}
			poseStack.pushPose();
			root.translateAndRotate(poseStack);
			switch (bone) {
				case BODY -> body.translateAndRotate(poseStack);
				case RIGHT_ARM -> {
					body.translateAndRotate(poseStack);
					model.rightArmPart().translateAndRotate(poseStack);
				}
				case LEFT_ARM -> {
					body.translateAndRotate(poseStack);
					model.leftArmPart().translateAndRotate(poseStack);
				}
				case RIGHT_LEG -> model.rightLegPart().translateAndRotate(poseStack);
				case LEFT_LEG -> model.leftLegPart().translateAndRotate(poseStack);
			}
			collector.submitCustomGeometry(poseStack, RenderTypes.armorCutoutNoCull(baked.baseTex),
				(pose, to) -> emit(to, pose, quads, lightCoords, overlay));
			if (baked.glowTex != null) {
				collector.order(1).submitCustomGeometry(poseStack, RenderTypes.eyes(baked.glowTex),
					(pose, to) -> emit(to, pose, quads, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY));
			}
			poseStack.popPose();
		}
		return true;
	}

	private static void emit(VertexConsumer to, PoseStack.Pose pose, Quad[] quads, int light, int overlay) {
		for (Quad q : quads) {
			float[] c = q.corners;
			for (int i = 0; i < 20; i += 5) {
				to.addVertex(pose, c[i], c[i + 1], c[i + 2]).setColor(0xFFFFFFFF).setUv(c[i + 3], c[i + 4]).setOverlay(overlay)
					.setLight(light).setNormal(pose, q.nx, q.ny, q.nz);
			}
		}
	}

	// ---- loading & runtime recolouring --------------------------------------------------------------------------------

	private static @Nullable Baked load(Look look) {
		int idx = look.ordinal();
		if (TRIED[idx]) {
			return CACHE[idx];
		}
		TRIED[idx] = true;
		if (!FabricLoader.getInstance().isModLoaded(MOD)) {
			return null;
		}
		Minecraft mc = Minecraft.getInstance();
		Optional<Resource> texture = mc.getResourceManager().getResource(Identifier.fromNamespaceAndPath(MOD, "textures/armor/" + look.fantasySet + "_armor.png"));
		try {
			Quad[][] byBone = Plates.of(look.fantasySet);
			if (byBone == null || texture.isEmpty()) {
				return null;
			}
			String name = "gatekeeper_outfit/" + look.name().toLowerCase(Locale.ROOT);
			Identifier baseOut = JaymosKingdoms.id(name), glowOut = JaymosKingdoms.id(name + "_glow");
			boolean lit;
			try (InputStream in = texture.get().open(); NativeImage src = NativeImage.read(in)) {
				NativeImage[] pair = recolour(src, look.mode);
				mc.getTextureManager().register(baseOut, new DynamicTexture(baseOut::toString, pair[0]));
				lit = pair[1] != null;
				if (lit) {
					mc.getTextureManager().register(glowOut, new DynamicTexture(glowOut::toString, pair[1]));
				}
			}
			return CACHE[idx] = new Baked(byBone, baseOut, lit ? glowOut : null);
		} catch (IOException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("No {} for the Gatekeeper", look.fantasySet, e);
			return null;
		}
	}

	private static NativeImage[] recolour(NativeImage src, PaletteMode mode) {
		int w = src.getWidth(), h = src.getHeight();
		NativeImage base = new NativeImage(w, h, true);
		NativeImage glow = (mode == PaletteMode.THRONE || mode == PaletteMode.MAGE) ? new NativeImage(w, h, true) : null;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int px = src.getPixel(x, y);
				if (ARGB.alpha(px) < 128) {
					continue;
				}
				int r = ARGB.red(px), g = ARGB.green(px), b = ARGB.blue(px);
				float lum = (0.299F * r + 0.587F * g + 0.114F * b) / 255.0F;
				float warm = Math.max(0.0F, (Math.min(r, g) - b) / 255.0F);
				float redness = (r - Math.max(g, b)) / 255.0F;
				int nr, ng, nb;
				switch (mode) {
					case DARK -> {
						if (lum >= 0.65F || warm > 0.22F) {
							float k = Mth.clamp(lum * 1.15F, 0.4F, 1.0F);
							nr = (int) (175 * k);
							ng = (int) (190 * k);
							nb = (int) (212 * k);
						} else if (lum < 0.45F) {
							float k = lum / 0.45F;
							nr = (int) Mth.lerp(k, 14, 34);
							ng = (int) Mth.lerp(k, 10, 36);
							nb = (int) Mth.lerp(k, 26, 48);
						} else {
							float k = (lum - 0.45F) / 0.55F;
							nr = (int) Mth.lerp(k, 34, 78);
							ng = (int) Mth.lerp(k, 36, 84);
							nb = (int) Mth.lerp(k, 48, 102);
						}
					}
					case WHITE -> {
						if (lum < 0.26F) {
							int v = (int) (18 + lum * 80);
							nr = v;
							ng = v;
							nb = v + 4;
						} else if (lum < 0.52F) {
							int v = (int) (112 + (lum - 0.26F) / 0.26F * 66);
							nr = v;
							ng = v;
							nb = v + 3;
						} else {
							int v = (int) (186 + (lum - 0.52F) / 0.48F * 62);
							nr = v;
							ng = v - 2;
							nb = v - 8;
						}
					}
					case THRONE -> {
						if (redness > 0.12F) {
							nr = (int) (95 + lum * 155);
							ng = (int) (14 + lum * 36);
							nb = (int) (20 + lum * 42);
						} else if (warm > 0.14F || lum > 0.78F) {
							nr = (int) (155 + lum * 100);
							ng = (int) (112 + lum * 115);
							nb = (int) (28 + lum * 62);
							if (glow != null && lum > 0.85F) {
								glow.setPixel(x, y, ARGB.color(255, 235, 192, 84));
							}
						} else {
							int v = (int) (145 + lum * 105);
							nr = v;
							ng = v - 3;
							nb = v - 10;
						}
					}
					default -> { // MAGE
						if (lum >= 0.68F || warm > 0.22F) {
							float k = Mth.clamp(lum * 1.15F, 0.4F, 1.0F);
							nr = (int) (186 * k);
							ng = (int) (152 * k);
							nb = (int) (230 * k);
							if (glow != null && lum > 0.78F) {
								glow.setPixel(x, y, ARGB.color(255, 178, 122, 248));
							}
						} else if (lum < 0.45F) {
							float k = lum / 0.45F;
							nr = (int) Mth.lerp(k, 28, 66);
							ng = (int) Mth.lerp(k, 12, 34);
							nb = (int) Mth.lerp(k, 46, 99);
						} else {
							float k = (lum - 0.45F) / 0.55F;
							nr = (int) Mth.lerp(k, 66, 118);
							ng = (int) Mth.lerp(k, 34, 72);
							nb = (int) Mth.lerp(k, 99, 168);
						}
					}
				}
				base.setPixel(x, y, ARGB.color(255, Mth.clamp(nr, 0, 255), Mth.clamp(ng, 0, 255), Mth.clamp(nb, 0, 255)));
			}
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
			if (bone.name().startsWith("armorCape")) {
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
