package com.jaymospowers.client.power.web.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.FirstPersonTrim;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Runtime Blockbench (.bbmodel) parser and 26.3 renderer for symbiote models (ported from Symbiotes Unleashed,
 * by Sev Champion / AiroSheanX64, with author permission). Supports both Blockbench v4 inline outliner groups and
 * v5 UUID-referenced {@code groups[]} trees, keyframe animations (position, rotation, scale), full-body animated
 * playback, player-{@link ModelPart}-attached suit overlays, and single-arm first-person rendering.
 */
public final class SymbioteBbModel {
	private static final Map<Identifier, Optional<SymbioteBbModel>> CACHE = new ConcurrentHashMap<>();
	private static final float HEAD_PITCH_LIMIT = 65.0F;
	private static final float HEAD_YAW_LIMIT = 75.0F;
	/** A wearer's arm runs 3 pixels out from its joint and 1 in, so its middle is this far out. */
	private static final float ARM_MIDDLE = 1.0F;
	/** The top of a wearer's body, which it hangs from (Blockbench pixels up from the ground). */
	private static final float BODY_TOP = 24.0F;
	/** Legs are set this much higher than the wearer's (pixels), or the tops of both would show in one plane on a stride. */
	private static final float LEG_LIFT = 0.1F;
	/** A jointed body's legs are longer than a wearer's, so they swing less for the same stride. */
	private static final float LEG_SWING = 0.75F;
	/** ...and less again on four legs, which reach out sideways from the hips. */
	private static final float FOUR_LEG_SWING = 0.35F;
	/** How much of a leg's swing back its knee bends by. */
	private static final float KNEE_BEND = 0.6F;
	/** How much of an arm's reach forward its elbow bends by, and the most it bends (radians). */
	private static final float ELBOW_BEND = 0.5F, ELBOW_MOST = 0.35F;
	/** In your own view a body is drawn up to this height (pixels up from its feet), level with {@link FirstPersonTrim}'s cut. */
	private static final float OWN_VIEW_TOP = BODY_TOP - FirstPersonTrim.BODY_CUT;
	/** ...but a forearm is drawn whole, up to this far past its elbow. */
	private static final float ELBOW_TOP = 1.0F;
	private static final float UNCUT = Float.POSITIVE_INFINITY;

	/**
	 * What is left out of a body as it's drawn: its head; its {@code chest}, shoulders and back tendrils, which would be all
	 * round your eyes in first person; its {@code arms}, when your hands are drawn another way.
	 */
	public record Without(boolean head, boolean chest, boolean arms) {
		static final Without NOTHING = new Without(false, false, false);
		static final Without HEAD = new Without(true, false, false);

		private static Without head(boolean head) {
			return head ? HEAD : NOTHING;
		}

		private float top() {
			return this.chest ? OWN_VIEW_TOP : UNCUT;
		}

		/** Whether this bone, and all that hangs on it, isn't drawn. */
		private boolean leavesOut(Bone bone) {
			return this.head && isHeadBone(bone.name) || this.chest && key(bone.name).startsWith("tendril")
				|| this.arms && isArmBone(bone.name);
		}

		/** How high what hangs on this bone is drawn, {@code top} being how high it is for the bone it hangs on. */
		private float top(Bone bone, float top) {
			if (top == UNCUT) {
				return top;
			}
			return isHeadBone(bone.name) ? UNCUT : isForearmBone(bone.name) ? bone.origin[1] + ELBOW_TOP : top;
		}
	}

	final float texWidth;
	final float texHeight;
	final Map<String, Bone> bones;
	final Map<String, ElementCube> elements;
	final List<Node> roots;
	final Map<String, Animation> animations;
	final @Nullable TorsoBox torsoBox;
	/** Where the middle of each limb bone's main box is, side to side (by bone, as they're first drawn). */
	private final Map<String, Float> limbMiddles = new HashMap<>();
	/** How far the model's lowest box hangs above its own ground (pixels), and whether it goes on four legs. */
	private final float footGap;
	private final boolean fourLegged;

	private SymbioteBbModel(float texWidth, float texHeight, Map<String, Bone> bones, Map<String, ElementCube> elements,
		List<Node> roots, Map<String, Animation> animations, @Nullable TorsoBox torsoBox) {
		this.texWidth = Math.max(1.0F, texWidth);
		this.texHeight = Math.max(1.0F, texHeight);
		this.bones = bones;
		this.elements = elements;
		this.roots = roots;
		this.animations = animations;
		this.torsoBox = torsoBox;
		float low = Float.POSITIVE_INFINITY;
		for (ElementCube cube : elements.values()) {
			if (cube.visible) {
				low = Math.min(low, Math.min(cube.from[1], cube.to[1]));
			}
		}
		this.footGap = low == Float.POSITIVE_INFINITY ? 0.0F : Math.max(0.0F, low);
		this.fourLegged = bones.values().stream().anyMatch(b -> key(b.name).equals("legl2"));
	}

	/** Clears parsed models (e.g. on resource reload). */
	public static void clearCache() {
		CACHE.clear();
	}

	/** Loads and caches a parsed {@code .bbmodel} from the client resource manager, or null if absent/invalid. */
	public static @Nullable SymbioteBbModel load(Identifier id) {
		return CACHE.computeIfAbsent(id, SymbioteBbModel::read).orElse(null);
	}

	private static Optional<SymbioteBbModel> read(Identifier id) {
		try {
			Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(id);
			if (res.isEmpty()) {
				JaymosPowers.LOGGER.warn("Missing symbiote .bbmodel resource: {}", id);
				return Optional.empty();
			}
			try (InputStreamReader reader = new InputStreamReader(res.get().open(), StandardCharsets.UTF_8)) {
				JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
				return Optional.of(parse(root));
			}
		} catch (Exception e) {
			JaymosPowers.LOGGER.error("Failed to parse symbiote .bbmodel {}", id, e);
			return Optional.empty();
		}
	}

	/** Picks the first animation present in this model from the candidate names (case-insensitive fallback). */
	public @Nullable Animation findAnimation(String... names) {
		for (String name : names) {
			Animation direct = this.animations.get(name);
			if (direct != null) {
				return direct;
			}
		}
		for (String name : names) {
			String lower = name.toLowerCase(Locale.ROOT);
			for (Map.Entry<String, Animation> entry : this.animations.entrySet()) {
				if (entry.getKey().toLowerCase(Locale.ROOT).equals(lower)) {
					return entry.getValue();
				}
			}
		}
		return null;
	}

