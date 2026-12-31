package com.jaymospowers.client.wreaths;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.client.BodyFit;
import com.jaymospowers.client.blood.BloodCoatLayer;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.SigilWreathItem;
import com.jaymospowers.wreaths.WreathSuit;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A worn sigil wreath, hanging over its wearer's chest and turning, and the suit it becomes ({@link WreathSuit}): {@link WreathFantasyArmor}, or
 * {@link WreathSuitMesh} without that mod.
 * Put on, the wreath draws itself, its border round and then its mark; called, it flares and the suit comes together over the body, on
 * the bones as they're posed; put away, the same runs backwards. All of it is lit by itself. The wreath goes with the amulet's eye button;
 * the suit doesn't, as others should see it.
 *
 * <p>Cost: at most 240 quads for a wreath and 1,950 for a suit, for its wearer alone, and there is only one of each of the nine in the world.
 */
public final class WreathLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final RenderType TYPE = RenderTypes.entityCutout(Identifier.fromNamespaceAndPath("jaymosnanites", "textures/misc/white.png"));
	/** The clock (seconds) a suit has closed by. */
	static final float UP = WreathSuit.UP_TICKS / 20.0F;
	private static final int AMULET_SLOT = 0;
	/** How big a cell of the wreath is (pixels), and how fast it turns by itself and while a suit forms (radians a second). */
	private static final float CELL = 0.27F, TURN = 0.35F, TURN_FORMING = 1.1F;
	/** How far (pixels) a suit and a wreath sit out over leggings, and over a chestplate or boots. */
	private static final float OVER_LEGGINGS = 0.15F, OVER_ARMOUR = 0.65F;
	/** And the mask over a skin's hat, and over a helmet. */
	private static final float OVER_HAIR = 0.6F, OVER_HELMET = 1.15F;

	/** What a player shows this frame: the wreath over their chest and how long it's been on (seconds), their suit and its clock (seconds), the time. */
	record Shown(@Nullable SigilWreath wreath, float since, @Nullable SigilWreath suit, float clock, float time, boolean mask) {
		Shown(@Nullable SigilWreath wreath, float since, @Nullable SigilWreath suit, float clock, float time) {
			this(wreath, since, suit, clock, time, false);
		}
	}

	static final RenderStateDataKey<Shown> KEY = RenderStateDataKey.create(() -> "jaymospowers:sigil_wreath");

	/** Which wreath each player in view wears and since when (game time), so one just put on draws itself. */
	private record Worn(@Nullable SigilWreath wreath, long since) {
	}

	private static final Map<Integer, Worn> WORN = new HashMap<>();

	private WreathLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new WreathLayer(avatar));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(WreathLayer::tick);
		KeeperWreathLayer.init();
		WreathShapesClient.init();
		net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry.register(com.jaymospowers.wreaths.WreathEcho.TYPE, WreathEchoRenderer::new);
		WreathEchoScreen.register();
		WreathFantasyArmor.init();
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			WORN.clear();
			return;
		}
		Set<Integer> here = new HashSet<>();
		for (Player player : minecraft.level.players()) {
			here.add(player.getId());
			SigilWreath now = wreath(player);
			Worn was = WORN.get(player.getId());
			if (was == null || was.wreath != now) {
				// (already on when they came into view: whole)
				WORN.put(player.getId(), new Worn(now, was == null ? Long.MIN_VALUE / 2 : minecraft.level.getGameTime()));
			}
		}
		WORN.keySet().retainAll(here);
	}

	/** The wreath {@code player} shows on their chest, or null. */
	private static @Nullable SigilWreath wreath(Player player) {
		List<Identifier> looks = Baubles.looks(player);
		if (looks.size() <= AMULET_SLOT) {
			return null;
		}
		return BuiltInRegistries.ITEM.getValue(looks.get(AMULET_SLOT)) instanceof SigilWreathItem item ? item.wreath : null;
	}

	/** From the living renderer's extractRenderState: what somebody who isn't a player wears ({@link KeeperWreathLayer}). */
	public static void extractKeeper(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		KeeperWreathLayer.extract(entity, state, partialTicks);
	}

	/** From the avatar renderer's extractRenderState. */
	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		state.setData(KEY, null);
		state.setData(WreathPose.KEY, null);
		if (!(entity instanceof Player player)) {
			return;
		}
		Worn worn = WORN.get(player.getId());
		WreathSuit.State suit = player.getAttached(WreathSuit.STATE);
		if ((worn == null || worn.wreath == null) && suit == null) {
			return;
		}
		double time = player.level().getGameTime() + (double) partialTicks;
		float clock = suit == null ? -1.0F : clock(suit, time);
		SigilWreath formed = suit == null || clock < 0.0F ? null : SigilWreath.values()[suit.wreath()];
		SigilWreath over = worn == null ? null : worn.wreath;
		float since = over == null ? 0.0F : (float) Math.min(60.0, (time - worn.since) / 20.0);
		state.setData(KEY, new Shown(over, since, formed, clock, (float) (time % 72000.0 / 20.0), !player.getAttachedOrElse(WreathSuit.BARE, false)));
		if (formed != null) {
			WreathPose.extract(player, state, formed, clock);
		}
	}

	/** How far into its forming (seconds, on past {@link #UP} while it's up) the suit is, or under 0 once it's gone back. */
	static float clock(WreathSuit.State suit, double time) {
		double since = Math.max(0.0, time - suit.at());
		if (suit.on()) {
			return (float) (since / 20.0);
		}
		return since >= WreathSuit.DOWN_TICKS ? -1.0F : UP * (float) (1.0 - since / WreathSuit.DOWN_TICKS);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		Shown shown = state.getData(KEY);
		if (shown == null || state.isInvisible) {
			return;
		}
		PlayerModel model = this.getParentModel();
		boolean slim = BodyFit.slim(model, state);
		int gone = BloodCoatLayer.gone(state);
		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);
		if (shown.suit != null) {
			for (int bone = 0; bone < WreathSuitMesh.BONES; bone++) {
				if ((gone & limb(bone)) != 0) {
					continue;
				}
				float over = over(state, bone);
				poseStack.pushPose();
				part(model, bone).translateAndRotate(poseStack);
				bone(poseStack, collector, shown, bone, slim, over, lightCoords);
				poseStack.popPose();
			}
			if (shown.mask && (gone & Dismember.HEAD) == 0) {
				poseStack.pushPose();
				model.head.translateAndRotate(poseStack);
				float out = state.headEquipment.isEmpty() ? OVER_HAIR : OVER_HELMET;
				collector.submitCustomGeometry(poseStack, TYPE, (pose, to) -> WreathMask.draw(to, pose, shown.suit, shown.clock, shown.time, out));
				poseStack.popPose();
			}
		}
		if (shown.wreath != null) {
			model.body.translateAndRotate(poseStack);
			float out = chest(state) + plate(shown);
			collector.submitCustomGeometry(poseStack, TYPE, (pose, to) -> sigil(to, pose, shown, out));
		}
		poseStack.popPose();
	}

	/** How far out (pixels) a bone of the suit goes to clear the armour under it. */
	static float over(HumanoidRenderState state, int bone) {
		float leggings = state.legsEquipment.isEmpty() ? 0.0F : OVER_LEGGINGS;
		return bone >= WreathSuitMesh.RIGHT_LEG ? state.feetEquipment.isEmpty() ? leggings : OVER_ARMOUR : Math.max(chest(state), bone == WreathSuitMesh.BODY ? leggings : 0.0F);
	}

	/** And how far the wreath does, over a chestplate. */
	static float chest(HumanoidRenderState state) {
		return state.chestEquipment.isEmpty() ? 0.0F : OVER_ARMOUR;
	}

	/** How much further out (pixels) the wreath hangs over a suit's breastplate, as that comes together. */
	private static float plate(Shown shown) {
		float plate = shown.suit == null ? 0.0F : WreathFantasyArmor.front(shown.suit) + 0.5F - WreathSuitMesh.CHEST_Z;
		return Math.max(0.0F, plate) * share(shown.clock / (UP * 0.45F));
	}

	// ---- on somebody who's no player (Jaymo's Kingdoms' Gatekeeper, client.starlight.GatekeeperWreath, which calls these by name) -------------------

	/**
	 * One bone (0 the body, 1 the right arm, 2 the left, 3 the right leg, 4 the left) of the suit of the {@link SigilWreath} with this ordinal, {@code clock} seconds into
	 * its forming, with the pose at that bone's pivot ({@link WreathSuitMesh#PIVOTS}: the body's is the neck).
	 */
	public static void suitOn(PoseStack poseStack, SubmitNodeCollector collector, int wreath, int bone, float clock, float time, int lightCoords) {
		suitOn(poseStack, collector, wreath, bone, clock, time, lightCoords, 0.0F);
	}

	/** As above, {@code over} pixels out, for one with armour on under it. */
	static void suitOn(PoseStack poseStack, SubmitNodeCollector collector, int wreath, int bone, float clock, float time, int lightCoords, float over) {
		bone(poseStack, collector, new Shown(null, 0.0F, SigilWreath.values()[wreath], clock, time), bone, false, over, lightCoords);
	}

	/** The wreath itself over the chest, with the pose at the neck; {@code clock} as for {@link #suitOn}, or under 0 with no suit. */
	public static void hangOn(PoseStack poseStack, SubmitNodeCollector collector, int wreath, float clock, float time) {
		hangOn(poseStack, collector, wreath, clock, time, 0.0F);
	}

	/** As above, {@code over} pixels out, for one with armour on under it. */
	static void hangOn(PoseStack poseStack, SubmitNodeCollector collector, int wreath, float clock, float time, float over) {
		SigilWreath which = SigilWreath.values()[wreath];
		Shown shown = new Shown(which, 60.0F, clock < 0.0F ? null : which, clock, time);
		float out = over + plate(shown);
		collector.submitCustomGeometry(poseStack, TYPE, (pose, to) -> sigil(to, pose, shown, out));
	}

	static ModelPart part(HumanoidModel<?> model, int bone) {
		return switch (bone) {
			case WreathSuitMesh.RIGHT_ARM -> model.rightArm;
			case WreathSuitMesh.LEFT_ARM -> model.leftArm;
			case WreathSuitMesh.RIGHT_LEG -> model.rightLeg;
			case WreathSuitMesh.LEFT_LEG -> model.leftLeg;
			default -> model.body;
		};
	}

	static int limb(int bone) {
		return switch (bone) {
			case WreathSuitMesh.RIGHT_ARM -> Dismember.RIGHT_ARM;
			case WreathSuitMesh.LEFT_ARM -> Dismember.LEFT_ARM;
			case WreathSuitMesh.RIGHT_LEG -> Dismember.RIGHT_LEG;
			case WreathSuitMesh.LEFT_LEG -> Dismember.LEFT_LEG;
			default -> 0;
		};
	}

	/** First person, after the game draws your arm: the suit's own over it. */
	public static void renderHand(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, ModelPart arm, PlayerModel model) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		WreathSuit.State suit = player == null ? null : player.getAttached(WreathSuit.STATE);
		if (suit == null) {
			return;
		}
		double time = player.level().getGameTime() + (double) minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float clock = clock(suit, time);
		if (clock < 0.0F) {
			return;
		}
		boolean right = arm == model.rightArm;
		Shown shown = new Shown(null, 0.0F, SigilWreath.values()[suit.wreath()], clock, (float) (time % 72000.0 / 20.0));
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		bone(poseStack, collector, shown, right ? WreathSuitMesh.RIGHT_ARM : WreathSuitMesh.LEFT_ARM, BodyFit.slimHand(player, arm, right), 0.0F, lightCoords);
		poseStack.popPose();
	}

	// ---- drawing ------------------------------------------------------------------------------------------------------

	/** One bone's part of the suit, {@code over} pixels further out than on bare skin. */
	private static void bone(PoseStack poseStack, SubmitNodeCollector collector, Shown shown, int bone, boolean slim, float over, int lightCoords) {
		if (over > 0.0F) {
			// (spread about the limb's own middle, so its pixels stay joined up)
			float[] box = WreathSuitMesh.LIMBS[bone], pivot = WreathSuitMesh.PIVOTS[bone];
			float x = (box[0] + box[3] / 2.0F - pivot[0]) / 16.0F, y = (pivot[1] - box[1] - box[4] / 2.0F) / 16.0F;
			poseStack.translate(x, y, 0.0F);
			poseStack.scale(spread(box[3], over), spread(box[4], over), spread(box[5], over));
			poseStack.translate(-x, -y, 0.0F);
		}
		if (!WreathFantasyArmor.renderBone(poseStack, collector, shown.suit, bone, slim, shown.clock, shown.time, lightCoords)) {
			collector.submitCustomGeometry(poseStack, TYPE, (pose, to) -> suit(to, pose, shown, bone, slim));
		}
	}

	private static float spread(float size, float over) {
		float half = size / 2.0F + WreathSuitMesh.OFF;
		return (half + over) / half;
	}

	private static void suit(VertexConsumer to, PoseStack.Pose pose, Shown shown, int bone, boolean slim) {
		int[] tones = WreathSuitMesh.tones(shown.suit);
		float[] pivot = WreathSuitMesh.PIVOTS[bone];
		WreathSuitMesh.Move move = new WreathSuitMesh.Move();
		for (WreathSuitMesh.Texel t : WreathSuitMesh.texels(shown.suit, slim)) {
			if (t.bone != bone || WreathSuitMesh.move(shown.suit, t, shown.clock, move) == null || move.size <= 0.0F) {
				continue;
			}
			float hot = Mth.clamp(move.hot, 0.0F, 1.0F);
			int color = hot > 0.5F ? mix(tones[2], tones[3], hot * 2.0F - 1.0F) : mix(tones[t.tone], tones[2], hot * 2.0F);
			color = dim(color, 0.93F + 0.07F * Mth.sin(shown.time * 3.0F + t.cy * 0.4F));
			float cos = 1.0F, sin = 0.0F;
			if (move.turn != 0.0F) {
				cos = Mth.cos(move.turn);
				sin = Mth.sin(move.turn);
			}
			for (int i = 9; i >= 0; i -= 3) {
				float x = t.mx + (t.at[i] - t.mx) * move.size + move.x, y = t.my + (t.at[i + 1] - t.my) * move.size + move.y,
					z = t.mz + (t.at[i + 2] - t.mz) * move.size + move.z;
				vertex(to, pose, x * cos - z * sin - pivot[0], y - pivot[1], x * sin + z * cos - pivot[2], color, t.nx, t.ny, t.nz);
			}
		}
	}

	/** The wreath over the chest: drawn in as it's put on, flaring as it's called, its border turning round its mark. */
	private static void sigil(VertexConsumer to, PoseStack.Pose pose, Shown shown, float over) {
		int[] tones = WreathSuitMesh.tones(shown.wreath);
		float clock = shown.suit == null ? -1.0F : shown.clock;
		float call = clock < 0.0F ? 0.0F : share(clock / 0.18F) * share(1.0F - (clock - 0.18F) / 0.5F);
		float cell = CELL * (1.0F + 0.55F * call), turn = shown.time * TURN + Mth.clamp(clock, 0.0F, UP) * TURN_FORMING;
		float z = WreathSuitMesh.CHEST_Z + over + call * 1.1F + 0.15F * Mth.sin(shown.time * 2.0F), cos = Mth.cos(turn), sin = Mth.sin(turn);
		float down = WreathSuitMesh.CHEST_Y - WreathSuitMesh.PIVOTS[WreathSuitMesh.BODY][1];
		for (WreathSuitMesh.Cell c : WreathSuitMesh.sigil(shown.wreath)) {
			float in = (shown.since - (c.mark() ? 0.75F + (float) Math.hypot(c.x(), c.y()) * 0.04F : c.round() * 0.8F)) / 0.18F;
			if (in <= 0.0F) {
				continue;
			}
			float size = 0.52F * share(in);
			int color = mix(tones[Math.max(1, c.tone())], tones[3], share(share(1.6F - in * 0.5F) + call * 0.8F) * 0.8F);
			for (int i = 3; i >= 0; i--) {
				float x = c.x() + (i == 1 || i == 2 ? size : -size), y = c.y() + (i < 2 ? size : -size);
				float ax = c.mark() ? x : x * cos - y * sin, ay = c.mark() ? y : x * sin + y * cos;
				vertex(to, pose, ax * cell, down + ay * cell, z + (c.mark() ? 0.25F : 0.0F), color, 0.0F, 0.0F, 1.0F);
			}
		}
	}

	/** A corner {@code x} left, {@code y} up and {@code z} out in front of the bone's pivot (pixels): the model's own y runs down and its front is -z. */
	static void vertex(VertexConsumer to, PoseStack.Pose pose, float x, float y, float z, int color, float nx, float ny, float nz) {
		to.addVertex(pose, x / 16.0F, -y / 16.0F, -z / 16.0F).setColor(0xFF000000 | color).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, nx, -ny, -nz);
	}

	private static float share(float x) {
		return Mth.clamp(x, 0.0F, 1.0F);
	}

	static int mix(int from, int to, float much) {
		return (int) Mth.lerp(much, from >> 16 & 0xFF, to >> 16 & 0xFF) << 16 | (int) Mth.lerp(much, from >> 8 & 0xFF, to >> 8 & 0xFF) << 8
			| (int) Mth.lerp(much, from & 0xFF, to & 0xFF);
	}

	private static int dim(int color, float by) {
		return (int) ((color >> 16 & 0xFF) * by) << 16 | (int) ((color >> 8 & 0xFF) * by) << 8 | (int) ((color & 0xFF) * by);
	}
}
