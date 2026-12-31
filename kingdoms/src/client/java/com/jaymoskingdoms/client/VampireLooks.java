package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.night.vampires.SleepingPrey;
import com.jaymoskingdoms.night.vampires.VampireMask;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * (0.7.24) What everyone sees of a vampire player: ashen skin on the face and hands always; at night, fangs and red
 * eyes that glow in the dark. Textures from {@code tools/gen_vampire_looks.py}, laid over the player's own skin. The
 * red eyes go where that skin's own eyes are ({@link #findEyes}), worked out once per skin; the stock texture's
 * spots (the default skins' eyes) are the fallback while a skin downloads or when no eyes can be told apart.
 */
public final class VampireLooks extends RenderLayer<AvatarRenderState, PlayerModel> {
	/** On a player's render state: 1 = a vampire by day, 2 = by night; absent for anyone else. */
	public static final RenderStateDataKey<Integer> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:vampire_look");

	/** (0.7.332) How ashen the skin shows (0-1, from how long since they fed: {@link Vampires#pallor}); absent for anyone who isn't a vampire. */
	public static final RenderStateDataKey<Float> PALLOR = RenderStateDataKey.create(() -> "jaymoskingdoms:vampire_pallor");
	/** (0.7.332) On a player's render state: their neck shows two bite marks ({@link SleepingPrey}). */
	public static final RenderStateDataKey<Boolean> MARKS = RenderStateDataKey.create(() -> "jaymoskingdoms:bite_marks");
	/** The ashen layer's see-through-ness at a pallor of 0 (fed within the day) and 1 (starving). */
	static final float PALE_FED = 0.15F, PALE_STARVING = 1.0F;

	private static final Identifier PALE =JaymosKingdoms.id("textures/entity/vampire/pale.png");
	private static final Identifier FANGS = JaymosKingdoms.id("textures/entity/vampire/fangs.png");
	private static final Identifier EYES = JaymosKingdoms.id("textures/entity/vampire/eyes.png");

	/** Per skin texture: its own red-eyes texture (or the stock one). */
	private static final Map<Identifier, Identifier> EYES_BY_SKIN = new HashMap<>();
	/** How far (RGB distance) a face pixel must be from the skin tone to count as part of an eye. */
	static final int EYE_CONTRAST = 70;
	static final int GLOW = 0xFFFF1E18;

	private VampireLooks(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new VampireLooks(avatar));
				helper.register(new BiteMarks(avatar));
			}
		});
	}

	/** Called from the render-state mixin: what {@code entity} shows this frame. */
	public static Integer look(LivingEntity entity) {
		if (!(entity instanceof Player) || !Vampires.isVampire(entity) || VampireMask.up(entity) || com.jaymoskingdoms.night.vampires.NightCloaks.up(entity)) {
			// (0.7.332) under the Mask they look like anyone
			return null;
		}
		return Vampires.night(entity.level().getOverworldClockTime()) ? 2 : 1;
	}

	/** (0.7.332) Called from the render-state mixin: how ashen {@code entity} looks, or null. */
	public static Float pallor(LivingEntity entity) {
		return entity instanceof Player && Vampires.isVampire(entity) ? Vampires.pallor(entity) : null;
	}

	/** (0.7.332) Called from the render-state mixin: whether {@code entity} shows bite marks. */
	public static Boolean marks(LivingEntity entity) {
		return entity instanceof Player && SleepingPrey.marked(entity) ? Boolean.TRUE : null;
	}

	/** (0.7.332) Two small red marks on the neck, for a day after a sleeping bite ({@link SleepingPrey}). */
	private static final class BiteMarks extends RenderLayer<AvatarRenderState, PlayerModel> {
		private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/vampire/bite_marks.png");

		BiteMarks(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
			if (!Boolean.TRUE.equals(state.getData(MARKS)) || state.isInvisible) {
				return;
			}
			collector.order(1).submitModel(skinBody(this.getParentModel()), state, poseStack, RenderTypes.entityCutout(TEXTURE), lightCoords, OverlayTexture.NO_OVERLAY,
				-1, null, state.outlineColor);
		}
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		Integer look = state.getData(LOOK);
		if (look == null || state.isInvisible || PowersCover.face(state)) {
			// (0.7.81) under a mask or the symbiote's suit
			return;
		}
		// (0.7.609) on MCA's own skin body and pose, like the heritage marks (Andy: "the eyes are not synced"): drawn on the
		// plain player model they were posed a second time on their own and drifted off the face MCA draws
		PlayerModel model = skinBody(this.getParentModel());
		PlayerModel glowing = glowBody(this.getParentModel());
		// (0.7.332) the pallor: barely there when fed within the day, the whole ashen skin when starving
		Float pallor = state.getData(PALLOR);
		int tint = ARGB.white(Mth.lerp(pallor == null ? 1.0F : pallor, PALE_FED, PALE_STARVING));
		collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(PALE), lightCoords, OverlayTexture.NO_OVERLAY, tint, null,
			state.outlineColor);
		if (look == 2) {
			collector.order(2).submitModel(model, state, poseStack, RenderTypes.entityCutout(FANGS), lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
				state.outlineColor);
			HeritageLooks.Look heritage = state.getData(HeritageLooks.KEY);
			if (heritage == null || !heritage.blood()) {
				// (0.7.88) a Nightborn's red-silver eyes take the place of these (HeritageLooks)
				collector.order(2).submitModel(glowing, state, poseStack, RenderTypes.eyes(faceEyes(state, this.getParentModel(), GLOW, McaEyes.Paint.WHOLE,
					() -> eyesFor(state.skin.body().texturePath()))), lightCoords,
					OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			}
		}
	}

	/**
	 * (0.7.609) The body to lay skin-deep looks on (pallor, fangs, marks, hairy hands): MCA's skin body for a player MCA
	 * draws, posed as MCA poses its skin ({@link McaLookModels}), else {@code parent}.
	 */
	static PlayerModel skinBody(PlayerModel parent) {
		PlayerModel mca = McaCompat.LOADED ? McaLookModels.playerMarks(parent) : null;
		return mca != null ? mca : parent;
	}

	/** (0.7.609) The body to lay glowing eyes on: MCA's, just over its face, for a player MCA draws; else {@code parent}. */
	static PlayerModel glowBody(PlayerModel parent) {
		PlayerModel mca = McaCompat.LOADED ? McaLookModels.playerGlow(parent) : null;
		return mca != null ? mca : parent;
	}

	/**
	 * (0.7.609) Glowing eyes for {@code state}'s face: on a player MCA draws, MCA's own eyes (its face gene's eye pixels,
	 * {@link McaEyes}) lit {@code color}, since MCA's face, not the player's skin, is what shows; else {@code fromSkin}
	 * (the eyes found on the player's own skin). Andy (2026-11-05): "the eyes are not synced", the red eyes sat where the
	 * Mojang skin's eyes are, not on MCA's face.
	 */
	static Identifier faceEyes(AvatarRenderState state, PlayerModel parent, int color, java.util.function.Supplier<Identifier> fromSkin) {
		return faceEyes(state, parent, color, McaEyes.Paint.IRIS, fromSkin);
	}

	/** The same, MCA's eyes painted {@code paint} (the werewolf's flashing eyes are still lit whole, {@link McaEyes.Paint#WHOLE}). */
	static Identifier faceEyes(AvatarRenderState state, PlayerModel parent, int color, McaEyes.Paint paint, java.util.function.Supplier<Identifier> fromSkin) {
		if (McaCompat.LOADED && McaLookModels.drawsPlayer(parent)) {
			Identifier mca = McaEyes.painted(state, color | 0xFF000000, paint);
			if (mca != null) {
				return mca;
			}
		}
		return fromSkin.get();
	}

	/** The red-eyes texture for {@code skin}, made the first time it's asked for once the skin's pixels can be read. */
	private static Identifier eyesFor(Identifier skin) {
		return glowingEyes(skin, GLOW, EYES, "vampire_eyes/", EYES_BY_SKIN);
	}

	/**
	 * Eyes that glow {@code color} where {@code skin}'s own eyes are (an eyes-layer texture), made once per skin and kept
	 * in {@code cache} under {@code prefix}; {@code stock} while the skin downloads or when no eyes can be told apart.
	 * Shared with the Emberborn's eyes ({@link EmberLook}).
	 */
	static Identifier glowingEyes(Identifier skin, int color, Identifier stock, String prefix, Map<Identifier, Identifier> cache) {
		Identifier known = cache.get(skin);
		if (known != null) {
			return known;
		}
		Minecraft minecraft = Minecraft.getInstance();
		NativeImage pixels = null;
		boolean owned = false;
		AbstractTexture texture = minecraft.getTextureManager().getTexture(skin);
		if (texture instanceof DynamicTexture dynamic) {
			pixels = dynamic.getPixels();
		} else {
			Optional<Resource> resource = minecraft.getResourceManager().getResource(skin);
			if (resource.isEmpty()) {
				return stock; // still downloading: ask again next frame
			}
			try (InputStream in = resource.get().open()) {
				pixels = NativeImage.read(in);
				owned = true;
			} catch (IOException | RuntimeException e) {
				cache.put(skin, stock);
				return stock;
			}
		}
		Identifier made = stock;
		try {
			if (pixels != null && pixels.getWidth() == 64 && pixels.getHeight() >= 32) {
				NativeImage eyes = findEyes(pixels, color);
				if (eyes != null) {
					made = JaymosKingdoms.id(prefix + Integer.toHexString(skin.hashCode()) + "_" + cache.size());
					minecraft.getTextureManager().register(made, new DynamicTexture(made::toString, eyes));
				}
			}
		} finally {
			if (owned) {
				pixels.close();
			}
		}
		cache.put(skin, made);
		return made;
	}

	/**
	 * Finds the eyes on a 64x64 skin's face (x 8-15, y 8-15, with the hat layer at x 40-47 over it): the row between 9
	 * and 13 with the most mirrored eye columns standing out from the skin tone ({@link #eyeColumns}; ties go to the
	 * stock row, 12), plus the row below or above when the same columns stand out there too. Where the hat layer covers an eye, it's painted there too, so masks and glasses glow through.
	 * Null when nothing pairs up (a blank or masked face): the stock spots are used.
	 */
	static NativeImage findEyes(NativeImage skin, int color) {
		int[][] face = new int[8][8];
		for (int x = 0; x < 8; x++) {
			for (int y = 0; y < 8; y++) {
				int hat = skin.getPixel(40 + x, 8 + y);
				face[x][y] = ARGB.alpha(hat) > 128 ? hat : skin.getPixel(8 + x, 8 + y);
			}
		}
		int tone = mostCommon(face);
		int bestRow = -1, bestPairs = 0;
		java.util.List<Integer> columns = java.util.List.of();
		for (int row = 1; row <= 5; row++) {
			java.util.List<Integer> found = eyeColumns(face, tone, row);
			if (found.size() > bestPairs || found.size() == bestPairs && !found.isEmpty() && Math.abs(row - 4) < Math.abs(bestRow - 4)) {
				bestPairs = found.size();
				bestRow = row;
				columns = found;
			}
		}
		if (bestRow < 0) {
			return null;
		}
		final int row = bestRow;
		NativeImage out = new NativeImage(64, 64, true);
		for (int x : columns) {
			for (int dy : new int[] {0, 1, -1}) {
				int y = row + dy;
				if (y < 1 || y > 5 || dy != 0 && !eyeColumns(face, tone, y).contains(x)) {
					continue;
				}
				for (int fx : new int[] {x, 7 - x}) {
					out.setPixel(8 + fx, 8 + y, color);
					if (ARGB.alpha(skin.getPixel(40 + fx, 8 + y)) > 128) {
						out.setPixel(40 + fx, 8 + y, color);
					}
				}
				if (dy != 0) {
					break; // one extra row at most
				}
			}
		}
		return out;
	}

	/**
	 * The eye columns (left-half face x, mirrored on the right) standing out in {@code row}: x 1-2 (the usual eyes,
	 * skin x 9-10 and 13-14) when the bridge between them (x 3-4) is plain skin, so a fringe of hair across the whole
	 * row doesn't count; or x 3 alone (close-set eyes, x 11 and 12) when 1-2 are plain skin. The outer column (x 0) is
	 * left out: it's mostly hair or sideburns.
	 */
	private static java.util.List<Integer> eyeColumns(int[][] face, int tone, int row) {
		java.util.List<Integer> out = new java.util.ArrayList<>();
		boolean bridge = stands(face, tone, 3, row);
		if (!bridge) {
			for (int x = 1; x <= 2; x++) {
				if (stands(face, tone, x, row)) {
					out.add(x);
				}
			}
		} else if (!stands(face, tone, 1, row) && !stands(face, tone, 2, row) && !stands(face, tone, 0, row)) {
			out.add(3);
		}
		return out;
	}

	/** Column x (and its mirror) of {@code row} stand out from the skin tone. */
	private static boolean stands(int[][] face, int tone, int x, int row) {
		return contrast(face[x][row], tone) >= EYE_CONTRAST && contrast(face[7 - x][row], tone) >= EYE_CONTRAST;
	}

	private static int mostCommon(int[][] face) {
		Map<Integer, Integer> counts = new HashMap<>();
		int best = face[0][7], bestCount = 0;
		for (int x = 0; x < 8; x++) {
			for (int y = 2; y < 8; y++) {
				int c = face[x][y] & 0xF0F0F0; // near enough counts as the same shade
				int n = counts.merge(c, 1, Integer::sum);
				if (n > bestCount) {
					bestCount = n;
					best = face[x][y];
				}
			}
		}
		return best;
	}

	private static int contrast(int a, int b) {
		int dr = ARGB.red(a) - ARGB.red(b), dg = ARGB.green(a) - ARGB.green(b), db = ARGB.blue(a) - ARGB.blue(b);
		return (int) Math.sqrt(dr * dr + dg * dg + db * db);
	}
}