	/**
	 * Submits a full-body animated Blockbench symbiote model into Minecraft 26.3's {@link OrderedSubmitNodeCollector}.
	 * Places feet at {@code y = 1.5} blocks (player model bottom) and flips Y from Blockbench's Y-up space.
	 */
	public void submitAnimated(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int light,
		@Nullable Animation anim, double animSeconds, float headYawDeg, float headPitchDeg, float scale, boolean skipHead) {
		submitAnimated(poseStack, collector, renderType, light, anim, animSeconds, headYawDeg, headPitchDeg, scale, Without.head(skipHead));
	}

	/** The same, with more than the head left out. */
	public void submitAnimated(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int light,
		@Nullable Animation anim, double animSeconds, float headYawDeg, float headPitchDeg, float scale, Without without) {
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			local.translate(0.0D, 1.5D, 0.0D);
			local.scale(scale / 16.0F, -scale / 16.0F, scale / 16.0F);
			for (Node node : this.roots) {
				renderAnimatedNode(node, local, buffer, light, anim, animSeconds, headYawDeg, headPitchDeg, without, without.top(), null);
			}
		});
	}

	/**
	 * Submits a full body that has no animations of its own: it stands on its own joints, in its own proportions, and
	 * its arms, legs, elbows and knees turn as the wearer's limbs do. (The wearer's pose is read now, not when it's
	 * drawn: by then the same player model may have been posed for somebody else.)
	 */
	public void submitJointed(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int light,
		PlayerModel wearer, float headYawDeg, float headPitchDeg, float scale, boolean skipHead) {
		submitJointed(poseStack, collector, renderType, light, wearer, headYawDeg, headPitchDeg, scale, Without.head(skipHead));
	}

	/** The same, with more than the head left out. */
	public void submitJointed(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int light,
		PlayerModel wearer, float headYawDeg, float headPitchDeg, float scale, Without without) {
		Limbs limbs = new Limbs(turn(wearer.rightArm), turn(wearer.leftArm), turn(wearer.rightLeg), turn(wearer.leftLeg),
			this.fourLegged ? FOUR_LEG_SWING : LEG_SWING);
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			local.translate(0.0D, 1.5D + jointedDrop(scale), 0.0D);
			local.scale(scale / 16.0F, -scale / 16.0F, scale / 16.0F);
			for (Node node : this.roots) {
				renderAnimatedNode(node, local, buffer, light, null, 0.0D, headYawDeg, headPitchDeg, without, without.top(), limbs);
			}
		});
	}

	/** How far down a jointed body is set (blocks), so its feet are on the ground. */
	public float jointedDrop(float scale) {
		return this.footGap * scale / 16.0F;
	}

	private static float[] turn(ModelPart part) {
		return new float[] {part.xRot, part.yRot, part.zRot};
	}

	/**
	 * Submits a player-limb-attached overlay model (7-bone or articulated player-scale suits): each recognized bone
	 * follows the matching {@link PlayerModel} part so all custom player poses drive the symbiote suit directly.
	 */
	public void submitAttached(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int light,
		PlayerModel parent, float scale, boolean skipHead) {
		submitAttached(poseStack, collector, renderType, light, parent, scale, Without.head(skipHead));
	}

	/** The same, with more than the head left out. */
	public void submitAttached(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int light,
		PlayerModel parent, float scale, Without without) {
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			for (Node node : this.roots) {
				renderAttachedNode(node, local, buffer, light, parent, scale, without);
			}
		});
	}

	/**
	 * Submits only the right or left arm subtree of this model onto the first-person arm pose (ported from
	 * {@code UniversalLivingArmorFirstPersonArms}).
	 */
	public void submitFirstPersonArm(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType, int light,
		boolean rightArm, float scale) {
		// (the model's own right is the wearer's left: see matchPlayerPart)
		BoneNode target = findArmBone(this.roots, !rightArm);
		if (target == null) {
			return;
		}
		Bone bone = this.bones.get(target.uuid);
		if (bone == null) {
			return;
		}
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			local.scale(scale / 16.0F, -scale / 16.0F, scale / 16.0F);
			// Align the sleeve onto the Minecraft arm
			local.translate(-limbAnchorX(target, rightArm ? -ARM_MIDDLE : ARM_MIDDLE), -bone.origin[1], -bone.origin[2]);
			for (Node child : target.children) {
				renderSubtree(child, local, buffer, light);
			}
		});
	}

	/**
	 * Submits this Blockbench model directly in world Y-up space (used for BlockEntity lab containment props).
	 */
	public void submitWorldSpace(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType,
		int light, @Nullable Animation anim, double animSeconds, float scale) {
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			local.scale(scale / 16.0F, scale / 16.0F, scale / 16.0F);
			for (Node node : this.roots) {
				renderAnimatedNode(node, local, buffer, light, anim, animSeconds, 0.0F, 0.0F, Without.NOTHING, UNCUT, null);
			}
		});
	}

	/**
	 * Submits this Blockbench model in local Y-down entity/arm space without the 1.5-block player-feet translation
	 * (used for symbiote weapons and modular body attachments).
	 */
	public void submitLocal(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType,
		int light, @Nullable Animation anim, double animSeconds, float scale) {
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			local.scale(scale / 16.0F, -scale / 16.0F, scale / 16.0F);
			for (Node node : this.roots) {
				renderAnimatedNode(node, local, buffer, light, anim, animSeconds, 0.0F, 0.0F, Without.NOTHING, UNCUT, null);
			}
		});
	}

	/**
	 * Submits the host's costume emblem across the front chest and back of this animated Blockbench model's torso bone,
	 * following its live animation transform so it never drifts or clips.
	 */
	public void submitAnimatedEmblem(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType,
		int light, @Nullable Animation anim, double animSeconds, float scale) {
		if (this.torsoBox == null) {
			return;
		}
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			local.translate(0.0D, 1.5D, 0.0D);
			local.scale(scale / 16.0F, -scale / 16.0F, scale / 16.0F);
			for (Node node : this.roots) {
				if (renderAnimatedEmblemNode(node, local, buffer, light, anim, animSeconds)) {
					break;
				}
			}
		});
	}

	/**
	 * Submits the host's costume emblem across the front chest and back of a player-limb-attached overlay model's torso.
	 */
	public void submitAttachedEmblem(PoseStack poseStack, OrderedSubmitNodeCollector collector, RenderType renderType,
		int light, PlayerModel parent, float scale) {
		if (this.torsoBox == null || !parent.body.visible) {
			return;
		}
		Bone bodyBone = this.bones.get(this.torsoBox.bodyBoneUuid);
		if (bodyBone == null) {
			return;
		}
		collector.submitCustomGeometry(poseStack, renderType, (pose, buffer) -> {
			PoseStack local = fromPose(pose);
			parent.body.translateAndRotate(local);
			local.scale(scale / 16.0F, -scale / 16.0F, scale / 16.0F);
			local.translate(-bodyBone.origin[0], -BODY_TOP, -bodyBone.origin[2]);
			emitTorsoEmblemQuads(local.last(), buffer, light, this.torsoBox);
		});
	}

	private boolean renderAnimatedEmblemNode(Node node, PoseStack stack, VertexConsumer buffer, int light,
		@Nullable Animation anim, double time) {
		if (!(node instanceof BoneNode bn)) {
			return false;
		}
		Bone bone = this.bones.get(bn.uuid);
		if (bone == null || !bone.visible) {
			return false;
		}
		Transform tr = anim != null ? anim.sample(bone.uuid, bone.name, time) : Transform.IDENTITY;
		float rx = bone.rotation[0] + tr.rotation[0];
		float ry = bone.rotation[1] + tr.rotation[1];
		float rz = bone.rotation[2] + tr.rotation[2];
		stack.pushPose();
		if (tr.position[0] != 0.0F || tr.position[1] != 0.0F || tr.position[2] != 0.0F) {
			stack.translate(tr.position[0], tr.position[1], tr.position[2]);
		}
		stack.translate(bone.origin[0], bone.origin[1], bone.origin[2]);
		if (rz != 0.0F) {
			stack.rotateDegrees(Axis.ZP, rz);
		}
		if (ry != 0.0F) {
			stack.rotateDegrees(Axis.YP, ry);
		}
		if (rx != 0.0F) {
			stack.rotateDegrees(Axis.XP, rx);
		}
		if (tr.scale[0] != 1.0F || tr.scale[1] != 1.0F || tr.scale[2] != 1.0F) {
			stack.scale(tr.scale[0], tr.scale[1], tr.scale[2]);
		}
		stack.translate(-bone.origin[0], -bone.origin[1], -bone.origin[2]);
		if (this.torsoBox != null && bn.uuid.equals(this.torsoBox.bodyBoneUuid)) {
			emitTorsoEmblemQuads(stack.last(), buffer, light, this.torsoBox);
			stack.popPose();
			return true;
		}
		for (Node child : bn.children) {
			if (renderAnimatedEmblemNode(child, stack, buffer, light, anim, time)) {
				stack.popPose();
				return true;
			}
		}
		stack.popPose();
		return false;
	}

	private static void emitTorsoEmblemQuads(PoseStack.Pose pose, VertexConsumer buffer, int light, TorsoBox box) {
		float cx = (box.x0 + box.x1) * 0.5F;
		float torsoW = Math.max(4.0F, box.x1 - box.x0);
		float torsoH = Math.max(6.0F, box.y1 - box.y0);
		float size = Math.min(torsoW * 0.86F, torsoH * 0.72F);
		float half = size * 0.5F;
		// Place centred high on the chest (upper-to-mid torso, matching SymbioteEmblem's pecs/abs placement)
		float topY = box.y1 - Math.max(0.6F, torsoH * 0.08F);
		float botY = topY - size;
		float lx = cx - half;
		float rx = cx + half;
		float zFront = box.zFront - 0.16F;
		float zBack = box.zBack + 0.16F;

		// Front chest quad (in Blockbench Y-up space: topY has v=0, botY has v=1; x goes left-to-right facing -Z)
		emblemVert(buffer, pose, rx, topY, zFront, 0.0F, 0.0F, 0.0F, 0.0F, -1.0F, light);
		emblemVert(buffer, pose, lx, topY, zFront, 1.0F, 0.0F, 0.0F, 0.0F, -1.0F, light);
		emblemVert(buffer, pose, lx, botY, zFront, 1.0F, 1.0F, 0.0F, 0.0F, -1.0F, light);
		emblemVert(buffer, pose, rx, botY, zFront, 0.0F, 1.0F, 0.0F, 0.0F, -1.0F, light);

		// Back quad (reads left-to-right when viewed from behind +Z)
		emblemVert(buffer, pose, lx, topY, zBack, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, light);
		emblemVert(buffer, pose, rx, topY, zBack, 1.0F, 0.0F, 0.0F, 0.0F, 1.0F, light);
		emblemVert(buffer, pose, rx, botY, zBack, 1.0F, 1.0F, 0.0F, 0.0F, 1.0F, light);
		emblemVert(buffer, pose, lx, botY, zBack, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F, light);
	}

	private static void emblemVert(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z,
		float u, float v, float nx, float ny, float nz, int light) {
		buffer.addVertex(pose, x, y, z)
			.setColor(255, 255, 255, 255)
			.setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light)
			.setNormal(pose, nx, ny, nz);
	}

	private static PoseStack fromPose(PoseStack.Pose pose) {
		PoseStack local = new PoseStack();
		local.last().pose().set(pose.pose());
		local.last().normal().set(pose.normal());
		return local;
	}

	private void renderAnimatedNode(Node node, PoseStack stack, VertexConsumer buffer, int light,
		@Nullable Animation anim, double time, float headYawDeg, float headPitchDeg, Without without,
		float top, @Nullable Limbs limbs) {
		if (node instanceof ElementNode en) {
			ElementCube cube = this.elements.get(en.uuid);
			if (cube != null && cube.visible) {
				renderElement(cube, stack, buffer, light, top);
			}
			return;
		}
		if (!(node instanceof BoneNode bn)) {
			return;
		}
		Bone bone = this.bones.get(bn.uuid);
		if (bone == null || !bone.visible) {
			return;
		}
		if (without.leavesOut(bone)) {
			return;
		}
		Transform tr = anim != null ? anim.sample(bone.uuid, bone.name, time) : Transform.IDENTITY;
		float rx = bone.rotation[0] + tr.rotation[0];
		float ry = bone.rotation[1] + tr.rotation[1];
		float rz = bone.rotation[2] + tr.rotation[2];
		boolean lockingAnim = anim != null && ("Transform on".equalsIgnoreCase(anim.name) || "Transform off".equalsIgnoreCase(anim.name));
		if (!lockingAnim && isHeadBone(bone.name)) {
			rx -= Mth.clamp(headPitchDeg, -HEAD_PITCH_LIMIT, HEAD_PITCH_LIMIT);
			ry += Mth.clamp(headYawDeg, -HEAD_YAW_LIMIT, HEAD_YAW_LIMIT);
		}
		float[] limb = limbs == null ? null : limbs.turn(key(bone.name));
		if (limb != null) {
			// (Minecraft's turns, in a space whose Y runs the other way)
			rx -= limb[0] * Mth.RAD_TO_DEG;
			ry += limb[1] * Mth.RAD_TO_DEG;
			rz -= limb[2] * Mth.RAD_TO_DEG;
		}
		stack.pushPose();
		if (tr.position[0] != 0.0F || tr.position[1] != 0.0F || tr.position[2] != 0.0F) {
			stack.translate(tr.position[0], tr.position[1], tr.position[2]);
		}
		stack.translate(bone.origin[0], bone.origin[1], bone.origin[2]);
		if (rz != 0.0F) {
			stack.rotateDegrees(Axis.ZP, rz);
		}
		if (ry != 0.0F) {
			stack.rotateDegrees(Axis.YP, ry);
		}
		if (rx != 0.0F) {
			stack.rotateDegrees(Axis.XP, rx);
		}
		if (tr.scale[0] != 1.0F || tr.scale[1] != 1.0F || tr.scale[2] != 1.0F) {
			stack.scale(tr.scale[0], tr.scale[1], tr.scale[2]);
		}
		stack.translate(-bone.origin[0], -bone.origin[1], -bone.origin[2]);
		float below = without.top(bone, top);
		for (Node child : bn.children) {
			renderAnimatedNode(child, stack, buffer, light, anim, time, headYawDeg, headPitchDeg, without, below, limbs);
		}
		stack.popPose();
	}

	private void renderAttachedNode(Node node, PoseStack stack, VertexConsumer buffer, int light,
		PlayerModel parent, float scale, Without without) {
		if (!(node instanceof BoneNode bn)) {
			return;
		}
		Bone bone = this.bones.get(bn.uuid);
		if (bone == null || !bone.visible) {
			return;
		}
		if (without.leavesOut(bone)) {
			return;
		}
		ModelPart part = matchPlayerPart(parent, bone.name);
		if (part != null) {
			if (!part.visible) {
				return;
			}
			stack.pushPose();
			part.translateAndRotate(stack);
			stack.scale(scale / 16.0F, -scale / 16.0F, scale / 16.0F);
			boolean leg = part == parent.rightLeg || part == parent.leftLeg;
			float anchorX = part == parent.rightArm ? limbAnchorX(bn, -ARM_MIDDLE)
				: part == parent.leftArm ? limbAnchorX(bn, ARM_MIDDLE)
				: leg ? limbAnchorX(bn, 0.0F)
				: bone.origin[0];
			// (some bodies turn about a point a pixel lower, which hung them a pixel high: a bare line at the waist)
			float anchorY = part == parent.body ? BODY_TOP : leg ? bone.origin[1] - LEG_LIFT : bone.origin[1];
			stack.translate(-anchorX, -anchorY, -bone.origin[2]);
			float top = without.top(bone, without.top());
			for (Node child : bn.children) {
				renderSubtree(child, stack, buffer, light, without, top);
			}
			stack.popPose();
			return;
		}
		for (Node child : bn.children) {
			renderAttachedNode(child, stack, buffer, light, parent, scale, without);
		}
	}

	/**
	 * The spot on a limb (side to side, in the model's pixels) that goes on the wearer's joint, so the limb's main box
	 * lies on the wearer's limb, whose middle is {@code middle} out from the joint. The models' own pivots don't all
	 * sit where Minecraft's joints do, and a sleeve hung by its pivot left a strip of bare arm down the side.
	 */
	private float limbAnchorX(BoneNode limb, float middle) {
		Float at = this.limbMiddles.get(limb.uuid);
		if (at == null) {
			float[] best = {0.0F, this.bones.get(limb.uuid).origin[0] + middle};
			biggestBox(limb, best);
			at = best[1];
			this.limbMiddles.put(limb.uuid, at);
		}
		return at - middle;
	}

	/** Finds the biggest upright box under this bone: {its volume, its middle side to side}. */
	private void biggestBox(BoneNode limb, float[] best) {
		for (Node child : limb.children) {
			if (child instanceof BoneNode bn) {
				biggestBox(bn, best);
				continue;
			}
			ElementCube cube = child instanceof ElementNode en ? this.elements.get(en.uuid) : null;
			if (cube == null || !cube.visible || cube.rotation[0] != 0.0F || cube.rotation[1] != 0.0F || cube.rotation[2] != 0.0F) {
				continue;
			}
			float volume = Math.abs((cube.to[0] - cube.from[0]) * (cube.to[1] - cube.from[1]) * (cube.to[2] - cube.from[2]));
			if (volume > best[0]) {
				best[0] = volume;
				best[1] = (cube.from[0] + cube.to[0]) * 0.5F;
			}
		}
	}

	private void renderSubtree(Node node, PoseStack stack, VertexConsumer buffer, int light) {
		renderSubtree(node, stack, buffer, light, Without.NOTHING, UNCUT);
	}

	private void renderSubtree(Node node, PoseStack stack, VertexConsumer buffer, int light, Without without, float top) {
		if (node instanceof ElementNode en) {
			ElementCube cube = this.elements.get(en.uuid);
			if (cube != null && cube.visible) {
				renderElement(cube, stack, buffer, light, top);
			}
			return;
		}
		if (!(node instanceof BoneNode bn)) {
			return;
		}
		Bone bone = this.bones.get(bn.uuid);
		if (bone == null || !bone.visible || without.leavesOut(bone)) {
			return;
		}
		stack.pushPose();
		stack.translate(bone.origin[0], bone.origin[1], bone.origin[2]);
		if (bone.rotation[2] != 0.0F) {
			stack.rotateDegrees(Axis.ZP, bone.rotation[2]);
		}
		if (bone.rotation[1] != 0.0F) {
			stack.rotateDegrees(Axis.YP, bone.rotation[1]);
		}
		if (bone.rotation[0] != 0.0F) {
			stack.rotateDegrees(Axis.XP, bone.rotation[0]);
		}
		stack.translate(-bone.origin[0], -bone.origin[1], -bone.origin[2]);
		float below = without.top(bone, top);
		for (Node child : bn.children) {
			renderSubtree(child, stack, buffer, light, without, below);
		}
		stack.popPose();
	}

	/** One box, with what's above {@code top} taken off (its sides' texture cropped with it, its top face closing the cut). */
	private void renderElement(ElementCube cube, PoseStack stack, VertexConsumer buffer, int light, float top) {
		float inf = cube.inflate;
		float x0 = Math.min(cube.from[0], cube.to[0]) - inf;
		float x1 = Math.max(cube.from[0], cube.to[0]) + inf;
		float y0 = Math.min(cube.from[1], cube.to[1]) - inf;
		float y1 = Math.max(cube.from[1], cube.to[1]) + inf;
		float z0 = Math.min(cube.from[2], cube.to[2]) - inf;
		float z1 = Math.max(cube.from[2], cube.to[2]) + inf;
		boolean rotated = cube.rotation[0] != 0.0F || cube.rotation[1] != 0.0F || cube.rotation[2] != 0.0F;
		float cut = 0.0F;
		if (y1 > top) {
			if (rotated || y0 >= top) {
				// (a turned box can't be cut level)
				return;
			}
			cut = (y1 - top) / (y1 - y0);
			y1 = top;
		}
		if (rotated) {
			stack.pushPose();
			stack.translate(cube.origin[0], cube.origin[1], cube.origin[2]);
			if (cube.rotation[2] != 0.0F) {
				stack.rotateDegrees(Axis.ZP, cube.rotation[2]);
			}
			if (cube.rotation[1] != 0.0F) {
				stack.rotateDegrees(Axis.YP, cube.rotation[1]);
			}
			if (cube.rotation[0] != 0.0F) {
				stack.rotateDegrees(Axis.XP, cube.rotation[0]);
			}
			stack.translate(-cube.origin[0], -cube.origin[1], -cube.origin[2]);
		}
		PoseStack.Pose pose = stack.last();
		emitFace(cube, "north", buffer, pose, light,
			new float[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}}, 0.0F, 0.0F, -1.0F, cut);
		emitFace(cube, "south", buffer, pose, light,
			new float[][] {{x1, y0, z1}, {x0, y0, z1}, {x0, y1, z1}, {x1, y1, z1}}, 0.0F, 0.0F, 1.0F, cut);
		emitFace(cube, "east", buffer, pose, light,
			new float[][] {{x1, y0, z0}, {x1, y0, z1}, {x1, y1, z1}, {x1, y1, z0}}, 1.0F, 0.0F, 0.0F, cut);
		emitFace(cube, "west", buffer, pose, light,
			new float[][] {{x0, y0, z1}, {x0, y0, z0}, {x0, y1, z0}, {x0, y1, z1}}, -1.0F, 0.0F, 0.0F, cut);
		emitFace(cube, "up", buffer, pose, light,
			new float[][] {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}}, 0.0F, 1.0F, 0.0F, 0.0F);
		emitFace(cube, "down", buffer, pose, light,
			new float[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}, 0.0F, -1.0F, 0.0F, 0.0F);
		if (rotated) {
			stack.popPose();
		}
	}

	private void emitFace(ElementCube cube, String faceName, VertexConsumer buffer, PoseStack.Pose pose, int light,
		float[][] verts, float nx, float ny, float nz, float cut) {
		Face face = cube.faces.get(faceName);
		if (face == null || face.uv == null) {
			return;
		}
		float u0 = face.uv[0] / this.texWidth;
		float v0 = face.uv[1] / this.texHeight;
		float u1 = face.uv[2] / this.texWidth;
		float v1 = face.uv[3] / this.texHeight;
		float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
		int rotSteps = ((face.rotation % 360) + 360) % 360 / 90;
		if (rotSteps != 0) {
			float[][] rotated = new float[4][2];
			for (int i = 0; i < 4; i++) {
				rotated[(i + rotSteps) & 3] = uv[i];
			}
			uv = rotated;
		}
		// Match Blockbench modded_entity texture orientation after Y-flip
		for (int i = 0; i < 4; i++) {
			uv[i][1] = (v0 + v1) - uv[i][1];
		}
		if ("east".equals(faceName) || "west".equals(faceName)) {
			for (int i = 0; i < 4; i++) {
				uv[i][0] = (u0 + u1) - uv[i][0];
			}
		}
		if (cut > 0.0F) {
			// a side cut short: its upper corners (the last two) slide down their edges, on the texture too
			for (int i = 2; i < 4; i++) {
				uv[i] = new float[] {Mth.lerp(cut, uv[i][0], uv[3 - i][0]), Mth.lerp(cut, uv[i][1], uv[3 - i][1])};
			}
		}
		for (int i = 0; i < 4; i++) {
			buffer.addVertex(pose, verts[i][0], verts[i][1], verts[i][2])
				.setColor(255, 255, 255, 255)
				.setUv(uv[i][0], uv[i][1])
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(pose, nx, ny, nz);
		}
	}

	private static boolean isHeadBone(String name) {
		return "head".equalsIgnoreCase(name);
	}

	/** An arm from the shoulder down (some bodies have a second pair, numbered). */
	private static boolean isArmBone(String name) {
		return switch (key(name).replaceAll("\\d+$", "")) {
			case "rightarm", "armr", "rarm", "leftarm", "arml", "larm" -> true;
			default -> false;
		};
	}

	/** An arm from the elbow down ("Elbow_r", "LowerRightArm", "right_forearm"). */
	private static boolean isForearmBone(String name) {
		String key = key(name);
		return key.startsWith("elbow") || key.endsWith("forearm") || key.startsWith("lower") && key.endsWith("arm");
	}

	/** A bone's name as it's matched: small letters, no spaces or underscores. */
	private static String key(String boneName) {
		return boneName.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
	}

	/**
	 * The wearer's part a bone hangs on. Blockbench's right is the other way round from Minecraft's and the models are
	 * drawn that way (see {@code submitAnimated}), so a model's right arm and leg go on the wearer's left: put on the
	 * right, they'd sit inside out, leaving the outside of the wearer's arm bare.
	 */
	private static @Nullable ModelPart matchPlayerPart(PlayerModel model, String boneName) {
		return switch (key(boneName)) {
			case "head" -> model.head;
			case "body", "torso", "chest" -> model.body;
			case "rightarm", "armr", "rarm" -> model.leftArm;
			case "leftarm", "arml", "larm" -> model.rightArm;
			case "rightleg", "rightleg2", "legr", "rleg" -> model.leftLeg;
			case "leftleg", "leftleg2", "legl", "lleg" -> model.rightLeg;
			default -> null;
		};
	}

	private @Nullable BoneNode findArmBone(List<Node> nodes, boolean rightArm) {
		for (Node n : nodes) {
			if (n instanceof BoneNode bn) {
				Bone bone = this.bones.get(bn.uuid);
				if (bone != null) {
					String key = bone.name.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
					boolean match = rightArm
						? key.equals("rightarm") || key.equals("armr") || key.equals("rarm")
						: key.equals("leftarm") || key.equals("arml") || key.equals("larm");
					if (match) {
						return bn;
					}
				}
				BoneNode nested = findArmBone(bn.children, rightArm);
				if (nested != null) {
					return nested;
				}
			}
		}
		return null;
	}

	// --- Blockbench JSON parsing ---

	private static SymbioteBbModel parse(JsonObject root) {
		float texW = 64.0F;
		float texH = 64.0F;
		if (root.has("resolution") && root.get("resolution").isJsonObject()) {
			JsonObject res = root.getAsJsonObject("resolution");
			texW = num(res, "width", 64.0F);
			texH = num(res, "height", 64.0F);
		}

		Map<String, ElementCube> elements = new HashMap<>();
		if (root.has("elements") && root.get("elements").isJsonArray()) {
			for (JsonElement je : root.getAsJsonArray("elements")) {
				if (!je.isJsonObject()) {
					continue;
				}
				JsonObject o = je.getAsJsonObject();
				String uuid = str(o, "uuid", "");
				if (uuid.isEmpty()) {
					continue;
				}
				boolean visible = !o.has("visibility") || o.get("visibility").getAsBoolean();
				float[] from = vec3(o, "from", 0.0F, 0.0F, 0.0F);
				float[] to = vec3(o, "to", 0.0F, 0.0F, 0.0F);
				float[] origin = vec3(o, "origin", 0.0F, 0.0F, 0.0F);
				float[] rotation = vec3(o, "rotation", 0.0F, 0.0F, 0.0F);
				float inflate = num(o, "inflate", 0.0F);
				Map<String, Face> faces = new HashMap<>();
				if (o.has("faces") && o.get("faces").isJsonObject()) {
					JsonObject fo = o.getAsJsonObject("faces");
					for (Map.Entry<String, JsonElement> fe : fo.entrySet()) {
						if (!fe.getValue().isJsonObject()) {
							continue;
						}
						JsonObject f = fe.getValue().getAsJsonObject();
						float[] uv = vec4(f, "uv");
						if (uv != null) {
							int rot = (int)num(f, "rotation", 0.0F);
							faces.put(fe.getKey(), new Face(uv, rot));
						}
					}
				}
				elements.put(uuid, new ElementCube(uuid, visible, from, to, origin, rotation, inflate, faces));
			}
		}

		// Blockbench v5 stores group definitions in top-level "groups" array, referenced by UUID in "outliner"
		Map<String, Bone> bones = new HashMap<>();
		if (root.has("groups") && root.get("groups").isJsonArray()) {
			for (JsonElement je : root.getAsJsonArray("groups")) {
				if (!je.isJsonObject()) {
					continue;
				}
				JsonObject g = je.getAsJsonObject();
				String uuid = str(g, "uuid", "");
				if (!uuid.isEmpty()) {
					bones.put(uuid, parseBone(g, uuid));
				}
			}
		}

		List<Node> roots = new ArrayList<>();
		if (root.has("outliner") && root.get("outliner").isJsonArray()) {
			for (JsonElement je : root.getAsJsonArray("outliner")) {
				Node node = parseNode(je, bones, elements);
				if (node != null) {
					roots.add(node);
				}
			}
		}

		Map<String, Animation> animations = new HashMap<>();
		if (root.has("animations") && root.get("animations").isJsonArray()) {
			for (JsonElement je : root.getAsJsonArray("animations")) {
				if (!je.isJsonObject()) {
					continue;
				}
				Animation anim = parseAnimation(je.getAsJsonObject());
				if (anim != null) {
					animations.put(anim.name, anim);
				}
			}
		}
		TorsoBox torso = findTorsoBox(roots, bones, elements);
		return new SymbioteBbModel(texW, texH, bones, elements, roots, animations, torso);
	}

	private static @Nullable TorsoBox findTorsoBox(List<Node> roots, Map<String, Bone> bones, Map<String, ElementCube> elements) {
		for (Node n : roots) {
			TorsoBox found = scanTorso(n, bones, elements);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private static @Nullable TorsoBox scanTorso(Node node, Map<String, Bone> bones, Map<String, ElementCube> elements) {
		if (!(node instanceof BoneNode bn)) {
			return null;
		}
		Bone bone = bones.get(bn.uuid);
		if (bone != null) {
			String key = bone.name.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
			if (key.equals("body") || key.equals("torso") || key.equals("chest")) {
				float[] bounds = {Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY,
					Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
				collectDirectTorsoBounds(bn.children, bones, elements, bounds);
				if (bounds[0] < bounds[1] && bounds[2] < bounds[3] && bounds[4] < bounds[5]) {
					return new TorsoBox(bn.uuid, bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]);
				}
			}
		}
		for (Node ch : bn.children) {
			TorsoBox nested = scanTorso(ch, bones, elements);
			if (nested != null) {
				return nested;
			}
		}
		return null;
	}

	private static void collectDirectTorsoBounds(List<Node> children, Map<String, Bone> bones, Map<String, ElementCube> elements, float[] b) {
		for (Node ch : children) {
			if (ch instanceof ElementNode en) {
				ElementCube c = elements.get(en.uuid);
				if (c == null || !c.visible) {
					continue;
				}
				float inf = c.inflate;
				float x0 = Math.min(c.from[0], c.to[0]) - inf;
				float x1 = Math.max(c.from[0], c.to[0]) + inf;
				float y0 = Math.min(c.from[1], c.to[1]) - inf;
				float y1 = Math.max(c.from[1], c.to[1]) + inf;
				float z0 = Math.min(c.from[2], c.to[2]) - inf;
				float z1 = Math.max(c.from[2], c.to[2]) + inf;
				// Ignore far-outlying decorative spikes/wings/capes when measuring the core chest box
				if (Math.abs((x0 + x1) * 0.5F) > 10.0F || (x1 - x0) > 20.0F || (z1 - z0) > 16.0F) {
					continue;
				}
				b[0] = Math.min(b[0], x0);
				b[1] = Math.max(b[1], x1);
				b[2] = Math.min(b[2], y0);
				b[3] = Math.max(b[3], y1);
				b[4] = Math.min(b[4], z0);
				b[5] = Math.max(b[5], z1);
			} else if (ch instanceof BoneNode sub) {
				Bone sb = bones.get(sub.uuid);
				if (sb != null) {
					String sk = sb.name.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
					if (sk.equals("upperbody") || sk.equals("chest") || sk.equals("torso")) {
						collectDirectTorsoBounds(sub.children, bones, elements, b);
					}
				}
			}
		}
	}

	private static Bone parseBone(JsonObject g, String uuid) {
		String name = str(g, "name", "");
		boolean visible = !g.has("visibility") || g.get("visibility").getAsBoolean();
		float[] origin = vec3(g, "origin", 0.0F, 0.0F, 0.0F);
		float[] rotation = vec3(g, "rotation", 0.0F, 0.0F, 0.0F);
		return new Bone(uuid, name, visible, origin, rotation);
	}

	private static @Nullable Node parseNode(JsonElement je, Map<String, Bone> bones, Map<String, ElementCube> elements) {
		if (je.isJsonPrimitive()) {
			String uuid = je.getAsString();
			if (elements.containsKey(uuid)) {
				return new ElementNode(uuid);
			}
			if (bones.containsKey(uuid)) {
				return new BoneNode(uuid, Collections.emptyList());
			}
			return null;
		}
		if (je.isJsonObject()) {
			JsonObject o = je.getAsJsonObject();
			String uuid = str(o, "uuid", "");
			if (uuid.isEmpty()) {
				return null;
			}
			// In Blockbench v4 the group metadata is inline on the outliner object; in v5 it lives in groups[]
			if (!bones.containsKey(uuid) || o.has("origin") || o.has("name")) {
				Bone existing = bones.get(uuid);
				if (existing == null) {
					bones.put(uuid, parseBone(o, uuid));
				}
			}
			List<Node> children = new ArrayList<>();
			if (o.has("children") && o.get("children").isJsonArray()) {
				for (JsonElement child : o.getAsJsonArray("children")) {
					Node parsed = parseNode(child, bones, elements);
					if (parsed != null) {
						children.add(parsed);
					}
				}
			}
			return new BoneNode(uuid, children);
		}
		return null;
	}

	private static @Nullable Animation parseAnimation(JsonObject o) {
		String name = str(o, "name", "");
		if (name.isEmpty()) {
			return null;
		}
		double length = Math.max(0.05D, num(o, "length", 1.0F));
		boolean loop = "loop".equalsIgnoreCase(str(o, "loop", "once"));
		Map<String, Channels> byUuid = new HashMap<>();
		Map<String, Channels> byName = new HashMap<>();
		if (o.has("animators") && o.get("animators").isJsonObject()) {
			for (Map.Entry<String, JsonElement> entry : o.getAsJsonObject("animators").entrySet()) {
				if (!entry.getValue().isJsonObject()) {
					continue;
				}
				JsonObject ao = entry.getValue().getAsJsonObject();
				String boneName = str(ao, "name", "");
				List<Key> pos = new ArrayList<>();
				List<Key> rot = new ArrayList<>();
				List<Key> scale = new ArrayList<>();
				if (ao.has("keyframes") && ao.get("keyframes").isJsonArray()) {
					for (JsonElement ke : ao.getAsJsonArray("keyframes")) {
						if (!ke.isJsonObject()) {
							continue;
						}
						JsonObject ko = ke.getAsJsonObject();
						String channel = str(ko, "channel", "");
						double time = num(ko, "time", 0.0F);
						float def = "scale".equals(channel) ? 1.0F : 0.0F;
						float[] vals = keyframeValues(ko, def);
						if (vals == null) {
							continue;
						}
						switch (channel) {
							case "position" -> pos.add(new Key(time, vals));
							case "rotation" -> rot.add(new Key(time, vals));
							case "scale" -> scale.add(new Key(time, vals));
							default -> {}
						}
					}
				}
				if (!pos.isEmpty() || !rot.isEmpty() || !scale.isEmpty()) {
					pos.sort(Comparator.comparingDouble(k -> k.time));
					rot.sort(Comparator.comparingDouble(k -> k.time));
					scale.sort(Comparator.comparingDouble(k -> k.time));
					Channels ch = new Channels(pos, rot, scale);
					byUuid.put(entry.getKey(), ch);
					if (!boneName.isEmpty()) {
						byName.put(boneName.toLowerCase(Locale.ROOT), ch);
					}
				}
			}
		}
		return new Animation(name, length, loop, byUuid, byName);
	}

	private static float @Nullable [] keyframeValues(JsonObject ko, float def) {
		if (!ko.has("data_points") || !ko.get("data_points").isJsonArray()) {
			return null;
		}
		JsonArray dp = ko.getAsJsonArray("data_points");
		if (dp.isEmpty() || !dp.get(0).isJsonObject()) {
			return null;
		}
		JsonObject p = dp.get(0).getAsJsonObject();
		return new float[] {num(p, "x", def), num(p, "y", def), num(p, "z", def)};
	}

	private static String str(JsonObject o, String key, String def) {
		if (!o.has(key) || o.get(key).isJsonNull()) {
			return def;
		}
		try {
			return o.get(key).getAsString();
		} catch (Exception e) {
			return def;
		}
	}

	private static float num(JsonObject o, String key, float def) {
		if (!o.has(key) || o.get(key).isJsonNull()) {
			return def;
		}
		return parseFloat(o.get(key), def);
	}

	private static float parseFloat(JsonElement e, float def) {
		if (e == null || e.isJsonNull()) {
			return def;
		}
		try {
			if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber()) {
				return e.getAsFloat();
			}
			String s = e.getAsString().trim();
			if (s.isEmpty()) {
				return def;
			}
			return Float.parseFloat(s);
		} catch (Exception ex) {
			return def;
		}
	}

	private static float[] vec3(JsonObject o, String key, float dx, float dy, float dz) {
		if (!o.has(key) || !o.get(key).isJsonArray()) {
			return new float[] {dx, dy, dz};
		}
		JsonArray a = o.getAsJsonArray(key);
		if (a.size() < 3) {
			return new float[] {dx, dy, dz};
		}
		return new float[] {parseFloat(a.get(0), dx), parseFloat(a.get(1), dy), parseFloat(a.get(2), dz)};
	}

	private static float @Nullable [] vec4(JsonObject o, String key) {
		if (!o.has(key) || !o.get(key).isJsonArray()) {
			return null;
		}
		JsonArray a = o.getAsJsonArray(key);
		if (a.size() < 4) {
			return null;
		}
		return new float[] {
			parseFloat(a.get(0), 0.0F), parseFloat(a.get(1), 0.0F),
			parseFloat(a.get(2), 0.0F), parseFloat(a.get(3), 0.0F)
		};
	}

	// --- Data structures ---

	sealed interface Node permits BoneNode, ElementNode {
	}

	record BoneNode(String uuid, List<Node> children) implements Node {
	}

	record ElementNode(String uuid) implements Node {
	}

	record Bone(String uuid, String name, boolean visible, float[] origin, float[] rotation) {
	}

	record TorsoBox(String bodyBoneUuid, float x0, float x1, float y0, float y1, float zFront, float zBack) {
	}

	/**
	 * A wearer's limbs as they're turned (radians, Minecraft's way up), for a body that stands on its own joints; the
	 * model's right is the wearer's left (see {@code matchPlayerPart}).
	 */
	record Limbs(float[] rightArm, float[] leftArm, float[] rightLeg, float[] leftLeg, float swing) {
		/** How far this joint turns, or null if it's none of theirs. */
		float @Nullable [] turn(String bone) {
			return switch (bone) {
				case "rightarm", "armr", "rarm" -> this.leftArm;
				case "leftarm", "arml", "larm" -> this.rightArm;
				case "elbowr" -> elbow(this.leftArm);
				case "elbowl" -> elbow(this.rightArm);
				// (on four legs the back ones, legl2 and legl3, step with the front one across from them)
				case "rightleg", "legr", "rleg", "legl2" -> leg(this.leftLeg);
				case "leftleg", "legl", "lleg", "legl3" -> leg(this.rightLeg);
				case "kneer" -> knee(this.leftLeg);
				case "kneel" -> knee(this.rightLeg);
				default -> null;
			};
		}

		private float[] leg(float[] leg) {
			return new float[] {leg[0] * this.swing, leg[1], leg[2]};
		}

		private float[] knee(float[] leg) {
			return new float[] {Math.max(0.0F, leg[0]) * this.swing * KNEE_BEND, 0.0F, 0.0F};
		}

		private static float[] elbow(float[] arm) {
			return new float[] {Mth.clamp(arm[0] * ELBOW_BEND, -ELBOW_MOST, 0.0F), 0.0F, 0.0F};
		}
	}

	record Face(float[] uv, int rotation) {
	}

	record ElementCube(String uuid, boolean visible, float[] from, float[] to, float[] origin, float[] rotation,
		float inflate, Map<String, Face> faces) {
	}

	record Key(double time, float[] values) {
	}

	record Channels(List<Key> position, List<Key> rotation, List<Key> scale) {
		Transform sample(double time) {
			return new Transform(
				eval(this.position, time, 0.0F),
				eval(this.rotation, time, 0.0F),
				eval(this.scale, time, 1.0F));
		}

		private static float[] eval(List<Key> keys, double time, float def) {
			if (keys.isEmpty()) {
				return new float[] {def, def, def};
			}
			if (keys.size() == 1 || time <= keys.get(0).time) {
				return keys.get(0).values;
			}
			Key last = keys.get(keys.size() - 1);
			if (time >= last.time) {
				return last.values;
			}
			for (int i = 0; i < keys.size() - 1; i++) {
				Key a = keys.get(i);
				Key b = keys.get(i + 1);
				if (time >= a.time && time <= b.time) {
					double span = b.time - a.time;
					float t = span <= 1.0E-6D ? 0.0F : (float)((time - a.time) / span);
					return new float[] {
						Mth.lerp(t, a.values[0], b.values[0]),
						Mth.lerp(t, a.values[1], b.values[1]),
						Mth.lerp(t, a.values[2], b.values[2])
					};
				}
			}
			return last.values;
		}
	}

	record Transform(float[] position, float[] rotation, float[] scale) {
		static final Transform IDENTITY = new Transform(
			new float[] {0.0F, 0.0F, 0.0F},
			new float[] {0.0F, 0.0F, 0.0F},
			new float[] {1.0F, 1.0F, 1.0F});
	}

	public static final class Animation {
		public final String name;
		public final double length;
		public final boolean loop;
		private final Map<String, Channels> byUuid;
		private final Map<String, Channels> byName;

		Animation(String name, double length, boolean loop, Map<String, Channels> byUuid, Map<String, Channels> byName) {
			this.name = name;
			this.length = length;
			this.loop = loop;
			this.byUuid = byUuid;
			this.byName = byName;
		}

		Transform sample(String uuid, String boneName, double time) {
			double t = this.loop ? (time % this.length + this.length) % this.length : Mth.clamp(time, 0.0D, this.length);
			Channels ch = this.byUuid.get(uuid);
			if (ch == null && !boneName.isEmpty()) {
				ch = this.byName.get(boneName.toLowerCase(Locale.ROOT));
			}
			return ch == null ? Transform.IDENTITY : ch.sample(t);
		}
	}
}
