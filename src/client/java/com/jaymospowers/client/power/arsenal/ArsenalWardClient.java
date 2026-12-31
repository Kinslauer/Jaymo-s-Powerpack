package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.costume.CostumeModels;
import com.jaymospowers.client.fight.SwingPose;
import com.jaymospowers.client.mixin.ItemLayerAccessor;
import com.jaymospowers.client.mixin.ItemStateLayersAccessor;
import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.Shields;
import com.jaymospowers.power.arsenal.ArsenalVoid;
import com.jaymospowers.power.arsenal.ArsenalWard;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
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
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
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
	/** How far before the shoulder the hand's rift opens (blocks). */
	private static final double HAND_AHEAD = 0.85;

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
		// (across: a model's right is -x; the neck is two pixels over the shoulders the arms are laid from)
		to.set(-blow.met.right() * pixels, 22.0F - blow.met.up() * pixels, -Math.max(0.2F, blow.met.ahead()) * pixels);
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
			if (blow.met.shield()) {
				if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
					ownRift(context, player, blow, open, t);
				}
				continue; // (else drawn with the shield: onShield)
			}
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
		// before the void hand, square to the way it reaches
		float off = player.getMainArm() == HumanoidArm.RIGHT ? -1.0F : 1.0F;
		Vec3 shoulder = feet.add(right.scale(off * 0.32 * player.getScale())).add(0.0, player.getBbHeight() * 0.76, 0.0);
		Vec3 way = at.subtract(shoulder);
		way = way.lengthSqr() < 1.0E-4 ? ahead : way.normalize();
		Vec3 side = way.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-4 ? right : side.normalize();
		RiftPortals.disc(context.submitNodeCollector(), context.poseStack(), shoulder.add(way.scale(HAND_AHEAD * player.getScale())).subtract(camera), side,
			side.cross(way), way, radius, radius, t * 0.12, true);
	}

	// ----- the shield -----

	/** A rift on a drawn shield: how open, how old (ticks), its radius (blocks), where on the face (-1 to 1 across and up), which arm, the way its holder looks, and from your own eyes on your own body, the way to the blow. */
	private record OnShield(float open, float t, double radius, boolean voidRift, double across, double up, HumanoidArm arm, Vec3 ahead,
		@Nullable Vec3 seen) {
	}

	private static final RenderStateDataKey<OnShield> ON_SHIELD = RenderStateDataKey.create(() -> "jaymospowers:arsenal_ward_shield");

	/** From the avatar renderer's extractRenderState: the rift {@code entity}'s shield shows just now, if any. */
	public static void extract(Avatar entity, AvatarRenderState state, float partialTick) {
		state.setData(ON_SHIELD, BLOWS.isEmpty() || !(entity instanceof Player player) ? null : onShieldNow(player, partialTick));
	}

	private static @Nullable OnShield onShieldNow(Player player, float partialTick) {
		Blow blow = BLOWS.get(player.getId());
		if (blow == null || !blow.met.shield()) {
			return null;
		}
		float t = player.level().getGameTime() - blow.start + partialTick, open = open(t);
		InteractionHand hand = Shields.hand(player);
		Shields.Kind kind = hand == null ? null : Shields.kind(player.getItemInHand(hand));
		if (kind == null || open <= 0.01F) {
			return null;
		}
		Shields.Face face = Shields.Face.of(player, hand, kind, GuardStance.MIDDLE, GuardStance.MIDDLE, 1.0F);
		Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYHeadRot());
		Vec3 to = new Vec3(-ahead.z, 0.0, ahead.x).scale(blow.met.right()).add(0.0, blow.met.up(), 0.0).add(ahead.scale(blow.met.ahead()));
		Vec3 from = player.position().add(to).subtract(face.center());
		Minecraft minecraft = Minecraft.getInstance();
		boolean yours = player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
		return new OnShield(open, t, (blow.met.parry() ? PARRY_RADIUS : RADIUS) * player.getScale(), ArsenalVoid.isVoid(player),
			Mth.clamp(from.dot(face.right()) / face.halfW(), -1.0, 1.0), Mth.clamp(from.dot(face.up()) / face.halfH(), -1.0, 1.0),
			hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite(), ahead,
			yours ? to.subtract(0.0, player.getEyeHeight(), 0.0) : null);
	}

	/** A rift laid on a shield: its middle, the ways across, up and out of the face, and its half sizes. */
	private record Laid(Vec3 at, Vec3 right, Vec3 up, Vec3 normal, double rx, double ry) {
	}

	/** Your own shield's rift as the hands were last drawn (view space), and the blow it is for. */
	private static @Nullable Laid own;
	private static @Nullable Blow ownBlow;

	/** {@code item} is about to be drawn in {@code arm}'s hand, on the body: its rift goes on it. */
	public static void onShield(ArmedEntityRenderState state, ItemStackRenderState item, HumanoidArm arm, PoseStack poses, SubmitNodeCollector collector) {
		OnShield rift = state.getData(ON_SHIELD);
		if (rift == null || rift.arm != arm || item.isEmpty()) {
			return;
		}
		Laid laid = lay(rift, item, poses, rift.ahead, rift.seen);
		if (laid != null) {
			RiftPortals.disc(collector, new PoseStack(), laid.at, laid.right, laid.up, laid.normal, laid.rx, laid.ry, rift.t * 0.12, rift.voidRift);
		}
	}

	/**
	 * Your own shield is about to be drawn by the hands at the corner of your view. Its rift is only placed here, and drawn
	 * with the world ({@link #ownRift}): the hands go over it, and a shader pack's own pass for the hands doesn't draw it.
	 */
	public static void onOwnShield(InteractionHand hand, ItemStackRenderState item, float partialTick, PoseStack poses) {
		Player player = Minecraft.getInstance().player;
		if (BLOWS.isEmpty() || player == null || item.isEmpty() || Shields.hand(player) != hand) {
			return;
		}
		OnShield rift = onShieldNow(player, partialTick);
		if (rift != null) {
			ownBlow = BLOWS.get(player.getId());
			ArsenalWard.Met met = ownBlow.met;
			own = lay(rift, item, poses, new Vec3(0.0, 0.0, -1.0), new Vec3(met.right(), met.up() - player.getEyeHeight(), -Math.max(0.3, met.ahead())));
		}
	}

	/** Draws the rift {@link #onOwnShield} placed, brought from the hands' field of view to the world's. */
	private static void ownRift(LevelRenderContext context, Player player, Blow blow, float open, float t) {
		Laid own = ownBlow == blow && ArsenalWardClient.own != null ? ArsenalWardClient.own : unplaced(player);
		if (own == null) {
			return;
		}
		CameraRenderState camera = context.levelState().cameraRenderState;
		double wider = Math.tan(Math.toRadians(Minecraft.getInstance().gameRenderer.mainCamera().getFov()) * 0.5) / Math.tan(Math.toRadians(camera.hudFov) * 0.5);
		Vec3 at = new Vec3(own.at.x * wider, own.at.y * wider, own.at.z);
		double radius = (blow.met.parry() ? PARRY_RADIUS : RADIUS) * player.getScale() * open * wider;
		RiftPortals.disc(context.submitNodeCollector(), context.poseStack(), turned(at, camera), turned(own.right, camera), turned(own.up, camera),
			turned(own.normal, camera), Math.min(radius, own.rx * wider), Math.min(radius, own.ry * wider), t * 0.12, ArsenalVoid.isVoid(player));
	}

	/**
	 * For a shield another mod's hands draw (Hold My Items does), which never tell where it is: low on the shield's side. Null
	 * for a shield your own body holds up, whose rift is drawn on it.
	 */
	private static @Nullable Laid unplaced(Player player) {
		InteractionHand hand = Shields.hand(player);
		if (hand == null || !Shields.vanillaLook(player.getItemInHand(hand))) {
			return null;
		}
		double side = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT) ? 1.0 : -1.0;
		return new Laid(new Vec3(side * 0.5, -0.28, -0.9), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 1.0, 0.0), new Vec3(0.0, 0.0, -1.0), RADIUS, RADIUS);
	}

	private static Vec3 turned(Vec3 view, CameraRenderState camera) {
		return new Vec3(camera.orientation.transform(view.toVector3f()));
	}

	/**
	 * Where {@code rift} goes on a shield as that stands, found from the item's own outline. {@code ahead}: the way its holder
	 * looks. {@code seen}: from your own eyes, the way to the blow; the face is turned from you then, so the rift goes at the
	 * edge nearest the blow, half past the rim. Null for a shield seen from outside.
	 */
	private static @Nullable Laid lay(OnShield rift, ItemStackRenderState item, PoseStack poses, Vec3 ahead, @Nullable Vec3 seen) {
		ItemStateLayersAccessor layers = (ItemStateLayersAccessor) item;
		PoseStack held = new PoseStack();
		((ItemLayerAccessor) layers.jaymospowers$layers()[0]).jaymospowers$transform().apply(layers.jaymospowers$context().leftHand(), held.last());
		Matrix4f world = poses.last().pose(), hold = held.last().pose();
		List<Vector3f> outline = new ArrayList<>();
		item.visitExtents(point -> outline.add(world.transformPosition(new Vector3f(point))));
		if (outline.isEmpty()) {
			return null;
		}
		// (a shield is thinnest from front to back)
		Vec3 normal = null;
		double thin = Double.MAX_VALUE;
		for (int i = 0; i < 3; i++) {
			Vector3f axis = world.transformDirection(hold.transformDirection(new Vector3f(i == 0 ? 1.0F : 0.0F, i == 1 ? 1.0F : 0.0F, i == 2 ? 1.0F : 0.0F)));
			if (axis.lengthSquared() < 1.0E-8F) {
				return null;
			}
			Vec3 way = new Vec3(axis.normalize());
			double[] span = span(outline, way);
			if (span[1] - span[0] < thin) {
				thin = span[1] - span[0];
				normal = way;
			}
		}
		normal = outward(outline, normal, ahead);
		Vec3 right = normal.cross(new Vec3(0.0, 1.0, 0.0));
		if (right.lengthSqr() < 1.0E-4) {
			return null; // (lying flat: no face to the front)
		}
		right = right.normalize();
		Vec3 up = right.cross(normal);
		double[] wide = span(outline, right), high = span(outline, up);
		double rx = Math.min(rift.radius, (wide[1] - wide[0]) * 0.5 / RiftPortals.RIM) * rift.open;
		double ry = Math.min(rift.radius, (high[1] - high[0]) * 0.5 / RiftPortals.RIM) * rift.open;
		double front = span(outline, normal)[1] + 0.02;
		double across = place(wide, rx * RiftPortals.RIM, rift.across), above = place(high, ry * RiftPortals.RIM, rift.up);
		if (seen != null) {
			Vec3 middle = right.scale(place(wide, 0.0, 0.0)).add(up.scale(place(high, 0.0, 0.0))).add(normal.scale(front));
			double far = seen.dot(ahead);
			Vec3 sight = Math.abs(far) < 0.05 ? middle : seen.scale(middle.dot(ahead) / far); // (the blow brought to the shield's own distance)
			across = Mth.clamp(sight.dot(right), wide[0], wide[1]);
			above = Mth.clamp(sight.dot(up), high[0], high[1]);
		}
		return new Laid(right.scale(across).add(up.scale(above)).add(normal.scale(front)), right, up, normal, rx, ry);
	}

	/**
	 * Which way along {@code axis} a shield of this {@code outline} faces: its handle stands out behind the board (the points
	 * furthest from its middle line), further than anything does before it. A plain board faces {@code ahead}.
	 */
	private static Vec3 outward(List<Vector3f> outline, Vec3 axis, Vec3 ahead) {
		Vec3 middle = Vec3.ZERO;
		for (Vector3f point : outline) {
			middle = middle.add(new Vec3(point).scale(1.0 / outline.size()));
		}
		double[] off = new double[outline.size()];
		double widest = 0.0;
		for (int i = 0; i < off.length; i++) {
			off[i] = new Vec3(outline.get(i)).subtract(middle).cross(axis).length();
			widest = Math.max(widest, off[i]);
		}
		double least = Double.MAX_VALUE, most = -Double.MAX_VALUE;
		for (int i = 0; i < off.length; i++) {
			if (off[i] > widest * 0.8) {
				double at = new Vec3(outline.get(i)).dot(axis);
				least = Math.min(least, at);
				most = Math.max(most, at);
			}
		}
		double[] all = span(outline, axis);
		double before = all[1] - most, behind = least - all[0];
		if (Math.abs(before - behind) > (all[1] - all[0]) * 0.1) {
			return before < behind ? axis : axis.scale(-1.0);
		}
		return axis.dot(ahead) < 0.0 ? axis.scale(-1.0) : axis;
	}

	/** The least and most of {@code points} along {@code way}. */
	private static double[] span(List<Vector3f> points, Vec3 way) {
		double[] span = {Double.MAX_VALUE, -Double.MAX_VALUE};
		for (Vector3f point : points) {
			double at = point.x * way.x + point.y * way.y + point.z * way.z;
			span[0] = Math.min(span[0], at);
			span[1] = Math.max(span[1], at);
		}
		return span;
	}

	/** {@code part} (-1 to 1) of the way over {@code span}, with room for a rift of {@code radius}. */
	private static double place(double[] span, double radius, double part) {
		return (span[0] + span[1]) * 0.5 + part * Math.max(0.0, (span[1] - span[0]) * 0.5 - radius);
	}

	// ----- the hand -----

	/** Stars and the purple edge over the void, which a shader pack may draw plain black. */
	private static final Identifier SHEEN = JaymosPowers.id("textures/entity/arsenal/void_hand.png");
	private static final String PIECE = "void_hand";
	/** How far each skin of the hand stands off the arm (pixels): the void, its sheen, and both again over a worn chestplate's arm. */
	private static final float[] OVER = {0.35F, 0.4F, 1.1F, 1.15F};

	/** The forearm and hand on one side, {@code over} pixels larger than the arm. */
	private static LayerDefinition piece(boolean right, boolean slim, float over) {
		MeshDefinition mesh = CostumeModels.bareBones(slim);
		float wide = slim ? 3.0F : 4.0F;
		mesh.getRoot().getChild(right ? "right_arm" : "left_arm").addOrReplaceChild(PIECE, CubeListBuilder.create().texOffs(0, 0)
			.addBox((right ? 1.0F - wide : -1.0F) - over, 4.0F, -2.0F - over, wide + 2.0F * over, 6.0F + over, 4.0F + 2.0F * over), PartPose.ZERO);
		return LayerDefinition.create(mesh, 32, 32);
	}

	/** The hand alone, on its arm as that is posed, come over it from the fingertips up as far as the guard is up. */
	private static void show(PlayerModel model, AvatarRenderState state) {
		float amount = SwingPose.voidHand(state), up = Math.abs(amount);
		ModelPart arm = amount < 0.0F ? model.rightArm : model.leftArm;
		if (arm.hasChild(PIECE)) {
			ModelPart hand = arm.getChild(PIECE);
			arm.visible = hand.visible = true;
			hand.yScale = up;
			hand.y = 10.0F * (1.0F - up);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	private static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		private final PlayerModel[] hands = new PlayerModel[OVER.length * 4];

		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
			super(parent);
		}

		private PlayerModel hand(boolean right, boolean slim, int skin) {
			int i = skin * 4 + (right ? 1 : 0) + (slim ? 2 : 0);
			if (this.hands[i] == null) {
				this.hands[i] = CostumeModels.worn(piece(right, slim, OVER[skin]), slim, this::getParentModel, ArsenalWardClient::show);
			}
			return this.hands[i];
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
			float amount = state.isInvisible ? 0.0F : SwingPose.voidHand(state);
			if (Math.abs(amount) < 0.1F) {
				return;
			}
			PlayerModel parent = getParentModel();
			CostumeModels.wear(state, parent);
			boolean right = amount < 0.0F, slim = CostumeModels.slim(parent, state);
			int skin = state.chestEquipment.isEmpty() ? 0 : 2;
			collector.order(1).submitModel(hand(right, slim, skin), state, poseStack, RenderTypes.endGateway(), light, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			collector.order(2).submitModel(hand(right, slim, skin + 1), state, poseStack, RenderTypes.entityTranslucentEmissive(SHEEN), light,
				OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		}
	}
}
