package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebStrength;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Webbed fists on the hands (Andy, from a clip): both fists and wrists balled up in pale matted web. Coating them, it
 * winds on band by band from the wrist to the knuckles, each band spinning on loose and drawn tight; while they're on the
 * strands creep and the wrap breathes, and swells with a punch; drying up, it shrivels off from the knuckles back. Third
 * person is a player's model with only the wrap on its arms, so every pose and bent elbow carries it; first person has it
 * on your own hand.
 * <p>
 * Andy (2026-12-19, a clip): "my webbed fists keep clipping through the model, they should sit over hand proud like
 * gauntlets". The wrap is fitted to the arm as it is actually drawn ({@code BodyFit}: MCA's look
 * is always wide, whatever the Mojang skin), posed as MCA poses its look ({@code McaLooks.poseLikeBody}: the arms the
 * body had when it was submitted, swings and held poses included, where re-posing from the render state alone left the
 * wrap a beat and a pixel off the fist), and stands clear of everything else on the arm: the skin's sleeve layer, MCA's
 * clothes and, over armour or the harness, the armour's sleeve ({@code OVER_SLEEVE}).
 */
public final class WebFistsClient {
	// ===== the knobs ================================================================================================
	/** Ticks the wrap takes to wind on, and to shrivel off. */
	static final float GROW_TICKS = 9.0F, FADE_TICKS = 10.0F;
	/** The bands, wrist to knuckles: where each starts down the arm (pixels below the shoulder); the hand ends at 10. */
	static final float[] BAND = {4.0F, 6.0F, 8.0F, 10.0F};
	/**
	 * How proud of the arm the matted web and the loose strands over it sit (pixels): past a skin's sleeve layer (a quarter
	 * pixel) and MCA's clothes (a sixteenth), as the gauntlets sit; the knuckle band balled this much prouder still.
	 */
	static final float MAT_GROW = 0.6F, STRAND_GROW = 0.85F, KNUCKLE_BALL = 0.15F;
	/** Over a sleeve of armour (a pixel proud of the arm) or the harness: the whole wrap this much prouder again. */
	static final float OVER_SLEEVE = 0.6F;
	/** A band coming on: how loose it starts (share wider) and how far it spins (radians). */
	static final float LOOSE = 0.7F, SPIN = 2.4F;
	/** The wrap's breath, and its swell with a punch (shares). */
	static final float BREATH = 0.025F, BREATH_RATE = 0.16F, PUNCH_SWELL = 0.16F;
	/** Ticks a frame of the creeping strands stays. */
	static final int FRAME_TICKS = 5;
	// ================================================================================================================

	private static final Identifier[] FRAMES = {JaymosPowers.id("textures/entity/web_fists_0.png"), JaymosPowers.id("textures/entity/web_fists_1.png"),
		JaymosPowers.id("textures/entity/web_fists_2.png"), JaymosPowers.id("textures/entity/web_fists_3.png")};

	/** {@code grown}: how much is wound on (0-1); {@code swell}: wider than at rest by this share; {@code frame}: of the strands. */
	record Fists(float grown, float swell, int frame) {
	}

	static final RenderStateDataKey<Fists> KEY = RenderStateDataKey.create(() -> "jaymospowers:web_fists");

	/** When a player's wrap last started on or off, and how much of it there was then. */
	private static final class Track {
		boolean on;
		float from;
		double since;
	}

	private static final Map<Avatar, Track> TRACKS = new WeakHashMap<>();
	private static @Nullable Wrap handWide, handSlim;

