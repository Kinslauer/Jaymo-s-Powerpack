package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.fight.SwingPose;
import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.Shields;
import com.jaymospowers.power.arsenal.ArsenalVoid;
import com.jaymospowers.power.arsenal.ArsenalWard;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * An Arsenal's plain guard drawn ({@link ArsenalWard}), for everyone in view: the off hand turned to void (the starfield a
 * void rift shows) from the fingers up past the wrist, further up the arm as it takes a blow; and the rift where the blow
 * was met, before that hand or on the shield's face, that swallows it and closes.
 */
public final class ArsenalWardClient {
	/** The rift: ticks to tear open, to stay, and to close; its radius (blocks), and a parry's. */
	private static final float OPEN = 1.5F, STAY = 5.0F, CLOSE = 6.0F;
	private static final double RADIUS = 0.30, PARRY_RADIUS = 0.42;
	/** How far before the shoulder the hand's rift opens (blocks), and how far off the shield's face its own does. */
	private static final double HAND_AHEAD = 0.85, FACE_OFF = 0.06;

	private record Blow(ArsenalWard.Met met, long start) {
	}

	private static final Map<Integer, Blow> BLOWS = new HashMap<>();

	private ArsenalWardClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ArsenalWard.Met.TYPE, (payload, context) -> {
			if (context.client().level != null) {
				BLOWS.put(payload.id(), new Blow(payload, context.client().level.getGameTime()));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BLOWS.clear());
		LevelRenderEvents.COLLECT_SUBMITS.register(ArsenalWardClient::render);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof PlayerModel) {
				helper.register(layer(renderer));
			}
		});
	}

	/** How open the rift of a blow {@code t} ticks old is (0 to 1). */
	private static float open(float t) {
		float in = Math.clamp(t / OPEN, 0.0F, 1.0F), out = Math.clamp((t - OPEN - STAY) / CLOSE, 0.0F, 1.0F);
		return in * (2.0F - in) * (1.0F - out * out);
	}

	/**
	 * How far (0 to 1) {@code player}'s void hand has gone to the blow it just met, whose place is put in {@code to} (from the
	 * neck, in a model's pixels: y down, ahead is -z).
	 */
	public static float meeting(Player player, float partialTick, Vector3f to) {
		Blow blow = BLOWS.get(player.getId());
		if (blow == null || blow.met.shield()) {
			return 0.0F;
		}
		float pixels = 16.0F / (0.9375F * Math.max(0.25F, player.getScale()));
		// (across: a model's right is -x)
		to.set(-blow.met.right() * pixels, 24.0F - blow.met.up() * pixels, -Math.max(0.2F, blow.met.ahead()) * pixels);
		return open(player.level().getGameTime() - blow.start + partialTick);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || BLOWS.isEmpty()) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (Iterator<Blow> all = BLOWS.values().iterator(); all.hasNext();) {
			Blow blow = all.next();
			float t = level.getGameTime() - blow.start + partialTick;
			if (t > OPEN + STAY + CLOSE || !(level.getEntity(blow.met.id()) instanceof Player player)) {
				all.remove();
				continue;
			}
			float open = open(t);
			Vec3 feet = player.getPosition(partialTick);
			if (open > 0.01F && feet.distanceToSqr(camera) < 64.0 * 64.0) {
				rift(context, player, feet, camera, blow.met, open, t, partialTick);
			}
		}
	}

	private static void rift(LevelRenderContext context, Player player, Vec3 feet, Vec3 camera, ArsenalWard.Met met, float open, float t, float partialTick) {
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getViewYRot(partialTick));
		Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
		Vec3 at = feet.add(right.scale(met.right())).add(0.0, met.up(), 0.0).add(ahead.scale(met.ahead()));
		double radius = (met.parry() ? PARRY_RADIUS : RADIUS) * player.getScale() * open;
		if (!met.shield()) {
			// before the void hand, square to the way it reaches
			float off = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? -1.0F : 1.0F;
			Vec3 shoulder = feet.add(right.scale(off * 0.32 * player.getScale())).add(0.0, player.getBbHeight() * 0.76, 0.0);
			Vec3 way = at.subtract(shoulder);
			way = way.lengthSqr() < 1.0E-4 ? ahead : way.normalize();
			Vec3 side = way.cross(new Vec3(0.0, 1.0, 0.0));
			side = side.lengthSqr() < 1.0E-4 ? right : side.normalize();
			RiftPortals.disc(context.submitNodeCollector(), context.poseStack(), shoulder.add(way.scale(HAND_AHEAD * player.getScale())).subtract(camera), side,
				side.cross(way), way, radius, radius, t * 0.12, true);
			return;
		}
		InteractionHand hand = Shields.hand(player);
		Shields.Kind kind = hand == null ? null : Shields.kind(player.getItemInHand(hand));
		if (kind == null) {
			return;
		}
		Shields.Face face = Shields.Face.of(player, hand, kind, GuardStance.MIDDLE, GuardStance.MIDDLE, 1.0F);
		Vec3 middle = face.center().add(feet.subtract(player.position()));
		// (kept on the face, as wide as it leaves room for)
		double rx = Math.min(radius, face.halfW()), ry = Math.min(radius, face.halfH());
		Vec3 from = at.subtract(middle);
		double across = Mth.clamp(from.dot(face.right()), rx - face.halfW(), face.halfW() - rx);
		double up = Mth.clamp(from.dot(face.up()), ry - face.halfH(), face.halfH() - ry);
		Vec3 on = middle.add(face.right().scale(across)).add(face.up().scale(up)).add(face.normal().scale(face.halfD() + FACE_OFF));
		RiftPortals.disc(context.submitNodeCollector(), context.poseStack(), on.subtract(camera), face.right(), face.up(), face.normal(), rx, ry, t * 0.12,
			ArsenalVoid.isVoid(player));
	}

	// ----- the hand -----

	/** The void hand: the forearm and hand, a little over the skin and sleeve (or over a worn chestplate's arm), for a wide arm or a slim one. */
	private static final ModelPart[] HANDS = new ModelPart[8];

	private static ModelPart hand(boolean right, boolean slim, boolean armoured) {
		int i = (right ? 1 : 0) + (slim ? 2 : 0) + (armoured ? 4 : 0);
		if (HANDS[i] == null) {
			float wide = slim ? 3.0F : 4.0F, over = armoured ? 1.1F : 0.35F;
			MeshDefinition mesh = new MeshDefinition();
			mesh.getRoot().addOrReplaceChild("hand", CubeListBuilder.create().texOffs(0, 0).addBox((right ? 1.0F - wide : -1.0F) - over, 4.0F, -2.0F - over,
				wide + 2.0F * over, 6.0F + over, 4.0F + 2.0F * over), PartPose.ZERO);
			HANDS[i] = LayerDefinition.create(mesh, 32, 32).bakeRoot().getChild("hand");
		}
		return HANDS[i];
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	private static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
			float amount = state.isInvisible ? 0.0F : SwingPose.voidHand(state);
			if (Math.abs(amount) < 0.1F) {
				return;
			}
			PlayerModel model = getParentModel();
			boolean right = amount < 0.0F;
			ModelPart arm = right ? model.rightArm : model.leftArm;
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			arm.translateAndRotate(poseStack);
			// (it comes over the hand from the fingertips up)
			float up = Math.abs(amount);
			poseStack.translate(0.0F, 10.0F / 16.0F * (1.0F - up), 0.0F);
			poseStack.scale(1.0F, up, 1.0F);
			boolean slim = com.jaymospowers.client.costume.CostumeModels.slim(model, state);
			collector.submitModelPart(hand(right, slim, !state.chestEquipment.isEmpty()), poseStack, RenderTypes.endGateway(), light, OverlayTexture.NO_OVERLAY, null);
			poseStack.popPose();
		}
	}
}
