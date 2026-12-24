/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * client/renderer/model/entity/ChameleonModel.java), GNU General Public License v3: see
 * kingdoms/src/main/resources/licenses/cold-sweat/LICENSE. An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: its parts are found by a written-out tree instead of reflection on ModelPart's children; its animation time
 * and default poses are kept on the entity and the model, not in Cold Sweat's animation manager; one model for young and
 * grown (the renderer halves the young); its shape and how its head, eyes, tail and tongue move are Cold Sweat's.
 */
package com.jaymoskingdoms.client.chameleon;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.chameleon.Chameleon;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The chameleon's model and how it moves. */
public class ChameleonModel extends EntityModel<ChameleonRenderer.State> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("chameleon"), "main");

	private static final Set<String> TONGUE_PARTS = Set.of("Tongue1", "Tongue2", "Tongue3");
	/** Each part under its parent (a name with no parent here hangs off the root). */
	private static final String[][] TREE = {
		{"Body", null}, {"Head", null}, {"TopFrill", "Head"}, {"Jaw", "Head"}, {"RightEye", "Head"}, {"LeftEye", "Head"},
		{"Tongue1", "Head"}, {"Tongue2", "Tongue1"}, {"Tongue3", "Tongue2"},
		{"RightFrontLeg", "Body"}, {"RightFrontLeg2", "RightFrontLeg"}, {"RightFrontFoot1", "RightFrontLeg2"}, {"RightFrontFoot2", "RightFrontLeg2"},
		{"LeftFrontLeg", "Body"}, {"LeftFrontLeg2", "LeftFrontLeg"}, {"LeftFrontFoot1", "LeftFrontLeg2"}, {"LeftFrontFoot2", "LeftFrontLeg2"},
		{"RightBackLeg", "Body"}, {"RightBackLeg2", "RightBackLeg"}, {"RightBackFoot1", "RightBackLeg2"}, {"RightBackFoot2", "RightBackLeg2"},
		{"LeftBackLeg", "Body"}, {"LeftBackLeg2", "LeftBackLeg"}, {"LeftBackFoot1", "LeftBackLeg2"}, {"LeftBackFoot2", "LeftBackLeg2"},
		{"Tail", "Body"}, {"Tail2", "Tail"}, {"Tail3", "Tail2"}};

	final Map<String, ModelPart> modelParts = new LinkedHashMap<>();
	private final Map<String, PartPose> defaultPoses = new HashMap<>();
	final ModelPart body;
	final ModelPart head;
	/** Only draws the tongue, which uses another render type. */
	final boolean tongueOnly;

	public ChameleonModel(ModelPart root) {
		this(root, false);
	}

	public ChameleonModel(ModelPart root, boolean tongueOnly) {
		super(root, RenderTypes::entityTranslucent);
		this.tongueOnly = tongueOnly;
		for (String[] node : TREE) {
			ModelPart parent = node[1] == null ? root : this.modelParts.get(node[1]);
			this.modelParts.put(node[0], parent.getChild(node[0]));
		}
		this.body = this.modelParts.get("Body");
		this.head = this.modelParts.get("Head");
		this.head.y += 24.2F;
		this.body.y -= 0.8F;
		this.modelParts.forEach((name, part) -> this.defaultPoses.put(name, part.storePose()));
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition meshdefinition = new MeshDefinition();
		PartDefinition partdefinition = meshdefinition.getRoot();

		PartDefinition Body = partdefinition.addOrReplaceChild("Body", CubeListBuilder.create().texOffs(1, 16).addBox(-2.0F, -8.0F, -3.0F, 4.0F, 7.0F, 9.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 24.0F, 0.0F));

		PartDefinition Head = partdefinition.addOrReplaceChild("Head", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -2.0F, -7.0F, 4.0F, 4.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -5.0F, -3.0F));

		PartDefinition TopFrill = Head.addOrReplaceChild("TopFrill", CubeListBuilder.create().texOffs(30, 0).addBox(-1.0F, 1.4F, 0.05F, 2.0F, 4.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offsetAndRotation(0.0F, -3.0F, -5.0F, 0.7418F, 0.0F, 0.0F));

		PartDefinition Jaw = Head.addOrReplaceChild("Jaw", CubeListBuilder.create().texOffs(15, 7).addBox(-2.0F, 0.0F, -7.0F, 4.0F, 1.0F, 7.0F, new CubeDeformation(0.0F))
		.texOffs(18, 15).addBox(0.0F, 1.0F, -6.0F, 0.0F, 1.0F, 6.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 2.0F, 0.0F));

		PartDefinition RightEye = Head.addOrReplaceChild("RightEye", CubeListBuilder.create().texOffs(15, 1).addBox(-1.5F, -1.5F, -1.5F, 2.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(-1.5F, 0.0F, -3.5F));

		PartDefinition LeftEye = Head.addOrReplaceChild("LeftEye", CubeListBuilder.create().texOffs(15, 1).mirror().addBox(-0.0005F, -1.4782F, -1.634F, 2.0F, 3.0F, 3.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(1.0005F, -0.0218F, -3.366F));

		PartDefinition Tongue1 = Head.addOrReplaceChild("Tongue1", CubeListBuilder.create().texOffs(27, 25).addBox(-1.0F, 0.0F, -7.0F, 2.0F, 0.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 2.0F, 0.0F));

		PartDefinition Tongue2 = Tongue1.addOrReplaceChild("Tongue2", CubeListBuilder.create().texOffs(27, 25).addBox(-1.0F, -3.0F, -10.0F, 2.0F, 0.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 3.0F, 3.0F));

		PartDefinition Tongue3 = Tongue2.addOrReplaceChild("Tongue3", CubeListBuilder.create().texOffs(27, 25).addBox(-1.0F, -3.0F, -10.0F, 2.0F, 0.0F, 7.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 0.0F));

		PartDefinition RightFrontLeg = Body.addOrReplaceChild("RightFrontLeg", CubeListBuilder.create().texOffs(38, 25).mirror().addBox(-4.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-2.0F, -3.0F, -1.0F));

		PartDefinition RightFrontLeg2 = RightFrontLeg.addOrReplaceChild("RightFrontLeg2", CubeListBuilder.create().texOffs(38, 29).mirror().addBox(-4.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-4.0F, 0.0F, 0.0F));

		PartDefinition RightFrontFoot1 = RightFrontLeg2.addOrReplaceChild("RightFrontFoot1", CubeListBuilder.create().texOffs(28, 27).mirror().addBox(0.0F, -3.0F, -1.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-4.0F, 0.0F, 0.0F));

		PartDefinition RightFrontFoot2 = RightFrontLeg2.addOrReplaceChild("RightFrontFoot2", CubeListBuilder.create().texOffs(28, 24).mirror().addBox(0.0F, 0.0F, -1.0F, 0.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-4.0F, 0.0F, 0.0F));

		PartDefinition LeftFrontLeg = Body.addOrReplaceChild("LeftFrontLeg", CubeListBuilder.create().texOffs(38, 25).addBox(0.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(2.0F, -3.0F, -1.0F));

		PartDefinition LeftFrontLeg2 = LeftFrontLeg.addOrReplaceChild("LeftFrontLeg2", CubeListBuilder.create().texOffs(38, 29).addBox(0.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(4.0F, 0.0F, 0.0F));

		PartDefinition LeftFrontFoot1 = LeftFrontLeg2.addOrReplaceChild("LeftFrontFoot1", CubeListBuilder.create().texOffs(28, 27).addBox(0.0F, -3.0F, -1.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offset(4.0F, 0.0F, 0.0F));

		PartDefinition LeftFrontFoot2 = LeftFrontLeg2.addOrReplaceChild("LeftFrontFoot2", CubeListBuilder.create().texOffs(28, 24).addBox(0.0F, 0.0F, -1.0F, 0.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(4.0F, 0.0F, 0.0F));

		PartDefinition RightBackLeg = Body.addOrReplaceChild("RightBackLeg", CubeListBuilder.create().texOffs(38, 25).mirror().addBox(-4.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-2.0F, -3.0F, 4.0F));

		PartDefinition RightBackLeg2 = RightBackLeg.addOrReplaceChild("RightBackLeg2", CubeListBuilder.create().texOffs(38, 29).mirror().addBox(-4.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-4.0F, 0.0F, 0.0F));

		PartDefinition RightBackFoot1 = RightBackLeg2.addOrReplaceChild("RightBackFoot1", CubeListBuilder.create().texOffs(28, 27).mirror().addBox(0.0F, -3.0F, -1.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-4.0F, 0.0F, 0.0F));

		PartDefinition RightBackFoot2 = RightBackLeg2.addOrReplaceChild("RightBackFoot2", CubeListBuilder.create().texOffs(28, 24).mirror().addBox(0.0F, 0.0F, -1.0F, 0.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)).mirror(false), PartPose.offset(-4.0F, 0.0F, 0.0F));

		PartDefinition LeftBackLeg = Body.addOrReplaceChild("LeftBackLeg", CubeListBuilder.create().texOffs(38, 25).addBox(0.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(2.0F, -3.0F, 4.0F));

		PartDefinition LeftBackLeg2 = LeftBackLeg.addOrReplaceChild("LeftBackLeg2", CubeListBuilder.create().texOffs(38, 29).addBox(0.0F, -1.0F, -1.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(4.0F, 0.0F, 0.0F));

		PartDefinition LeftBackFoot1 = LeftBackLeg2.addOrReplaceChild("LeftBackFoot1", CubeListBuilder.create().texOffs(28, 27).addBox(0.0F, -3.0F, -1.0F, 0.0F, 3.0F, 2.0F, new CubeDeformation(0.0F)), PartPose.offset(4.0F, 0.0F, 0.0F));

		PartDefinition LeftBackFoot2 = LeftBackLeg2.addOrReplaceChild("LeftBackFoot2", CubeListBuilder.create().texOffs(27, 24).addBox(0.0F, 0.0F, -1.0F, 0.0F, 2.0F, 1.0F, new CubeDeformation(0.0F)), PartPose.offset(4.0F, 0.0F, 0.0F));

		PartDefinition Tail = Body.addOrReplaceChild("Tail", CubeListBuilder.create().texOffs(34, 18).addBox(-1.5F, -1.5F, 0.0F, 3.0F, 3.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, -3.5F, 6.0F));

		PartDefinition Tail2 = Tail.addOrReplaceChild("Tail2", CubeListBuilder.create().texOffs(38, 13).addBox(-1.0F, -1.0F, 0.0F, 2.0F, 2.0F, 3.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 4.0F));

		PartDefinition Tail3 = Tail2.addOrReplaceChild("Tail3", CubeListBuilder.create().texOffs(0, 17).addBox(-0.5F, -1.0F, 0.0F, 1.0F, 4.0F, 4.0F, new CubeDeformation(0.0F)), PartPose.offset(0.0F, 0.0F, 3.0F));

		return LayerDefinition.create(meshdefinition, 48, 32);
	}

	/** Cold Sweat's states, kept on the entity between frames (a part's pose per name). */
	@SuppressWarnings("unchecked")
	private void loadStates(Chameleon entity) {
		Object saved = entity.animStates.get(this.tongueOnly ? "tongue" : "body");
		Map<String, PartPose> poses = saved instanceof Map<?, ?> map ? (Map<String, PartPose>) map : this.defaultPoses;
		poses.forEach((name, pose) -> {
			ModelPart part = this.modelParts.get(name);
			if (part != null) {
				part.loadPose(pose);
			}
		});
	}

	private void saveStates(Chameleon entity) {
		Map<String, PartPose> poses = new HashMap<>();
		this.modelParts.forEach((name, part) -> poses.put(name, part.storePose()));
		entity.animStates.put(this.tongueOnly ? "tongue" : "body", poses);
	}

	private void resetToDefaults() {
		this.defaultPoses.forEach((name, pose) -> this.modelParts.get(name).loadPose(pose));
	}

	/** Runs its animations (once a frame) and keeps the resulting poses in the render state. */
	public void computeAnimation(Chameleon entity, ChameleonRenderer.State state) {
		float headPitch = state.xRot;
		float netHeadYaw = state.yRot;
		this.loadStates(entity);

		float tickDelta = Math.min(1.0F, Minecraft.getInstance().getDeltaTracker().getRealtimeDeltaTicks());
		float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
		ModelPart rightEye = this.modelParts.get("RightEye");
		ModelPart leftEye = this.modelParts.get("LeftEye");

		// the head turns smoothly to its look, with some slack when it's sitting still (the eyes make up the rest)
		float desiredXHead = Mth.DEG_TO_RAD * headPitch;
		boolean hasLookTarget = entity.isWalking() || entity.getEatTimer() > 0;
		if (Float.isNaN(entity.xRotHead)) {
			entity.xRotHead = 0;
		}
		entity.xRotHead += ((hasLookTarget ? desiredXHead : Mth.clamp(entity.xRotHead, desiredXHead - 0.4F, desiredXHead + 0.4F)) - entity.xRotHead) * tickDelta;
		float desiredYHead = Mth.DEG_TO_RAD * netHeadYaw;
		if (Float.isNaN(entity.yRotHead)) {
			entity.yRotHead = 0;
		}
		entity.yRotHead += ((hasLookTarget ? desiredYHead : Mth.clamp(entity.yRotHead, desiredYHead - 0.6F, desiredYHead + 0.6F)) - entity.yRotHead) * tickDelta;

		if (this.head.yRot < desiredYHead) {
			entity.yRotRightEye += (-Mth.clamp(desiredYHead - this.head.yRot, -0.5F, 0.5F) - entity.yRotRightEye) * tickDelta;
			entity.xRotRightEye += (-Mth.clamp(desiredXHead - this.head.xRot, -0.5F, 0.5F) - entity.xRotRightEye) * tickDelta;
		} else {
			entity.yRotRightEye += (0 - entity.yRotRightEye) * tickDelta;
			entity.xRotRightEye += (0 - entity.xRotRightEye) * tickDelta;
		}
		if (this.head.yRot > desiredYHead) {
			entity.yRotLeftEye += (Mth.clamp(this.head.yRot - desiredYHead, -0.5F, 0.5F) - entity.yRotLeftEye) * tickDelta;
			entity.xRotLeftEye += (Mth.clamp(desiredXHead - this.head.xRot, -0.5F, 0.5F) - entity.xRotLeftEye) * tickDelta;
		} else {
			entity.yRotLeftEye += (-entity.yRotLeftEye) * tickDelta;
			entity.xRotLeftEye += (-entity.xRotLeftEye) * tickDelta;
		}
		this.head.xRot = entity.xRotHead;
		this.head.yRot = entity.yRotHead;
		rightEye.yRot = entity.yRotRightEye;
		rightEye.zRot = entity.xRotRightEye;
		leftEye.yRot = entity.yRotLeftEye;
		leftEye.zRot = entity.xRotLeftEye;
		this.saveStates(entity);

		float frameTime = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaTicks() / 20.0F;
		float animTime = entity.animTime;
		Map<String, ModelPart> animated = new HashMap<>(this.modelParts);
		animated.remove("Head");
		animated.remove("LeftEye");
		animated.remove("RightEye");
		ModelPart tail = animated.remove("Tail");
		ModelPart tail2 = animated.remove("Tail2");
		ModelPart tail3 = animated.remove("Tail3");

		if (entity.isPassenger() && entity.getVehicle() instanceof Player player) {
			// riding a player's head
			float playerYaw = Mth.lerp(partialTick, player.yHeadRotO, player.yHeadRot);
			animTime += frameTime;
			ChameleonAnimation.RIDE.animateAll(animated, animTime, false);
			if (!entity.isTracking()) {
				ChameleonAnimation.RIDE.animate("Tail", tail, 0, false);
				ChameleonAnimation.RIDE.animate("Tail2", tail2, 0, false);
				ChameleonAnimation.RIDE.animate("Tail3", tail3, 0, false);
			}
			if (entity.isBaby()) {
				this.body.y -= 1;
			}
			this.body.y -= (player.getBbHeight() / 2) * 16 - 26;
			this.head.y -= (player.getBbHeight() / 2) * 16 - 11;
			this.head.z += 1.5F;
			this.body.yRot = Mth.DEG_TO_RAD * playerYaw - Mth.DEG_TO_RAD * Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot);
			this.head.yRot = Mth.DEG_TO_RAD * (entity.getViewYRot(partialTick) - player.getViewYRot(partialTick)) + 0.2F;
			this.head.xRot = Mth.clamp(Mth.DEG_TO_RAD * (entity.getViewXRot(partialTick) - player.getViewXRot(partialTick)) + 0.2F, -1F, 1F);
		} else if (entity.isWalking()) {
			Vec3 move = entity.getDeltaMovement();
			float walkSpeed = Math.min(0.15F, (float) Math.sqrt(move.x * move.x + move.z * move.z));
			animTime += frameTime * walkSpeed * (entity.isBaby() ? 50 : 30);
			ChameleonAnimation.WALK.animateAll(animated, animTime, true);
			if (!entity.isTracking()) {
				ChameleonAnimation.WALK.animate("Tail", tail, animTime, true);
				ChameleonAnimation.WALK.animate("Tail2", tail2, animTime, true);
				ChameleonAnimation.WALK.animate("Tail3", tail3, animTime, true);
			}
		} else {
			animTime += frameTime;
			ChameleonAnimation.IDLE.animateAll(animated, animTime, true);
			if (!entity.isTracking()) {
				ChameleonAnimation.WALK.animate("Tail", tail, 0, true);
				ChameleonAnimation.WALK.animate("Tail2", tail2, 0, true);
				ChameleonAnimation.WALK.animate("Tail3", tail3, 0, true);
			}
		}

		// its tail points the way to the land it was asked to find
		if (entity.isTracking()) {
			BlockPos to = entity.getTrackingPos();
			Vec3 at = entity.getPosition(partialTick);
			float playerRotX = 0;
			float rotY;
			if (entity.getVehicle() instanceof Player player) {
				playerRotX = player.getViewXRot(partialTick);
				rotY = Mth.lerp(partialTick, player.yHeadRotO, player.yHeadRot);
			} else {
				rotY = Mth.lerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
			}
			float angle = (float) Math.atan2(to.getZ() - at.z, to.getX() - at.x) - Mth.DEG_TO_RAD * Mth.wrapDegrees(rotY);
			float desiredTailRot = angle + Mth.HALF_PI;
			tail2.yRot = Mth.sin(desiredTailRot) / 1.3F;
			tail.yRot = tail2.yRot;
			tail3.yRot = tail2.yRot;
			tail2.xRot = Math.max(0, Mth.sin(desiredTailRot - Mth.HALF_PI) + 0.2F);
			tail3.xRot = tail2.xRot / 1.5F;
			tail.xRot = tail3.xRot - Mth.DEG_TO_RAD * playerRotX / 1.25F + 0.1F;
		}

		// the tongue, over the rest
		if (entity.getEatTimer() > 0) {
			state.tongueVisible = true;
			ChameleonAnimation.EAT.animateAll(this.modelParts,
				ChameleonAnimation.blend(0.5F, 0F, entity.getEatTimer() - tickDelta, 0, entity.getEatAnimLength()), true);
		} else {
			state.tongueVisible = false;
		}

		if (!Minecraft.getInstance().isPaused()) {
			float playerXHead = 0;
			if (entity.getVehicle() instanceof Player player) {
				playerXHead = Mth.DEG_TO_RAD * player.getViewXRot(partialTick);
			}
			Vec3 velocity = playerXHead != 0 ? entity.getVehicle().getDeltaMovement() : entity.getDeltaMovement();
			// side to side (still when it points the way)
			if (!entity.isTracking()) {
				float speed = (float) Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
				float tailSpeed = Math.min(0.1F, speed / 2) + 0.01F;
				entity.tailPhase += Mth.TWO_PI * tickDelta * tailSpeed;
				float straight = 3 + speed * 100;
				float tailRotation = 1 + Math.abs(tail.xRot - 0.2F);
				tail.yRot = Mth.sin(entity.tailPhase) / straight / tailRotation;
				tail2.yRot = Mth.sin(entity.tailPhase - 1) / straight / tailRotation;
				tail3.yRot = Mth.sin(entity.tailPhase - 2) / straight / tailRotation;
			}
			// up and down with how fast you (or it) rise and fall
			if (Float.isNaN(entity.xRotTail)) {
				entity.xRotTail = 0;
			}
			float tailRot = entity.xRotTail += (Mth.clamp((float) velocity.y, -0.5F, 0.5F) - entity.xRotTail) * frameTime * 8;
			tailRot *= Mth.clamp(Math.abs(tail.xRot + tail2.xRot + tail3.xRot + playerXHead) - 2.3F, -1F, 1F);
			tail.xRot += tailRot;
			tail2.xRot += tailRot;
			tail3.xRot += tailRot;
			entity.animTime = animTime;
		}

		state.partPoses.clear();
		this.modelParts.forEach((name, part) -> state.partPoses.put(name, part.storePose()));
		this.resetToDefaults();
	}

	@Override
	public void setupAnim(ChameleonRenderer.State state) {
		super.setupAnim(state);
		state.partPoses.forEach((name, pose) -> {
			ModelPart part = this.modelParts.get(name);
			if (part != null) {
				part.loadPose(pose);
			}
		});
		ModelPart tongue1 = this.modelParts.get("Tongue1");
		if (this.tongueOnly) {
			this.modelParts.forEach((name, part) -> part.skipDraw = !TONGUE_PARTS.contains(name));
			tongue1.visible = state.tongueVisible;
			tongue1.xRot = this.modelParts.get("Jaw").xRot / 2;
			tongue1.yRot = 0;
		} else {
			tongue1.visible = false;
		}
	}
}