	private WebFistsClient() {
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new Layer(avatar));
			}
		});
	}

	/** From the avatar renderer's extractRenderState. */
	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		state.setData(KEY, entity instanceof Player ? now(entity, partialTicks, state.currentSwing != null ? state.swingAnimation : 0.0F) : null);
	}

	private static @Nullable Fists now(Avatar entity, float partialTicks, float swing) {
		boolean on = entity.getAttached(WebStrength.FISTS) != null;
		// (the entity's own age, so a world's big clock doesn't round the winding off)
		double time = entity.tickCount + (double) partialTicks;
		Track track = TRACKS.get(entity);
		if (track == null) {
			if (!on) {
				return null;
			}
			track = new Track();
			track.on = true;
			track.since = time;
			TRACKS.put(entity, track);
		} else if (track.on != on) {
			track.from = grown(track, time);
			track.on = on;
			track.since = time;
		}
		float grown = grown(track, time);
		if (!on && grown <= 0.0F) {
			TRACKS.remove(entity);
			return null;
		}
		float swell = BREATH * Mth.sin((float) (time * BREATH_RATE)) + PUNCH_SWELL * Mth.sin(Mth.clamp(swing, 0.0F, 1.0F) * Mth.PI);
		return new Fists(grown, swell, Math.floorMod((int) (time / FRAME_TICKS), FRAMES.length));
	}

	private static float grown(Track track, double time) {
		float age = (float) Math.max(0.0, time - track.since);
		return Mth.clamp(track.on ? track.from + age / GROW_TICKS : track.from - age / FADE_TICKS, 0.0F, 1.0F);
	}

	/** First person: after the game draws your own arm, the wrap on it. */
	public static void firstPersonHand(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Fists fists = now(player, partial, player.getSwingAnimation(partial));
		if (fists == null) {
			return;
		}
		if (handWide == null || handSlim == null) {
			handWide = new Wrap(false);
			handSlim = new Wrap(true);
		}
		boolean right = arm == source.rightArm;
		// (the arm as it's drawn: MCA's own villager arm when it draws your hand, wide whatever your skin)
		Wrap wrap = com.jaymospowers.client.BodyFit.slimHand(player, arm, right) ? handSlim : handWide;
		// (no armour on a first-person hand)
		wrap.wind(fists, false);
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		for (ModelPart band : right ? wrap.right : wrap.left) {
			collector.submitModelPart(band, poseStack, RenderTypes.entityCutout(FRAMES[fists.frame()]), light, OverlayTexture.NO_OVERLAY, null);
		}
		poseStack.popPose();
	}

	/** A player's model with nothing on it but the wrap, round the ends of its arms. */
	static final class Wrap extends PlayerModel implements com.jaymospowers.client.PosedCopy.Holder {
		final ModelPart[] right = new ModelPart[BAND.length - 1], left = new ModelPart[BAND.length - 1];
		/** The same bands, over a sleeve of armour. */
		final ModelPart[] rightOver = new ModelPart[BAND.length - 1], leftOver = new ModelPart[BAND.length - 1];
		/**
		 * Whether it took the pose of MCA's look this draw, so poses already in that copy aren't laid on again: ours ask
		 * {@link #carriesPose}, Kingdoms' read MCA's own flag by this name (its {@code McaLookModels.posedByMca}).
		 */
		private boolean receivesDeferredAnimationPose;

		Wrap(boolean slim) {
			super(bake(slim), slim);
			for (int i = 0; i < this.right.length; i++) {
				this.right[i] = this.rightArm.getChild("band_" + i);
				this.left[i] = this.leftArm.getChild("band_" + i);
				this.rightOver[i] = this.rightArm.getChild("over_" + i);
				this.leftOver[i] = this.leftArm.getChild("over_" + i);
			}
		}

		private static ModelPart bake(boolean slim) {
			MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, slim);
			PartDefinition root = mesh.getRoot();
			float width = slim ? 3.0F : 4.0F;
			arm(root, "right_arm", "right_sleeve", 1.0F - width, width, -5.0F);
			arm(root, "left_arm", "left_sleeve", -1.0F, width, 5.0F);
			return LayerDefinition.create(mesh, 64, 32).bakeRoot();
		}

		/** The arm itself bare, its wrap hung off it at the same place (so a bent elbow bends the wrap too). */
		private static void arm(PartDefinition root, String name, String sleeve, float x, float width, float pivot) {
			PartDefinition arm = root.addOrReplaceChild(name, CubeListBuilder.create(), PartPose.offset(pivot, 2.0F, 0.0F));
			arm.addOrReplaceChild(sleeve, CubeListBuilder.create(), PartPose.ZERO);
			for (int i = 0; i < BAND.length - 1; i++) {
				// (each band a hair prouder than the last, so they don't flicker where they overlap, the knuckles' the most;
				// the loose strands' sheet is the texture's lower half)
				float proud = 0.04F * i + (i == BAND.length - 2 ? KNUCKLE_BALL : 0.0F), tall = BAND[i + 1] - BAND[i];
				for (int over = 0; over < 2; over++) {
					float more = proud + over * OVER_SLEEVE;
					arm.addOrReplaceChild((over == 0 ? "band_" : "over_") + i, CubeListBuilder.create()
						.texOffs(i * 18, 0).addBox(x, BAND[i], -2.0F, width, tall, 4.0F, new CubeDeformation(MAT_GROW + more))
						.texOffs(i * 18, 16).addBox(x, BAND[i], -2.0F, width, tall, 4.0F, new CubeDeformation(STRAND_GROW + more)), PartPose.ZERO);
				}
			}
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			// (the arms MCA's look is drawn with, if it's this body's look: as the body was posed when it was submitted)
			this.receivesDeferredAnimationPose = com.jaymospowers.client.McaLooks.poseLikeBody(state, this);
			this.head.visible = false;
			this.body.visible = false;
			this.rightLeg.visible = false;
			this.leftLeg.visible = false;
			Fists fists = state.getData(KEY);
			this.wind(fists == null ? new Fists(0.0F, 0.0F, 0) : fists, com.jaymospowers.client.baubles.HandFit.sleeved(state));
		}

		@Override
		public boolean carriesPose() {
			return this.receivesDeferredAnimationPose;
		}

		/** Each band in turn, wrist first: spun on loose, drawn tight; the ones over a sleeve of armour if {@code over}. */
		void wind(Fists fists, boolean over) {
			for (int i = 0; i < this.right.length; i++) {
				float t = Mth.clamp(fists.grown() * this.right.length - i, 0.0F, 1.0F);
				float open = (1.0F - t) * (1.0F - t);
				float wide = 1.0F + fists.swell() + LOOSE * open;
				place(this.right[i], t, wide, SPIN * open, !over);
				place(this.left[i], t, wide, -SPIN * open, !over);
				place(this.rightOver[i], t, wide, SPIN * open, over);
				place(this.leftOver[i], t, wide, -SPIN * open, over);
			}
		}

		private static void place(ModelPart band, float t, float wide, float spin, boolean shown) {
			band.visible = shown && t > 0.0F;
			band.xScale = wide;
			band.zScale = wide;
			band.yRot = t >= 1.0F ? 0.0F : spin;
		}
	}

	static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		private final Wrap wide = new Wrap(false), slim = new Wrap(true);

		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
			Fists fists = state.getData(KEY);
			if (fists == null || state.isInvisible) {
				return;
			}
			// (fitted to the arm as it's drawn: MCA's look is wide whatever the skin)
			Wrap wrap = com.jaymospowers.client.BodyFit.slim(this.getParentModel(), state) ? this.slim : this.wide;
			wrap.setupAnim(state);
			collector.order(1).submitModel(wrap, state, poseStack, RenderTypes.entityCutout(FRAMES[fists.frame()]), lightCoords,
				LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);
		}
	}
}
