package com.jaymospowers.client;

import com.jaymospowers.client.blood.BloodSettings;
import com.jaymospowers.core.Dismember;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Dege (2026-12-13): "the skeleton model should be scaled to humanoids and be within their model so it can be revealed
 * through the new chunks and gibs". Every humanoid body (players, villagers, MCA's people, illagers, the walking dead) has
 * a skeleton inside it: the skeleton mob's own bones and skin ({@link #TEXTURE}, so a resource pack's skeleton is used),
 * each bone fitted inside its part of that body's own model (a skull a pixel inside the head, a ribcage a pixel inside the
 * trunk, an arm or leg bone half the limb's thickness down its middle), so a tall, broad, slim or child's body has bones
 * to match.
 * <p>
 * The flesh hides it everywhere but where the body is opened:
 * <ul>
 * <li>a chunk taken out ({@link Gouges}): the pit runs past the bone, so the bone's face is the floor of the hole;</li>
 * <li>a fresh stump: the bone sticks out {@link #POKE} past the cut;</li>
 * <li>a severed limb or head lying on the ground ({@link Dismembered#ONLY}): its bone sticks out of the cut end (a head the
 * top of its spine), and a body that lost its head shows the spine's stub at the neck.</li>
 * </ul>
 * A healed (capped) stump draws no bone. A crushed skull ({@link SkullCrush}) draws its own bone, so the skull is
 * left out of a crushed head. Bodies with no flesh to hide bones in (skeletons, golems, Stoneborn, spirits, slimes) have
 * none, and nothing is drawn with blood off or streamer safe on. A body is only given its skeleton while it has one of these
 * openings; a whole body draws nothing extra.
 * <p>
 * Dege (2026-12-13), of vaporizing: "it should singe off the flesh where hit ... the area affected, is bare singed bone". A
 * person vaporized ({@code Vaporize#SINGED}, {@link #SINGED} on its render state, a corpse's from its look) has the flesh of
 * the parts it was hit on left undrawn ({@code Dismembered#singe}) and those parts' bones drawn bare and charred
 * ({@link #CHARRED}); the rest of the body stays as it was.
 */
public final class Bones {
	/** The skeleton mob's skin (64 x 32). */
	static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/entity/skeleton/skeleton.png");
	/** On a body's render state: the parts singed down to the bone (Dismember's part bits, and {@code Vaporize#SINGED_TRUNK}). */
	public static final RenderStateDataKey<Integer> SINGED = RenderStateDataKey.create(() -> "jaymospowers:singed_parts");
	/** Singed bone's colour over the skeleton's skin: charred brown-black. */
	static final int CHARRED = 0xFF5A4A3E;
	/** How far inside the flesh a bone sits (pixels), at most a quarter of the part's thickness. */
	static final float INSET = 1.0F, INSET_SHARE = 0.25F;
	/** An arm or leg bone's thickness: this share of the limb's, at least {@link #THIN}. */
	static final float LIMB_SHARE = 0.5F, THIN = 0.75F;
	/** How far a bone sticks out of a fresh cut (pixels). */
	static final float POKE = 1.5F;
	/** The spine's stub at the neck: this thick (pixels, at most half the trunk's depth), reaching this far into the trunk or head. */
	static final float NECK = 2.0F, NECK_IN = 2.0F;

	private static final Map<Model<?>, Rig> RIGS = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Map<Model<?>, Rig> CHARRED_RIGS = Collections.synchronizedMap(new WeakHashMap<>());
	private static final Map<Model<?>, Boolean> RIG_MODELS = Collections.synchronizedMap(new WeakHashMap<>());

	/** The parts a bone is in, by index: the trunk, the head, the arms and the legs. */
	static final int[] LIMBS = {0, Dismember.HEAD, Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG};
	static final int TRUNK = 0, HEAD = 1;

	private Bones() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> helper.register((RenderLayer) new Layer(renderer)));
	}

	/** True for the models that draw the bones (posed from their body's model, never hidden or holed themselves). */
	static boolean rig(Model<?> model) {
		return RIG_MODELS.containsKey(model);
	}

	/** Whether a body of {@code kind} has a skeleton of bone inside flesh. */
	static boolean fleshy(Dismembered.@Nullable CutKind kind) {
		return kind == Dismembered.CutKind.FLESH || kind == Dismembered.CutKind.ROTTEN || kind == Dismembered.CutKind.ENDER
			|| kind == Dismembered.CutKind.DARK || kind == Dismembered.CutKind.GOLD;
	}

	private static boolean hidden() {
		return BloodSettings.off() || BloodSettings.streamerSafe();
	}

	/** The parts of {@code state}'s body singed down to the bone, or 0 (none, or blood off: drawn whole). */
	static int singed(EntityRenderState state) {
		Integer singed = state.getData(SINGED);
		return singed == null || hidden() || state.getData(Dismembered.ONLY) != null ? 0 : singed;
	}

	/** The bit in {@link #SINGED} for bone {@code i}. */
	static int singedBit(int i) {
		return i == TRUNK ? com.jaymospowers.core.Vaporize.SINGED_TRUNK : LIMBS[i];
	}

	/** Whether {@code state}'s body is opened anywhere its bones would show (see the class notes). */
	static boolean opened(EntityRenderState state) {
		Integer only = state.getData(Dismembered.ONLY);
		if (only != null) {
			return (only & Dismember.CLEAVES) == 0 && fleshy(state.getData(Dismembered.SEVERED_CUT));
		}
		if (state.getData(Vaporized.PROGRESS) != null) {
			return false;
		}
		Gouges.Gouged gouged = state.getData(Gouges.KEY);
		Dismembered.CutState cuts = state.getData(Dismembered.CUTS);
		Dismembered.CutKind kind = gouged != null ? gouged.kind() : cuts != null ? cuts.kind() : null;
		if (!fleshy(kind)) {
			return false;
		}
		return gouged != null && !gouged.gouges().isEmpty() || cuts != null && (cuts.openStubs() != 0 || (cuts.openMissing() & Dismember.HEAD) != 0);
	}

	/** Draws the bones of {@code state}'s body, posed as {@code target} (the model it's really drawn with) is. */
	static void submit(Model<?> target, EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, int outline) {
		if (hidden() || RIG_MODELS.containsKey(target) || Gouges.rig(target)) {
			return;
		}
		if (singed(state) != 0) {
			Rig charred = CHARRED_RIGS.computeIfAbsent(target, parent -> Rig.build(parent, true));
			if (charred.model != null) {
				collector.order(2).submitModel(charred.model, state, poseStack, RenderTypes.entityCutout(TEXTURE), light, overlay, CHARRED, null,
					outline);
			}
		}
		if (!opened(state)) {
			return;
		}
		Rig rig = RIGS.computeIfAbsent(target, parent -> Rig.build(parent, false));
		if (rig.model == null) {
			return;
		}
		collector.order(2).submitModel(rig.model, state, poseStack, RenderTypes.entityCutout(TEXTURE), light, overlay, outline);
	}

	/** A player's severed part (drawn on its own player model, with no layers: {@code Dismembered#submitSeveredPlayer}). */
	static void submitSeveredPlayer(Dismembered.CutKind kind, Model<?> model, EntityRenderState avatar, PoseStack poseStack,
		SubmitNodeCollector collector, int light) {
		if (fleshy(kind)) {
			submit(model, avatar, poseStack, collector, light, OverlayTexture.NO_OVERLAY, avatar.outlineColor);
		}
	}

	/** Draws the bones over every living body (and every corpse drawn as one). */
	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		private final LivingEntityRenderer<?, S, M> renderer;

		Layer(LivingEntityRenderer<?, S, M> renderer) {
			super(renderer);
			this.renderer = renderer;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			if (state.isInvisible || hidden() || !opened(state) && singed(state) == 0) {
				return;
			}
			Model<?> target = Dismembered.McaRef.activeModel(this.renderer, state, this.getParentModel());
			Bones.submit(target, state, poseStack, collector, lightCoords, LivingEntityRenderer.getOverlayCoords(state, 0.0F), state.outlineColor);
		}
	}

	// ---- the skeleton -------------------------------------------------------------------------------------------------

	/** A bone face is clipped to the actual opening even if the skin and skeleton animate differently. */
	static final class BoneCube extends ModelPart.Cube {
		final List<Gouges.Hole> windows = new ArrayList<>(2);

		BoneCube(int u, int v, float width, float height, float depth, boolean mirror) {
			super(u, v, -width / 2, 0, -depth / 2, width, height, depth, 0, 0, 0, mirror, 64, 32, EnumSet.allOf(Direction.class));
		}

		@Override
		public void compile(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
			if (windows.isEmpty()) {
				super.compile(pose, buffer, light, overlay, color);
			} else {
				Gouges.masked(this, pose, buffer, light, overlay, color, windows, true);
			}
		}
	}

	static final class Bone {
		final ModelPart part;
		/** The bone's own length along y in its cube (12 for a limb or the ribcage, 8 for the skull). */
		final float unit;
		final float midX, midZ, minY, maxY;
		/** The box it's fitted in: its part's biggest box, top and bottom (pixels). */
		final float boxMinY, boxMaxY;
		/**
		 * Its width and depth as fitted. Andy (2026-12-13): "the skeleton within the mob here was clipping through the body".
		 * The rig's {@code resetPose} each draw loads every part's rest pose, scale included, so the fitted width and depth
		 * set on the bone when it was built were lost and every bone drew at the skeleton mob's own size: the ribcage as wide
		 * and deep as the trunk and the skull as big as the head, their faces on the flesh's own and showing through it.
		 * {@link #lay} puts them back each draw.
		 */
		final float xScale, zScale;
		final BoneCube cube;

		Bone(ModelPart part, float unit, float midX, float midZ, float minY, float maxY, float boxMinY, float boxMaxY) {
			this.part = part;
			this.cube = (BoneCube) Gouges.cubes(part).getFirst();
			this.xScale = part.xScale;
			this.zScale = part.zScale;
			this.unit = unit;
			this.midX = midX;
			this.midZ = midZ;
			this.minY = minY;
			this.maxY = maxY;
			this.boxMinY = boxMinY;
			this.boxMaxY = boxMaxY;
		}

		/** Convert the skin's opening to the inset bone's local pixels, retaining the original texture coordinates. */
		void expose(Gouges.Hole hole) {
			Vector3f scale = new Vector3f(xScale, (maxY - minY) / unit, zScale);
			Vector3f centre = new Vector3f(hole.centre()).sub(midX, minY, midZ).div(scale);
			float across = new Vector3f(hole.across()).div(scale).length();
			float down = new Vector3f(hole.down()).div(scale).length();
			cube.windows.add(new Gouges.Hole(centre, hole.normal(), hole.across(), hole.down(),
				hole.halfAcross() * across, hole.halfDown() * down, hole.depth()));
		}

		/** Lays the bone from {@code top} to {@code bottom} (pixels down its part), shown. */
		void lay(float top, float bottom) {
			this.part.setPos(this.midX, top, this.midZ);
			this.part.xScale = this.xScale;
			this.part.zScale = this.zScale;
			this.part.yScale = Math.max(bottom - top, 0.05F) / this.unit;
			this.part.visible = true;
		}
	}

	/** One step of a {@link Rig} being built: the model's part it copies, its name, the steps below it, and which bone it holds. */
	private static final class Node {
		final ModelPart source;
		final String name;
		final List<Node> children = new ArrayList<>();
		int boneFor = -1;

		Node(ModelPart source, String name) {
			this.source = source;
			this.name = name;
		}
	}

	/**
	 * A copy of a humanoid model's chain down to its trunk, head, arms and legs, each copied part holding its bone (and the
	 * trunk and head a stub of spine for the neck). Its pose is the model's own, copied each draw.
	 */
	static final class Rig {
		@Nullable Model<EntityRenderState> model;
		final Bone[] bones = new Bone[LIMBS.length];
		final Gouges.Target[] openings = new Gouges.Target[LIMBS.length];
		/** The parts a bone is in (the copies), by index. */
		final ModelPart[] copies = new ModelPart[LIMBS.length];
		/** The parts a bone is in (the model's own), by index. */
		final ModelPart[] mains = new ModelPart[LIMBS.length];
		/** The spine's stub sticking up out of a headless trunk, and down out of a severed head. */
		@Nullable Bone trunkNeck, headNeck;
		/** Draws only the bones of parts singed bare ({@link #SINGED}), charred; the other draws every other bone. */
		final boolean charred;

		Rig(boolean charred) {
			this.charred = charred;
		}

		static Rig build(Model<?> parent, boolean charred) {
			Rig rig = new Rig(charred);
			ModelPart root = parent.root();
			Gouges.Target[] targets = new Gouges.Target[LIMBS.length];
			for (int i = 0; i < LIMBS.length; i++) {
				targets[i] = Gouges.target(root, LIMBS[i]);
			}
			if (!humanoid(targets)) {
				return rig;
			}
			Map<ModelPart, Node> nodes = new IdentityHashMap<>();
			Node top = new Node(root, "root");
			nodes.put(root, top);
			for (int i = 0; i < LIMBS.length; i++) {
				if (targets[i] == null) {
					continue;
				}
				ModelPart main = targets[i].part();
				List<ModelPart> chain = new ArrayList<>();
				for (ModelPart candidate : root.getAllParts()) {
					if (candidate.getAllParts().contains(main)) {
						chain.add(candidate);
					}
				}
				chain.sort((p, q) -> Integer.compare(q.getAllParts().size(), p.getAllParts().size()));
				Node at = top;
				for (ModelPart step : chain) {
					if (step == root) {
						continue;
					}
					Node next = nodes.get(step);
					if (next == null) {
						next = new Node(step, "chain_" + at.children.size() + "_" + System.identityHashCode(step));
						nodes.put(step, next);
						at.children.add(next);
					}
					at = next;
				}
				// (two indices never share a part: a model whose head is its trunk has no skeleton, see #humanoid)
				at.boneFor = i;
				rig.mains[i] = main;
			}
			List<ModelPart> sources = new ArrayList<>(), copies = new ArrayList<>();
			ModelPart baked = bake(top, rig, targets, sources, copies);
			RigModel model = new RigModel(baked, parent, rig, sources.toArray(ModelPart[]::new), copies.toArray(ModelPart[]::new));
			rig.model = model;
			RIG_MODELS.put(model, Boolean.TRUE);
			return rig;
		}

		/**
		 * Whether the boxes found make a humanoid: a trunk standing upright (not a beast's, lying along its length), a head
		 * and two legs, each in a part of its own.
		 */
		private static boolean humanoid(Gouges.@Nullable Target[] targets) {
			Gouges.Target trunk = targets[TRUNK], head = targets[HEAD];
			if (trunk == null || head == null || targets[4] == null || targets[5] == null) {
				return false;
			}
			for (int i = 0; i < targets.length; i++) {
				for (int j = i + 1; j < targets.length; j++) {
					if (targets[i] != null && targets[j] != null && targets[i].part() == targets[j].part()) {
						return false;
					}
				}
			}
			PartPose rest = trunk.part().getInitialPose();
			ModelPart.Cube box = trunk.cube();
			return Math.abs(rest.xRot()) < 0.3F && Math.abs(rest.zRot()) < 0.3F && box.maxY - box.minY > box.maxZ - box.minZ;
		}

		private static ModelPart bake(Node node, Rig rig, Gouges.@Nullable Target[] targets, List<ModelPart> sources, List<ModelPart> copies) {
			Map<String, ModelPart> children = new HashMap<>();
			for (Node child : node.children) {
				children.put(child.name, bake(child, rig, targets, sources, copies));
			}
			if (node.boneFor >= 0) {
				int i = node.boneFor;
				Gouges.Target target = targets[i];
				Bone bone = fit(i, target.cube());
				rig.bones[i] = bone;
				rig.openings[i] = target;
				children.put("jaymospowers_bone", bone.part);
				ModelPart.Cube box = target.cube();
				float depth = box.maxZ - box.minZ;
				float neck = Math.max(Math.min(NECK, depth * 0.5F), THIN);
				if (i == TRUNK) {
					rig.trunkNeck = new Bone(limbBone(false, neck, neck), 12.0F, (box.minX + box.maxX) * 0.5F, (box.minZ + box.maxZ) * 0.5F,
						box.minY, box.minY, box.minY, box.maxY);
					children.put("jaymospowers_neck", rig.trunkNeck.part);
				} else if (i == HEAD) {
					rig.headNeck = new Bone(limbBone(false, neck, neck), 12.0F, (box.minX + box.maxX) * 0.5F, (box.minZ + box.maxZ) * 0.5F,
						box.maxY, box.maxY, box.minY, box.maxY);
					children.put("jaymospowers_neck", rig.headNeck.part);
				}
			}
			ModelPart part = new ModelPart(List.of(), children);
			part.setInitialPose(node.source.getInitialPose());
			part.resetPose();
			sources.add(node.source);
			copies.add(part);
			if (node.boneFor >= 0) {
				rig.copies[node.boneFor] = part;
			}
			return part;
		}

		/**
		 * The bone for part {@code i}, fitted in {@code box}: the skull and the ribcage {@link #INSET} inside it every way,
		 * an arm or leg bone {@link #LIMB_SHARE} of the limb's thickness down its middle and {@link #INSET} short of each end.
		 */
		private static Bone fit(int i, ModelPart.Cube box) {
			float w = box.maxX - box.minX, h = box.maxY - box.minY, d = box.maxZ - box.minZ;
			float midX = (box.minX + box.maxX) * 0.5F, midZ = (box.minZ + box.maxZ) * 0.5F;
			float top = box.minY + inset(h), bottom = box.maxY - inset(h);
			ModelPart part;
			float unit;
			if (i == TRUNK || i == HEAD) {
				float bw = Math.max(w - 2.0F * inset(w), THIN), bd = Math.max(d - 2.0F * inset(d), THIN);
				unit = i == HEAD ? 8.0F : 12.0F;
				// the skeleton's skull (its head box, 8 x 8 x 8 at 0, 0) and ribcage (its body box, 8 x 12 x 4 at 16, 16)
				ModelPart.Cube cube = i == HEAD
					? new BoneCube(0, 0, 8, 8, 8, false) : new BoneCube(16, 16, 8, 12, 4, false);
				part = new ModelPart(List.of(cube), Map.of());
				part.xScale = bw / 8.0F;
				part.zScale = bd / (i == HEAD ? 8.0F : 4.0F);
			} else {
				float bw = Math.max(Math.min(w * LIMB_SHARE, w - 2.0F * inset(w)), THIN);
				float bd = Math.max(Math.min(d * LIMB_SHARE, d - 2.0F * inset(d)), THIN);
				boolean left = LIMBS[i] == Dismember.LEFT_ARM || LIMBS[i] == Dismember.LEFT_LEG;
				boolean arm = LIMBS[i] == Dismember.RIGHT_ARM || LIMBS[i] == Dismember.LEFT_ARM;
				part = limbBone(left, bw, bd, arm);
				unit = 12.0F;
			}
			part.visible = false;
			return new Bone(part, unit, midX, midZ, top, bottom, box.minY, box.maxY);
		}

		private static ModelPart limbBone(boolean left, float width, float depth) {
			return limbBone(left, width, depth, true);
		}

		/**
		 * An arm or leg bone of the skeleton (its arm box at 40, 16 or its leg box at 0, 16: 2 x 12 x 2, a left one mirrored),
		 * {@code width} by {@code depth} across, running down from its part's origin; its length is set as it's laid
		 * ({@link Bone#lay}).
		 */
		private static ModelPart limbBone(boolean left, float width, float depth, boolean arm) {
			ModelPart.Cube cube = new BoneCube(arm ? 40 : 0, 16, 2, 12, 2, left);
			ModelPart part = new ModelPart(List.of(cube), Map.of());
			part.xScale = width / 2.0F;
			part.zScale = depth / 2.0F;
			part.visible = false;
			return part;
		}

		private static float inset(float thickness) {
			return Math.min(INSET, thickness * INSET_SHARE);
		}

		/** Lays the bones out for {@code state}'s body (after the copy has taken the model's pose). */
		void place(EntityRenderState state) {
			for (Bone bone : this.bones) {
				if (bone != null) {
					bone.part.visible = false;
					bone.cube.windows.clear();
				}
			}
			if (this.trunkNeck != null) {
				this.trunkNeck.part.visible = false;
			}
			if (this.headNeck != null) {
				this.headNeck.part.visible = false;
			}
			Integer only = state.getData(Dismembered.ONLY);
			if (only != null) {
				if (!this.charred) {
					severed(only);
				}
				return;
			}
			int singed = singed(state);
			Integer missing = state.getData(Dismembered.MISSING), stubs = state.getData(Dismembered.STUBS), split = state.getData(Dismembered.SPLIT);
			Dismembered.CutState cuts = state.getData(Dismembered.CUTS);
			Gouges.Gouged gouged = state.getData(Gouges.KEY);
			// (a body split head to toe or cut from shoulder to hip has its own faces across the trunk: no bones in it)
			if (split != null && split != 0 || cuts != null && cuts.split() != 0) {
				return;
			}
			int lost = (missing == null ? 0 : missing) | (cuts == null ? 0 : cuts.openMissing()) | (gouged == null ? 0 : gouged.lost());
			int stubbed = (stubs == null ? 0 : stubs) & lost;
			int open = cuts == null ? 0 : cuts.openStubs();
			for (int i = 0; i < LIMBS.length; i++) {
				Bone bone = this.bones[i];
				if (bone == null || this.mains[i] != null && !this.mains[i].visible) {
					continue;
				}
				int limb = LIMBS[i];
				// singed bones are the charred rig's, drawn bare and whole; the rest are this one's
				boolean bare = (singed & singedBit(i)) != 0;
				if (bare != this.charred) {
					continue;
				}
				if (this.charred) {
					if (limb == 0 || (lost & limb) == 0) {
						bone.lay(bone.minY, bone.maxY);
					}
					continue;
				}
				if (limb == 0 || (lost & limb) == 0) {
					if (gouged == null || i == HEAD && !gouged.crushes().isEmpty()) {
						continue;
					}
					for (var mark : gouged.gouges()) {
						if (Gouges.limb(mark) == limb && bone.cube.windows.size() < Gouges.SLOTS) {
							bone.expose(Gouges.hole(openings[i], mark));
						}
					}
					if (!bone.cube.windows.isEmpty()) {
						bone.lay(bone.minY, bone.maxY);
					}
					continue;
				}
				if ((stubbed & open & limb) == 0) {
					continue;
				}
				// a stump: the copy shortened as the body's limb is, the bone to its end (and, while the cut's raw, past it)
				ModelPart copy = this.copies[i];
				copy.yScale *= Dismembered.STUB;
				float end = bone.boxMaxY + POKE / copy.yScale;
				bone.lay(Math.max(bone.minY, bone.boxMaxY - NECK_IN), end);
			}
			// the spine's stub out of the neck of a body that's lost its head (while the cut's raw)
			if (!this.charred && this.trunkNeck != null && cuts != null && (cuts.openMissing() & Dismember.HEAD) != 0) {
				this.trunkNeck.lay(this.trunkNeck.boxMinY - POKE, this.trunkNeck.boxMinY + NECK_IN);
			}
		}

		/**
		 * A severed part on its own: at rest, straightened out, as {@code Dismembered#hide} draws it. Its bone sticks out of the
		 * cut end: a limb's at the shoulder or hip, a head's (the top of the spine) at the neck.
		 */
		private void severed(int only) {
			for (int i = 1; i < LIMBS.length; i++) {
				Bone bone = this.bones[i];
				if (bone == null || LIMBS[i] != only) {
					continue;
				}
				ModelPart copy = this.copies[i];
				copy.xRot = 0.0F;
				copy.yRot = 0.0F;
				copy.zRot = 0.0F;
				if (i == HEAD) {
					if (this.headNeck != null) {
						this.headNeck.lay(this.headNeck.boxMaxY - NECK_IN, this.headNeck.boxMaxY + POKE);
					}
					return;
				}
				// cut at the end it hangs from (the shoulder or hip: its pivot)
				if (Math.abs(bone.boxMinY) <= Math.abs(bone.boxMaxY)) {
					bone.lay(bone.boxMinY - POKE, bone.boxMinY + NECK_IN);
				} else {
					bone.lay(bone.boxMaxY - NECK_IN, bone.boxMaxY + POKE);
				}
				return;
			}
		}
	}

	/** A {@link Rig}'s model: poses itself as its body's model would be posed for the body, then lays the bones out. */
	private static final class RigModel extends EntityModel<EntityRenderState> {
		private final Model<?> parent;
		private final Rig rig;
		private final ModelPart[] sources;
		private final ModelPart[] targets;

		RigModel(ModelPart root, Model<?> parent, Rig rig, ModelPart[] sources, ModelPart[] targets) {
			super(root);
			this.parent = parent;
			this.rig = rig;
			this.sources = sources;
			this.targets = targets;
		}

		@Override
		public void setupAnim(EntityRenderState state) {
			resetPose();
			Dismembered.syncFromParent(this.parent, state, this.sources, this.targets);
			if (state.getData(Dismembered.ONLY) != null) {
				// (a severed part is drawn at rest, every part it hangs from too, as Dismembered#hide draws its body)
				for (ModelPart target : this.targets) {
					target.resetPose();
				}
			}
			this.rig.place(state);
		}
	}
}
