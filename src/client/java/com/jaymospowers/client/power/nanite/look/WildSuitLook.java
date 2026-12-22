package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.nanite.wild.WildNanites;
import com.jaymospowers.power.nanite.wild.WildStrain;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * A wild host's suit (Andy's nanite mob pick f6): not the Tinkerer's Rig plates but something like our web symbiote's
 * suit, glossy black and close to the skin (over the skin's own outer layer, as that one is), with the strain's colour pulsing through it in veins from the chest out
 * (from near-black up to the colour and back, as every wild nanite pulses) and the mask's eyes lit with it, and a few
 * loose cubes crawling over it. It pours over you from where the swarm went in ({@link WildNanites#ENTRY}): that part
 * first, then on from part to part (the body joins them all), each part covered from its joint outward; off, it draws
 * back the same way into that part.
 * <p>The textures are drawn by {@code tools/gen_wild_nanite_suit.py}. Settled by the Mad Tinkerer, the nanites are tame
 * and wear the plain Rig plates again (no strain: none of this is drawn).
 */
public final class WildSuitLook {
	private WildSuitLook() {
	}

	/** A wild host's suit this frame: the strain (its order), on or coming off, seconds since that changed, where it went in. */
	public record Suit(int strain, boolean on, float seconds, int entry) {
		public WildStrain strainOf() {
			return WildStrain.values()[Math.clamp(this.strain, 0, WildStrain.values().length - 1)];
		}
	}

	public static final RenderStateDataKey<Suit> KEY = RenderStateDataKey.create(() -> "jaymosnanites wild suit");

	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/nanite/wild_suit.png");
	static final Identifier CUBE = JaymosPowers.id("textures/entity/nanite/wild_suit_cube.png");
	private static final Identifier[] VEINS = {
		JaymosPowers.id("textures/entity/nanite/wild_suit_veins_0.png"), JaymosPowers.id("textures/entity/nanite/wild_suit_veins_1.png"),
		JaymosPowers.id("textures/entity/nanite/wild_suit_veins_2.png"), JaymosPowers.id("textures/entity/nanite/wild_suit_veins_3.png")};
	/** Ticks between the veins' frames (the wave out from the chest). */
	private static final int VEIN_TICKS = 3;
	/** The suit sits just over the skin, as the web symbiote's does; the veins just over it. */
	private static final float SKIN_GAP = 0.12F, VEIN_GAP = 0.03F;
	/** Pouring over: each part takes this long (seconds) to cover, and it moves on to the next part this long after. */
	public static final float PART_TIME = 0.45F, HOP_TIME = 0.32F;
	/** How many loose cubes crawl over it (fewer in low-end mode), and how big they are (pixels). */
	private static final int CRAWLERS = 5, LOW_END_CRAWLERS = 2;
	private static final float CRAWLER_SIZE = 0.9F;
	/** How far the suit's outer layer stands out (the player model's own outer layer, over the skin's jacket and sleeves). */
	private static final float OUTER = 0.25F;

	// ---------------------------------------------------------------- pouring over

	/** How many parts apart two parts are (the body joins them all; the legs touch at the hips). */
	static int hops(final int from, final int to) {
		if (from == to) {
			return 0;
		}
		if (from == WildNanites.BODY || to == WildNanites.BODY) {
			return 1;
		}
		final boolean legs = (from == WildNanites.RIGHT_LEG || from == WildNanites.LEFT_LEG) && (to == WildNanites.RIGHT_LEG || to == WildNanites.LEFT_LEG);
		return legs ? 1 : 2;
	}

	/** How long the whole pour takes (seconds). */
	public static float pourTime() {
		return 2 * HOP_TIME + PART_TIME;
	}

	/** How much of {@code part} the suit covers now (0 to 1). */
	public static float cover(final Suit suit, final int part) {
		final int hops = hops(suit.entry(), part);
		if (suit.on()) {
			return smooth((suit.seconds() - hops * HOP_TIME) / PART_TIME);
		}
		// coming off: the far parts first, back into where it went in
		return 1.0F - smooth((suit.seconds() - (2 - hops) * HOP_TIME) / PART_TIME);
	}

	/** Anything of it to draw. */
	public static boolean any(final @Nullable Suit suit) {
		return suit != null && (suit.on() || suit.seconds() < pourTime());
	}

	private static float smooth(final float t) {
		final float c = Mth.clamp(t, 0.0F, 1.0F);
		return c * c * (3.0F - 2.0F * c);
	}

	/** The colour its veins and eyes pulse in now, from near-black up to the strain's own (RGB). */
	static int pulse(final Suit suit, final float ageInTicks) {
		return suit.strainOf().pulse(ageInTicks / 20.0);
	}

	// ---------------------------------------------------------------- the model

	/** The player model, a little bigger than the skin, each part covered only as far as the pour has got. */
	static final class Model extends PlayerModel {
		Model(final float gap, final boolean slim) {
			super(LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(gap), slim), 64, 64).bakeRoot(), slim);
		}

		@Override
		public void setupAnim(final AvatarRenderState state) {
			super.setupAnim(state);
			// (the game never turns a head back on itself: one hidden by the last player's pour would stay hidden)
			this.head.visible = !state.isSpectator;
			final Suit suit = ((FabricRenderState) state).getData(KEY);
			if (suit == null) {
				return;
			}
			// (from a leg, it climbs up the legs and the body from below; otherwise each part fills out from its joint)
			final boolean low = suit.entry() == WildNanites.RIGHT_LEG
				|| suit.entry() == WildNanites.LEFT_LEG;
			grow(this.head, cover(suit, WildNanites.HEAD), false);
			grow(this.body, cover(suit, WildNanites.BODY), low);
			grow(this.rightArm, cover(suit, WildNanites.RIGHT_ARM), false);
			grow(this.leftArm, cover(suit, WildNanites.LEFT_ARM), false);
			grow(this.rightLeg, cover(suit, WildNanites.RIGHT_LEG), low);
			grow(this.leftLeg, cover(suit, WildNanites.LEFT_LEG), low);
		}

		/** A part covered this far: hidden, or drawn that much of its length, from its joint (or from its far end, {@code fromEnd}). */
		private static void grow(final ModelPart part, final float cover, final boolean fromEnd) {
			if (cover <= 0.01F) {
				part.visible = false;
				return;
			}
			if (cover >= 0.99F) {
				return;
			}
			part.yScale *= cover;
			if (fromEnd) {
				// (the body and legs are 12 pixels long, down from their joint: keep the far end where it is)
				part.y += 12.0F * (1.0F - cover);
			}
		}
	}

	// ---------------------------------------------------------------- the layer

	public static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		private final Model wide = new Model(SKIN_GAP, false);
		private final Model slim = new Model(SKIN_GAP, true);
		private final Model veinsWide = new Model(SKIN_GAP + VEIN_GAP, false);
		private final Model veinsSlim = new Model(SKIN_GAP + VEIN_GAP, true);

		public Layer(final RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
		}

		@Override
		public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state,
			final float yRot, final float xRot) {
			final Suit suit = ((FabricRenderState) state).getData(KEY);
			if (!any(suit) || state.isInvisible) {
				return;
			}
			// (the arms as they're drawn: MCA's look is wide whatever the skin)
			final boolean thin = com.jaymospowers.client.BodyFit.slim(this.getParentModel(), state);
			coloredCutoutModelCopyLayerRender(thin ? this.slim : this.wide, TEXTURE, poseStack, collector, light, state, -1, 1);
			// the veins and the eyes, lit, pulsing with the strain
			final int pulse = pulse(suit, state.ageInTicks);
			final Identifier veins = VEINS[(int) (state.ageInTicks / VEIN_TICKS) % VEINS.length];
			collector.order(2).submitModel(thin ? this.veinsSlim : this.veinsWide, state, poseStack, RenderTypes.eyes(veins), light,
				OverlayTexture.NO_OVERLAY, 0xFF000000 | pulse, null, EntityRenderState.NO_OUTLINE);
			this.crawlers(poseStack, collector, light, state, suit, pulse, thin);
		}

		/**
		 * A few loose cubes crawling over the suit: each down the front, back or outside of a part and back up again, by
		 * its own clock, with a glint of the strain's colour on top. Only on what's covered already.
		 */
		private void crawlers(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state,
			final Suit suit, final int pulse, final boolean thin) {
			final PlayerModel parent = this.getParentModel();
			final int count = com.jaymospowers.client.LowEndMode.on() ? LOW_END_CRAWLERS : CRAWLERS;
			final float time = state.ageInTicks / 20.0F;
			for (int i = 0; i < count; i++) {
				// (which part each crawls on, which face, and its own pace: fixed per cube, from the player's id)
				final int seed = state.id * 31 + i * 7;
				final int partIndex = Math.floorMod(seed, 5);
				final int which = partIndex == 0 ? WildNanites.BODY : partIndex == 1 ? WildNanites.RIGHT_ARM : partIndex == 2 ? WildNanites.LEFT_ARM
					: partIndex == 3 ? WildNanites.RIGHT_LEG : WildNanites.LEFT_LEG;
				if (cover(suit, which) < 0.99F) {
					continue;
				}
				final ModelPart part = which == WildNanites.BODY ? parent.body : which == WildNanites.RIGHT_ARM ? parent.rightArm
					: which == WildNanites.LEFT_ARM ? parent.leftArm : which == WildNanites.RIGHT_LEG ? parent.rightLeg : parent.leftLeg;
				if (!part.visible) {
					continue;
				}
				final float pace = 0.18F + 0.06F * Math.floorMod(seed, 3);
				final float along = 0.5F - 0.5F * Mth.cos((time * pace + i * 0.37F) * Mth.TWO_PI); // (down and back up, easing at the ends)
				final float wobble = 0.8F * Mth.sin(time * 1.7F + i);
				final int face = Math.floorMod(seed / 5, 3); // front, back, outside
				final float[] box = box(which, thin);
				final float half = CRAWLER_SIZE / 2.0F;
				final float out = SKIN_GAP + OUTER + half;
				final float y = 1.0F + along * 10.0F;
				final float x, z;
				if (face == 2 && which != WildNanites.BODY) {
					// (the outside of a limb: away from the body)
					final boolean right = which == WildNanites.RIGHT_ARM || which == WildNanites.RIGHT_LEG;
					x = right ? box[0] - out : box[1] + out;
					z = Mth.clamp(wobble, -1.5F, 1.5F);
				} else {
					x = Mth.clamp((box[0] + box[1]) / 2.0F + wobble * (box[1] - box[0]) / 4.0F, box[0] + half, box[1] - half);
					z = face == 1 ? 2.0F + out : -2.0F - out;
				}
				poseStack.pushPose();
				part.translateAndRotate(poseStack);
				poseStack.translate(x / 16.0F, y / 16.0F, z / 16.0F);
				poseStack.scale(CRAWLER_SIZE / 16.0F, CRAWLER_SIZE / 16.0F, CRAWLER_SIZE / 16.0F);
				collector.submitModelPart(cube(), poseStack, RenderTypes.entityCutout(CUBE), light, OverlayTexture.NO_OVERLAY, null, -1);
				poseStack.scale(0.55F, 1.15F, 0.55F);
				collector.submitModelPart(cube(), poseStack, RenderTypes.eyes(CUBE), light, OverlayTexture.NO_OVERLAY, null, 0xFF000000 | pulse);
				poseStack.popPose();
			}
		}
	}

	/** A part's box across (pixels, its own x: least, most), for the crawlers. */
	private static float[] box(final int part, final boolean slimArms) {
		return switch (part) {
			case WildNanites.BODY -> new float[] {-4.0F, 4.0F};
			case WildNanites.RIGHT_ARM -> slimArms ? new float[] {-2.0F, 1.0F} : new float[] {-3.0F, 1.0F};
			case WildNanites.LEFT_ARM -> slimArms ? new float[] {-1.0F, 2.0F} : new float[] {-1.0F, 3.0F};
			default -> new float[] {-2.0F, 2.0F};
		};
	}

	private static @Nullable ModelPart cube;

	/** A one-pixel cube centred on the spot (its texture one plain colour), scaled up to a crawler's size. */
	private static ModelPart cube() {
		if (cube == null) {
			final net.minecraft.client.model.geom.builders.MeshDefinition mesh = new net.minecraft.client.model.geom.builders.MeshDefinition();
			mesh.getRoot().addOrReplaceChild("cube", net.minecraft.client.model.geom.builders.CubeListBuilder.create()
				.texOffs(0, 0).addBox(-0.5F, -0.5F, -0.5F, 1.0F, 1.0F, 1.0F), net.minecraft.client.model.geom.PartPose.ZERO);
			cube = LayerDefinition.create(mesh, 4, 4).bakeRoot().getChild("cube");
		}
		return cube;
	}

	// ---------------------------------------------------------------- first person

	/**
	 * Your own arm in first person, under a wild suit far enough over it: drawn in the suit and its veins instead of the
	 * cubes. Returns whether it was (false: draw the arm as ever).
	 */
	public static boolean firstPersonArm(final net.minecraft.world.entity.player.Player player, final ModelPart arm, final boolean right,
		final PoseStack poseStack, final SubmitNodeCollector collector, final int light) {
		final Suit suit = of(player);
		if (!any(suit) || cover(suit, right ? WildNanites.RIGHT_ARM : WildNanites.LEFT_ARM) < 0.5F) {
			return false;
		}
		collector.submitModelPart(arm, poseStack, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, null, -1);
		final Identifier veins = VEINS[(int) (player.tickCount / VEIN_TICKS) % VEINS.length];
		collector.submitModelPart(arm, poseStack, RenderTypes.eyes(veins), light, OverlayTexture.NO_OVERLAY, null,
			0xFF000000 | pulse(suit, player.tickCount));
		return true;
	}

	/** {@code player}'s wild suit now, or null (no wild nanites in them, or no suit on or coming off). */
	public static @Nullable Suit of(final net.minecraft.world.entity.player.Player player) {
		final WildStrain strain = WildNanites.strain(player);
		if (strain == null) {
			return null;
		}
		final com.jaymospowers.power.nanite.form.NanoState nano = com.jaymospowers.power.nanite.form.NanoAttachments.get(player);
		if (!nano.form().bodyShaped() || nano.blending() || com.jaymospowers.power.nanite.form.DecoyRules.out(player)) {
			return null; // (another shape, blended into the land, or half of them away in a decoy: no body to dress)
		}
		final SuitLook.Pose pose = SuitLook.update(player);
		final Suit suit = new Suit(strain.ordinal(), pose.on(), pose.seconds(), WildNanites.entry(player));
		return any(suit) ? suit : null;
	}
}
