package com.jaymospowers.client.fx;

import com.jaymospowers.power.arsenal.ArsenalImbue;
import com.jaymospowers.power.darktide.DarktideWeapons;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * Weapons drawn in a power's hands with that power in them, in place of the enchantment shine (the same glint pass,
 * with another texture moving over the weapon):
 * <ul>
 * <li><b>Portal</b>: an Arsenal's weapons in Close and its ranged ones in Far ({@link ArsenalImbue}), the nether
 * portal's swirl running over them.</li>
 * <li><b>Void</b>: the same for a corrupted Arsenal: the weapon darkened like the void-drawn ones the rifts throw
 * ({@code RiftPortals#VOID_LIGHT}), with the End's stars drifting over it.</li>
 * <li><b>Ink</b>: a Darktide user's katanas, knives and tridents ({@link DarktideWeapons#inked}, Andy, 2026-12-03:
 * "a moving overlay of ink and dark water over the blade ... every katana or dagger or trident"): the steel gone dark
 * as ink, with water's pale light running down it.</li>
 * </ul>
 * Only in a hand (first person and third, for everyone who sees it): the item's layers are marked when the hand's
 * item is resolved ({@code ImbuedItemResolverMixin}), and a marked layer draws with its quads' glint pass swapped for
 * ours ({@code ImbuedItemLayerMixin}); a trident's special model takes the same swap in its own glint render type
 * ({@code ImbuedTridentMixin}). The same stack in a slot, on the ground or in a frame draws as it always did.
 */
public final class ImbuedItems {
	public static final int NONE = 0, PORTAL = ArsenalImbue.PORTAL, VOID = ArsenalImbue.VOID, INK = 3;

	/** A marked layer of a hand's item (the layer mixin carries it). */
	public interface Layer {
		void jaymospowers$setImbue(int mode);

		int jaymospowers$imbue();
	}

	/** Void-drawn weapons are lit as if in near darkness (as {@code RiftPortals#VOID_LIGHT}): the stars show over the dark. */
	static final int VOID_LIGHT = 0x200020;
	/** Ink: dark, but a little less than the void, so the blade's shape still reads under the water. */
	static final int INK_LIGHT = 0x300030;

	private static final Identifier PORTAL_TEXTURE = Identifier.withDefaultNamespace("textures/block/nether_portal.png");
	private static final Identifier STARS_TEXTURE = Identifier.withDefaultNamespace("textures/entity/end_portal/end_portal.png");
	private static final Identifier WATER_TEXTURE = Identifier.withDefaultNamespace("textures/block/water_still.png");

	/** The portal and water textures are strips of 32 square frames; the overlay steps down them like their animation. */
	private static final int STRIP_FRAMES = 32;
	/** Ticks a frame shows: the nether portal's 1, still water's 2 (their .mcmeta). */
	private static final int PORTAL_FRAME_TICKS = 1, WATER_FRAME_TICKS = 2;
	/** How much of one frame a weapon's 16 pixels span (under 1, so the swirl reads larger than the weapon's pixels). */
	private static final float STRIP_SPAN = 0.75F;
	/** How much of the star texture a weapon spans, and how long the stars take to drift across it (ms). */
	private static final float STAR_SPAN = 0.4F;
	private static final double STAR_DRIFT_MS = 24000.0;
	/** The swirl's slow sideways drift (ms for a frame's width), and the water's run down the blade. */
	private static final double PORTAL_DRIFT_MS = 9000.0, WATER_RUN_MS = 3500.0;
	/** A model texture's pixel (a trident's 32-pixel texture) in its own UVs. */
	private static final float ENTITY_PIXEL = 1.0F / 32.0F;

	/** Our glint render types, by mode, base texture, kind and pixel size. */
	private static final Map<String, RenderType> TYPES = new HashMap<>();
	/** The hand items' quads re-made with our glint, by mode (render thread only; models are re-baked on reload). */
	@SuppressWarnings("unchecked")
	private static final Map<ItemQuads, ItemQuads>[] QUADS = new Map[] {null, new IdentityHashMap<>(), new IdentityHashMap<>(), new IdentityHashMap<>()};
	private static final int MOST_CACHED = 1024;

	/** The mode of the special model drawn right now (set around its submit by the layer mixin). */
	private static int specialMode = NONE;

	private ImbuedItems() {
	}

	/** Whether {@code context} is a hand. */
	private static boolean hand(ItemDisplayContext context) {
		return context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
			|| context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
	}

	/** The light {@code stack} carries in {@code owner}'s hand ({@link #NONE} anywhere else). */
	public static int modeFor(ItemOwner owner, ItemStack stack, ItemDisplayContext context) {
		if (!(owner instanceof Player player) || stack.isEmpty() || !hand(context)) {
			return NONE;
		}
		int arsenal = ArsenalImbue.mode(player, stack);
		if (arsenal != ArsenalImbue.NONE) {
			return arsenal;
		}
		return DarktideWeapons.inked(player, stack) ? INK : NONE;
	}

	/** Marks every layer of a hand's item just resolved ({@code ImbuedItemResolverMixin}). */
	public static void mark(ItemStackRenderState.LayerRenderState[] layers, int count, int mode) {
		for (int i = 0; i < count && i < layers.length; i++) {
			((Layer) layers[i]).jaymospowers$setImbue(mode);
		}
	}

	/** The light a marked layer is drawn with. */
	public static int light(int mode, int light) {
		return switch (mode) {
			case VOID -> VOID_LIGHT;
			case INK -> INK_LIGHT;
			default -> light;
		};
	}

	/** Set by the layer mixin around a special model's submit. */
	public static void special(int mode) {
		specialMode = mode;
	}

	/** A trident's glint render type: ours while a marked trident is drawn, the game's otherwise. */
	public static RenderType entityGlint(Identifier texture) {
		if (specialMode == NONE) {
			return RenderTypes.entitySolidGlint(texture);
		}
		return type(specialMode, texture, Kind.ENTITY, ENTITY_PIXEL, ENTITY_PIXEL);
	}

	/** {@code quads} with our glint in place of the shine, for {@code mode}. */
	public static ItemQuads quads(ItemQuads quads, int mode) {
		if (mode <= NONE || mode >= QUADS.length || quads.isEmpty()) {
			return quads;
		}
		Map<ItemQuads, ItemQuads> cache = QUADS[mode];
		ItemQuads made = cache.get(quads);
		if (made == null) {
			if (cache.size() >= MOST_CACHED) {
				cache.clear();
			}
			made = remake(quads, mode);
			cache.put(quads, made);
		}
		return made;
	}

	private static ItemQuads remake(ItemQuads quads, int mode) {
		IdentityHashMap<BakedQuad, BakedQuad> done = new IdentityHashMap<>();
		IdentityHashMap<BakedQuad.MaterialInfo, BakedQuad.MaterialInfo> infos = new IdentityHashMap<>();
		return new ItemQuads(remake(quads.all(), mode, done, infos), remake(quads.solid(), mode, done, infos),
			remake(quads.translucent(), mode, done, infos));
	}

	private static List<BakedQuad> remake(List<BakedQuad> list, int mode, IdentityHashMap<BakedQuad, BakedQuad> done,
		IdentityHashMap<BakedQuad.MaterialInfo, BakedQuad.MaterialInfo> infos) {
		BakedQuad[] out = new BakedQuad[list.size()];
		for (int i = 0; i < out.length; i++) {
			BakedQuad quad = list.get(i);
			out[i] = done.computeIfAbsent(quad, q -> new BakedQuad(q.position0(), q.position1(), q.position2(), q.position3(), q.packedUV0(),
				q.packedUV1(), q.packedUV2(), q.packedUV3(), q.direction(), infos.computeIfAbsent(q.materialInfo(), info -> info(info, mode))));
		}
		return List.of(out);
	}

	private static BakedQuad.MaterialInfo info(BakedQuad.MaterialInfo info, int mode) {
		TextureAtlasSprite sprite = info.sprite();
		boolean translucent = info.itemGlintRenderType().pipeline() == RenderPipelines.ITEM_TRANSLUCENT_GLINT;
		float uPixel = (sprite.getU1() - sprite.getU0()) / Math.max(1, sprite.contents().width());
		float vPixel = (sprite.getV1() - sprite.getV0()) / Math.max(1, sprite.contents().height());
		RenderType glint = type(mode, sprite.atlasLocation(), translucent ? Kind.TRANSLUCENT : Kind.CUTOUT, uPixel, vPixel);
		return new BakedQuad.MaterialInfo(sprite, info.layer(), info.itemRenderType(), glint, info.itemGlintSpecialRenderType(), info.tintIndex(),
			info.shadeDirectionOverride(), info.lightEmission());
	}

	private enum Kind { CUTOUT, TRANSLUCENT, ENTITY }

	private static RenderType type(int mode, Identifier texture, Kind kind, float uPixel, float vPixel) {
		// pixel sizes rounded so one atlas's sprites share a type
		int uKey = Math.round(1.0F / Math.max(uPixel, 1.0E-6F));
		int vKey = Math.round(1.0F / Math.max(vPixel, 1.0E-6F));
		String key = mode + "|" + texture + "|" + kind + "|" + uKey + "|" + vKey;
		RenderType type = TYPES.get(key);
		if (type == null) {
			type = create(mode, texture, kind, 1.0F / uKey, 1.0F / vKey);
			TYPES.put(key, type);
		}
		return type;
	}

	private static RenderType create(int mode, Identifier texture, Kind kind, float uPixel, float vPixel) {
		RenderSetup.RenderSetupBuilder builder = RenderSetup.builder(switch (kind) {
			case CUTOUT -> RenderPipelines.ITEM_CUTOUT_GLINT;
			case TRANSLUCENT -> RenderPipelines.ITEM_TRANSLUCENT_GLINT;
			case ENTITY -> RenderPipelines.ENTITY_SOLID_GLINT;
		});
		if (kind == Kind.TRANSLUCENT) {
			builder.setOitPipelines(RenderPipelines.OIT_ITEM_GLINT);
		}
		String name = "jaymospowers_imbued_" + mode + "_" + kind.name().toLowerCase(java.util.Locale.ROOT);
		builder.withTexture("Sampler0", texture)
			.withTexture("GlintSampler", mode == VOID ? STARS_TEXTURE : mode == INK ? WATER_TEXTURE : PORTAL_TEXTURE)
			.setTextureTransform(new TextureTransform(name, () -> matrix(mode, uPixel, vPixel)))
			.useLightmap()
			.useOverlay()
			.affectsCrumbling();
		if (kind == Kind.TRANSLUCENT) {
			builder.sortOnUpload();
		}
		builder.setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
		return RenderType.create(name, builder.createRenderSetup());
	}

	/**
	 * Where the overlay texture sits on the weapon now: scaled so the weapon's 16 pixels span {@link #STRIP_SPAN} of a
	 * frame (or {@link #STAR_SPAN} of the stars), then moved: the strips step through their frames as they animate and
	 * drift (the swirl sideways, the water down the blade); the stars turn a little and drift like the shine does.
	 */
	private static Matrix4f matrix(int mode, float uPixel, float vPixel) {
		long now = Util.getMillis();
		if (mode == VOID) {
			float su = STAR_SPAN / (16.0F * uPixel);
			float sv = STAR_SPAN / (16.0F * vPixel);
			float drift = (float) ((now % (long) STAR_DRIFT_MS) / STAR_DRIFT_MS);
			return new Matrix4f().translation(-drift, drift * 0.6F, 0.0F).rotateZ((float) Math.PI / 18.0F).scale(su, sv, 1.0F);
		}
		boolean water = mode == INK;
		int frameTicks = water ? WATER_FRAME_TICKS : PORTAL_FRAME_TICKS;
		long frame = now / (50L * frameTicks) % STRIP_FRAMES;
		float su = STRIP_SPAN / (16.0F * uPixel);
		float sv = STRIP_SPAN / (16.0F * vPixel) / STRIP_FRAMES;
		float tu = water ? 0.0F : (float) ((now % (long) PORTAL_DRIFT_MS) / PORTAL_DRIFT_MS);
		float run = water ? (float) ((now % (long) WATER_RUN_MS) / WATER_RUN_MS) : 0.0F;
		float tv = (frame + run) / STRIP_FRAMES;
		return new Matrix4f().translation(tu, -tv, 0.0F).scale(su, sv, 1.0F);
	}
}
