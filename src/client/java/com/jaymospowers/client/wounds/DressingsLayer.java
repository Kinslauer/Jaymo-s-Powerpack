package com.jaymospowers.client.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.BodyCover;
import com.jaymospowers.client.costume.CostumeModels;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.rig.RigSuit;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.power.nanite.form.SuitRules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (0.15.89) Andy: "can the bandages and splints be visible on players?" A dressed part wears its linen (or a rag) and a
 * splinted arm or leg its two wooden slats, lashed with linen, for everyone to see ({@link Bleeding#WRAPPED} and
 * {@link Breaks#SPLINTED} are synced to all). Players and any humanoid mob (a villager a cleric tended). Nothing shows
 * under armour on that part, under a costume or the symbiote's suit ({@link BodyCover}), on a part that's gone, or on
 * an invisible body.
 * <p>
 * (0.15.123) Andy: "the splint seems to break the animations like the old costumes did, all of the medical items seem
 * to cause clipping problems". On a player they were hung off the limbs as the layer was submitted, which is before
 * the body is drawn: whatever animates the body as it's drawn (other mods, MCA's body) left them behind, floating or
 * through the limb. Now a player's are a model worn the way a costume is ({@link CostumeModels#worn}), taking the pose
 * the body is drawn in. And they sit clear of what they touch: a limb's dressing grows only a hair on the side that
 * presses on the body or the other leg (it stood out through them), and a splint's ties stand just over the dressing
 * (they fought it).
 * <p>
 * Andy (2026-11-28, a clip of a dead villager): "the body here had the blood decals drawn all wrong". A humanoid mob's
 * pieces (its open cuts, linen, rags and splints) were still hung off its limbs as the layer was submitted, so they kept
 * the standing pose while the body was drawn in another: a corpse's ragdoll (Jaymo's Kitchen poses it as it's drawn)
 * lay on the ground with its red cut boxes and linen standing up and out beside it. A mob's are now a model worn the
 * same way ({@link MobWorn}): it takes the body's pose as it's drawn, MCA's copy of it on an MCA body, and the
 * ragdoll, downed and other poses laid on every model then land on it too.
 */
public final class DressingsLayer {
	/** On a living body's render state: {wrapped parts (rags above {@link Bleeding#RAG_SHIFT}), splinted parts, parts with an open cut}, each by {@link BodyPart#ordinal()}. */
	public static final RenderStateDataKey<int[]> KEY = RenderStateDataKey.create(() -> "jaymospowers:dressings");
	static final Identifier LINEN = JaymosPowers.id("textures/entity/wounds/linen_wrap.png");
	static final Identifier RAG = JaymosPowers.id("textures/entity/wounds/rag_wrap.png");
	static final Identifier SPLINT = JaymosPowers.id("textures/entity/wounds/splint.png");
	/**
	 * An open cut (Andy's pick from Star Wars: Galaxy in a Cube, ideas only; "the cuts are real and can be healed with
	 * bandages"): red gashes on every part that is bleeding ({@link Bleeding#BLEEDING}, synced to all), on the boxes a
	 * bandage would use. A dressing covers it, and it is gone when the cut closes. {@code tools/gen_cut_marks.py}.
	 */
	static final Identifier CUT = JaymosPowers.id("textures/entity/wounds/cut.png");
	/**
	 * How far a wrap stands off the skin (pixels): over the sleeves and trousers (0.25), MCA's clothes (0.3125) and a
	 * costume's suit (0.35); the head's over the hat layer (0.5) and MCA's hats (0.5625). (0.15.123) On the side that
	 * presses on the body or the other leg, only {@link #SEAM}.
	 */
	static final float WRAP = 0.4F, HEAD_WRAP = 0.6F, SEAM = 0.1F;
	/** A splint's slats: how far out from the limb (pixels, to their inner face) and how thick. */
	static final float SLAT_GAP = 0.3F, SLAT = 0.7F;
	/** (0.15.123) The ties: over the slats, half their height again above and below, and just over a dressing elsewhere. */
	static final float TIE_OUT = 0.1F, TIE_HEIGHT = 0.2F, TIE_OVER = 0.1F;

	private static @Nullable Pieces wide, slim;

	private DressingsLayer() {
	}

	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent)renderer);
	}

	/** From every living renderer's extractRenderState: what's dressed and splinted, less what's gone. */
	public static void extract(LivingEntity entity, EntityRenderState state) {
		int wrapped = Bleeding.wrapped(entity), splinted = Breaks.splinted(entity);
		// an open cut shows where nothing is wrapped over it
		int cuts = Bleeding.bleeding(entity) & ~(wrapped | wrapped >>> Bleeding.RAG_SHIFT) & (1 << Bleeding.RAG_SHIFT) - 1;
		if (wrapped == 0 && splinted == 0 && cuts == 0) {
			state.setData(KEY, null);
			return;
		}
		int missing = 0;
		for (BodyPart part : BodyPart.values()) {
			if (gone(entity, part)) {
				missing |= bit(part);
			}
		}
		wrapped &= ~(missing | missing << Bleeding.RAG_SHIFT);
		splinted &= ~missing;
		cuts &= ~missing;
		state.setData(KEY, wrapped == 0 && splinted == 0 && cuts == 0 ? null : new int[] {wrapped, splinted, cuts});
	}

	/** A part cut off (Dismember's head, arms and legs; a foot goes with its leg). */
	private static boolean gone(LivingEntity entity, BodyPart part) {
		int lost = Dismember.missing(entity);
		return switch (part) {
			case HEAD -> (lost & Dismember.HEAD) != 0;
			case LEFT_ARM -> (lost & Dismember.LEFT_ARM) != 0;
			case RIGHT_ARM -> (lost & Dismember.RIGHT_ARM) != 0;
			case LEFT_LEG, LEFT_FOOT -> (lost & Dismember.LEFT_LEG) != 0;
			case RIGHT_LEG, RIGHT_FOOT -> (lost & Dismember.RIGHT_LEG) != 0;
			default -> false;
		};
	}

	/** What shows on this body just now: {linen, rags, splints, open cuts} by part, or null for nothing (armour, a costume, invisible). */
	static int @Nullable [] shown(LivingEntityRenderState living) {
		int[] dressings = living.getData(KEY);
		if (dressings == null || living.isInvisible || BodyCover.body(living) || !(living instanceof HumanoidRenderState state)) {
			return null;
		}
		int wrapped = dressings[0] & (1 << Bleeding.RAG_SHIFT) - 1, rags = dressings[0] >>> Bleeding.RAG_SHIFT & wrapped;
		int splinted = dressings[1];
		int cuts = dressings[2];
		int hidden = 0;
		int suit = suitSlots(state);
		if (!state.headEquipment.isEmpty() || BodyCover.head(state) || (suit & SuitRules.bit(EquipmentSlot.HEAD)) != 0) {
			hidden |= bit(BodyPart.HEAD);
		}
		if (!state.chestEquipment.isEmpty() && !state.chestEquipment.has(DataComponents.GLIDER) || (suit & SuitRules.bit(EquipmentSlot.CHEST)) != 0) {
			hidden |= bit(BodyPart.BODY) | bit(BodyPart.LEFT_ARM) | bit(BodyPart.RIGHT_ARM);
		}
		if (!state.legsEquipment.isEmpty() || (suit & SuitRules.bit(EquipmentSlot.LEGS)) != 0) {
			hidden |= bit(BodyPart.LEFT_LEG) | bit(BodyPart.RIGHT_LEG);
		}
		if (!state.feetEquipment.isEmpty() || (suit & SuitRules.bit(EquipmentSlot.FEET)) != 0) {
			hidden |= bit(BodyPart.LEFT_FOOT) | bit(BodyPart.RIGHT_FOOT);
		}
		wrapped &= ~hidden;
		rags &= ~hidden;
		splinted &= ~hidden;
		cuts &= ~hidden;
		return wrapped == 0 && splinted == 0 && cuts == 0 ? null : new int[] {wrapped & ~rags, rags, splinted, cuts};
	}

	/**
	 * (Andy 2026-12-10, a clip: "the nanite suit clips with the bandages when you crouch and move") The armour slots a
	 * suit that isn't in the equipment slots covers (SuitRules' bits): the nanite suit's own flat armour in the slots you
	 * left empty, and the Rig's plates, worn or poured by the nanites. Linen and splints went on over them as if the limb
	 * were bare, standing out through the thin under-suit wherever a crouch or a stride turned the limb.
	 */
	private static int suitSlots(LivingEntityRenderState state) {
		if (!(state instanceof AvatarRenderState)) {
			return 0;
		}
		Integer nanite = state.getData(CloudRegistry.NANITE_ARMOR);
		return (nanite == null ? 0 : nanite) | RigSuit.drawnSlots(state);
	}

	// ---- the pieces --------------------------------------------------------------------------------------------------------

	/**
	 * Every piece in its bone's own space (as the player model's: an arm hangs from its shoulder at y -2, its inner side
	 * against the body, the right arm's outer side at -x; a leg from the hip at y 0, its inner side against the other).
	 * The textures are tiled cloth and wood ({@code tools/vanilla_style/dressings.py}), so any box reads right.
	 */
	private record Pieces(CubeListBuilder head, CubeListBuilder body, CubeListBuilder rightArm, CubeListBuilder leftArm,
		CubeListBuilder rightLeg, CubeListBuilder leftLeg, CubeListBuilder rightAnkle, CubeListBuilder leftAnkle,
		CubeListBuilder rightArmSplint, CubeListBuilder leftArmSplint, CubeListBuilder rightLegSplint, CubeListBuilder leftLegSplint) {
	}

	private static Pieces pieces(boolean slimArms) {
		Pieces pieces = slimArms ? slim : wide;
		if (pieces == null) {
			pieces = build(slimArms ? 3.0F : 4.0F);
			if (slimArms) {
				slim = pieces;
			} else {
				wide = pieces;
			}
		}
		return pieces;
	}

	/** A box from one corner to the other. */
	private static CubeListBuilder box(CubeListBuilder cubes, int u, int v, float x0, float y0, float z0, float x1, float y1, float z1) {
		return cubes.texOffs(u, v).addBox(x0, y0, z0, x1 - x0, y1 - y0, z1 - z0);
	}

	private static Pieces build(float arm) {
		float w = WRAP;
		// the right arm spans x [1 - arm, 1], the left [-1, arm - 1]; their inner sides (1, -1) against the body
		float rightOut = 1.0F - arm, leftOut = arm - 1.0F;
		float h = HEAD_WRAP;
		CubeListBuilder head = box(CubeListBuilder.create(), 0, 0, -4.0F - h, -7.0F - h, -4.0F - h, 4.0F + h, -5.0F + h, 4.0F + h);
		// round the ribs (its sides only a hair out, under the arms), and a strip over the left shoulder down to it
		CubeListBuilder body = box(CubeListBuilder.create(), 0, 10, -4.0F - SEAM, 5.0F - w, -2.0F - w, 4.0F + SEAM, 9.0F + w, 2.0F + w);
		box(body, 24, 10, 1.0F - w, -w, -2.0F - w, 3.0F + w, 5.0F - w, 2.0F + w);
		// the forearm, a turn above the wrist
		CubeListBuilder rightArm = box(CubeListBuilder.create(), 0, 18, rightOut - w, 3.0F - w, -2.0F - w, 1.0F + SEAM, 8.0F + w, 2.0F + w);
		CubeListBuilder leftArm = box(CubeListBuilder.create(), 0, 18, -1.0F - SEAM, 3.0F - w, -2.0F - w, leftOut + w, 8.0F + w, 2.0F + w);
		// the shin, and the ankle for a foot; the right leg's inner side at +x, the left's at -x
		CubeListBuilder rightLeg = box(CubeListBuilder.create(), 0, 27, -2.0F - w, 4.0F - w, -2.0F - w, 2.0F + SEAM, 9.0F + w, 2.0F + w);
		CubeListBuilder leftLeg = box(CubeListBuilder.create(), 0, 27, -2.0F - SEAM, 4.0F - w, -2.0F - w, 2.0F + w, 9.0F + w, 2.0F + w);
		CubeListBuilder rightAnkle = box(CubeListBuilder.create(), 0, 36, -2.0F - w, 9.0F - w, -2.0F - w, 2.0F + SEAM, 12.0F, 2.0F + w);
		CubeListBuilder leftAnkle = box(CubeListBuilder.create(), 0, 36, -2.0F - SEAM, 9.0F - w, -2.0F - w, 2.0F + w, 12.0F, 2.0F + w);
		// a splint: a slat down the outer side and one down the front, the length of the bone, tied at both ends
		float slatIn = SLAT_GAP, slatOut = SLAT_GAP + SLAT, tieOut = slatOut + TIE_OUT, tieBack = w + TIE_OVER, tieIn = SEAM + TIE_OVER;
		float rightMid = rightOut + arm / 2.0F, leftMid = -1.0F + arm / 2.0F;
		CubeListBuilder rightArmSplint = splint(rightOut - slatOut, rightOut - slatIn, rightMid, -0.5F, 8.5F,
			rightOut - tieOut, 1.0F + tieIn, 0.0F, 7.0F, tieBack);
		CubeListBuilder leftArmSplint = splint(leftOut + slatIn, leftOut + slatOut, leftMid, -0.5F, 8.5F,
			-1.0F - tieIn, leftOut + tieOut, 0.0F, 7.0F, tieBack);
		CubeListBuilder rightLegSplint = splint(-2.0F - slatOut, -2.0F - slatIn, 0.0F, 1.0F, 11.0F,
			-2.0F - tieOut, 2.0F + tieIn, 2.0F, 9.0F, tieBack);
		CubeListBuilder leftLegSplint = splint(2.0F + slatIn, 2.0F + slatOut, 0.0F, 1.0F, 11.0F,
			-2.0F - tieIn, 2.0F + tieOut, 2.0F, 9.0F, tieBack);
		return new Pieces(head, body, rightArm, leftArm, rightLeg, leftLeg, rightAnkle, leftAnkle, rightArmSplint, leftArmSplint,
			rightLegSplint, leftLegSplint);
	}

	/**
	 * One limb's splint: the side slat across {@code sideX0..sideX1}, the front slat centred on {@code midX}, both from
	 * {@code top} to {@code bottom}; ties across {@code tieX0..tieX1} at {@code tie1} and {@code tie2} (each a pixel tall,
	 * then {@link #TIE_HEIGHT} more above and below), from just over the front slat to {@code back} behind the limb.
	 */
	private static CubeListBuilder splint(float sideX0, float sideX1, float midX, float top, float bottom, float tieX0, float tieX1,
		float tie1, float tie2, float back) {
		float front = -2.0F - SLAT_GAP - SLAT;
		CubeListBuilder cubes = CubeListBuilder.create();
		box(cubes, 0, 0, sideX0, top, -0.5F, sideX1, bottom, 0.5F);
		box(cubes, 4, 0, midX - 0.5F, top, front, midX + 0.5F, bottom, -2.0F - SLAT_GAP);
		box(cubes, 8, 0, tieX0, tie1 - TIE_HEIGHT, front - TIE_OUT, tieX1, tie1 + 1.0F + TIE_HEIGHT, 2.0F + back);
		box(cubes, 8, 5, tieX0, tie2 - TIE_HEIGHT, front - TIE_OUT, tieX1, tie2 + 1.0F + TIE_HEIGHT, 2.0F + back);
		return cubes;
	}

	// ---- on a player: worn like a costume ----------------------------------------------------------------------------------

	/** The names the pieces hang by, off each bone. */
	private static final String WRAP_PIECE = "wrap", ANKLE_PIECE = "ankle", SPLINT_PIECE = "splint";

	/** One renderer's worn models, for wide arms and slim: linen, rag, splint and open cuts. */
	private static final class Worn {
		private final PlayerModel[] wide = new PlayerModel[4], slim = new PlayerModel[4];
		private final java.util.function.Supplier<PlayerModel> wearer;

		Worn(java.util.function.Supplier<PlayerModel> wearer) {
			this.wearer = wearer;
		}

		PlayerModel get(int kind, boolean slimArms) {
			PlayerModel[] models = slimArms ? this.slim : this.wide;
			if (models[kind] == null) {
				models[kind] = CostumeModels.worn(kind == 2 ? splints(slimArms) : wraps(slimArms), slimArms, this.wearer,
					(model, state) -> show(model, state, kind));
			}
			return models[kind];
		}
	}

	private static LayerDefinition wraps(boolean slimArms) {
		return wraps(CostumeModels.bareBones(slimArms), pieces(slimArms));
	}

	/** The wraps and open cuts hung off {@code mesh}'s bones. */
	private static LayerDefinition wraps(MeshDefinition mesh, Pieces pieces) {
		PartDefinition root = mesh.getRoot();
		root.getChild("head").addOrReplaceChild(WRAP_PIECE, pieces.head(), PartPose.ZERO);
		root.getChild("body").addOrReplaceChild(WRAP_PIECE, pieces.body(), PartPose.ZERO);
		root.getChild("right_arm").addOrReplaceChild(WRAP_PIECE, pieces.rightArm(), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild(WRAP_PIECE, pieces.leftArm(), PartPose.ZERO);
		root.getChild("right_leg").addOrReplaceChild(WRAP_PIECE, pieces.rightLeg(), PartPose.ZERO);
		root.getChild("left_leg").addOrReplaceChild(WRAP_PIECE, pieces.leftLeg(), PartPose.ZERO);
		root.getChild("right_leg").addOrReplaceChild(ANKLE_PIECE, pieces.rightAnkle(), PartPose.ZERO);
		root.getChild("left_leg").addOrReplaceChild(ANKLE_PIECE, pieces.leftAnkle(), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64);
	}

	private static LayerDefinition splints(boolean slimArms) {
		return splints(CostumeModels.bareBones(slimArms), pieces(slimArms));
	}

	/** The splints hung off {@code mesh}'s arms and legs. */
	private static LayerDefinition splints(MeshDefinition mesh, Pieces pieces) {
		PartDefinition root = mesh.getRoot();
		root.getChild("right_arm").addOrReplaceChild(SPLINT_PIECE, pieces.rightArmSplint(), PartPose.ZERO);
		root.getChild("left_arm").addOrReplaceChild(SPLINT_PIECE, pieces.leftArmSplint(), PartPose.ZERO);
		root.getChild("right_leg").addOrReplaceChild(SPLINT_PIECE, pieces.rightLegSplint(), PartPose.ZERO);
		root.getChild("left_leg").addOrReplaceChild(SPLINT_PIECE, pieces.leftLegSplint(), PartPose.ZERO);
		return LayerDefinition.create(mesh, 32, 32);
	}

	/** As a worn model animates, for the player it's drawn on: only their pieces of this kind (0 linen, 1 rags, 2 splints, 3 open cuts). */
	private static void show(HumanoidModel<?> model, LivingEntityRenderState state, int kind) {
		int[] shown = shown(state);
		int mask = shown == null ? 0 : shown[kind];
		if (kind == 2) {
			piece(model.rightArm, SPLINT_PIECE, mask, BodyPart.RIGHT_ARM);
			piece(model.leftArm, SPLINT_PIECE, mask, BodyPart.LEFT_ARM);
			piece(model.rightLeg, SPLINT_PIECE, mask, BodyPart.RIGHT_LEG);
			piece(model.leftLeg, SPLINT_PIECE, mask, BodyPart.LEFT_LEG);
			return;
		}
		piece(model.head, WRAP_PIECE, mask, BodyPart.HEAD);
		piece(model.body, WRAP_PIECE, mask, BodyPart.BODY);
		piece(model.rightArm, WRAP_PIECE, mask, BodyPart.RIGHT_ARM);
		piece(model.leftArm, WRAP_PIECE, mask, BodyPart.LEFT_ARM);
		piece(model.rightLeg, WRAP_PIECE, mask, BodyPart.RIGHT_LEG);
		piece(model.leftLeg, WRAP_PIECE, mask, BodyPart.LEFT_LEG);
		piece(model.rightLeg, ANKLE_PIECE, mask, BodyPart.RIGHT_FOOT);
		piece(model.leftLeg, ANKLE_PIECE, mask, BodyPart.LEFT_FOOT);
	}

	private static void piece(ModelPart bone, String name, int mask, BodyPart part) {
		if (bone.hasChild(name)) {
			bone.getChild(name).visible = (mask & bit(part)) != 0;
		}
	}

	// ---- on a humanoid mob: worn the same way -----------------------------------------------------------------------------

	/**
	 * A mob's pieces of one kind (0 linen, 1 rags, 2 splints, 3 open cuts), on a humanoid's bones (wide arms). Each draw it
	 * takes the pose the mob's body is drawn in just then: the body's model is animated for this mob and its head, body
	 * and limbs copied, or, on a body MCA draws, the copy of it MCA's own layers draw it in (they never draw the body's
	 * own model). Submitted with the body's render state, it then gets every pose laid on a model as it's drawn (Jaymo's
	 * Kitchen's ragdoll and a corpse's flop, our downed and other poses), as the body does. Shared by every mob this
	 * renderer draws, so which pieces show is set as it animates, from the state it's drawn for.
	 */
	public static final class MobWorn extends HumanoidModel<HumanoidRenderState> implements com.jaymospowers.client.PosedCopy.Holder {
		private final int kind;
		private final java.util.function.Supplier<HumanoidModel<?>> wearer;
		/** Whether it took MCA's copy of the body this draw (set as it animates, read just before it's drawn). */
		private boolean mcaBody;

		MobWorn(ModelPart root, int kind, java.util.function.Supplier<HumanoidModel<?>> wearer) {
			super(root);
			this.kind = kind;
			this.wearer = wearer;
			this.hat.visible = false;
		}

		@Override
		@SuppressWarnings({"unchecked", "rawtypes"})
		public void setupAnim(HumanoidRenderState state) {
			resetPose();
			HumanoidModel parent = this.wearer.get();
			parent.setupAnim(state);
			ModelPart[] from = parts(parent);
			ModelPart[] to = parts(this);
			for (int i = 0; i < to.length; i++) {
				to[i].loadPose(from[i].storePose());
				to[i].xScale = from[i].xScale;
				to[i].yScale = from[i].yScale;
				to[i].zScale = from[i].zScale;
				to[i].visible = from[i].visible;
			}
			this.mcaBody = com.jaymospowers.client.costume.CostumeBody.mcaPose(state, this);
			// MCA draws the head at the villager's head size (scaled from the model's origin)
			float head = com.jaymospowers.client.costume.CostumeBody.headScale(parent);
			if (head != 1.0F) {
				this.head.x *= head;
				this.head.y *= head;
				this.head.z *= head;
				this.head.xScale *= head;
				this.head.yScale *= head;
				this.head.zScale *= head;
			}
			this.hat.visible = false;
			show(this, state, this.kind);
		}

		/** Over an MCA body it wears the posed body's copy: our poses aren't laid on it again. */
		@Override
		public boolean carriesPose() {
			return this.mcaBody;
		}

		/**
		 * Just before it's drawn, after every pose ({@code CostumeCover}): over an MCA body the root's pose goes, as MCA
		 * draws its body's parts each on its own and never the root.
		 */
		public void beforeDraw() {
			if (this.mcaBody) {
				root().loadPose(PartPose.ZERO);
			}
		}

		private static ModelPart[] parts(HumanoidModel<?> model) {
			return new ModelPart[] {model.root(), model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
		}
	}

	/** A mob's worn wraps and cuts, and its splints, baked once each. */
	private static @Nullable LayerDefinition mobWraps, mobSplints;

	private static MeshDefinition mobBones() {
		MeshDefinition mesh = HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F);
		mesh.getRoot().clearRecursively();
		return mesh;
	}

	private static ModelPart mobModel(int kind) {
		if (kind == 2) {
			if (mobSplints == null) {
				mobSplints = splints(mobBones(), pieces(false));
			}
			return mobSplints.bakeRoot();
		}
		if (mobWraps == null) {
			mobWraps = wraps(mobBones(), pieces(false));
		}
		return mobWraps.bakeRoot();
	}

	/** On any renderer with a humanoid model; checks the state's a humanoid's (an armour stand's isn't) before it reads it. */
	static final class Layer<S extends LivingEntityRenderState> extends RenderLayer<S, EntityModel<S>> {
		private @Nullable Worn worn;
		/** This renderer's worn models for a humanoid mob, by kind. */
		private final MobWorn[] mobWorn = new MobWorn[4];

		Layer(RenderLayerParent<S, EntityModel<S>> renderer) {
			super(renderer);
		}

		@Override
		@SuppressWarnings({"unchecked", "rawtypes"})
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S living, float yRot, float xRot) {
			int[] shown = shown(living);
			if (shown == null) {
				return;
			}
			if (living instanceof AvatarRenderState state && this.getParentModel() instanceof PlayerModel parent) {
				// (0.15.123) worn like a costume: posed as the body's drawn
				if (this.worn == null) {
					this.worn = new Worn(() -> (PlayerModel)this.getParentModel());
				}
				CostumeModels.wear(state, parent);
				boolean slimArms = CostumeModels.slim(parent, state);
				Identifier[] textures = {LINEN, RAG, SPLINT, CUT};
				for (int kind = 0; kind < 4; kind++) {
					if (shown[kind] != 0) {
						renderColoredCutoutModel(this.worn.get(kind, slimArms), textures[kind], poseStack, collector, lightCoords, state, -1, 1);
					}
				}
				return;
			}
			if (!(this.getParentModel() instanceof HumanoidModel<?>) || !(living instanceof HumanoidRenderState)) {
				return;
			}
			// worn like a player's: posed as the body's drawn (a corpse's ragdoll too)
			Identifier[] textures = {LINEN, RAG, SPLINT, CUT};
			for (int kind = 0; kind < 4; kind++) {
				if (shown[kind] != 0) {
					if (this.mobWorn[kind] == null) {
						this.mobWorn[kind] = new MobWorn(mobModel(kind), kind, () -> (HumanoidModel<?>)this.getParentModel());
					}
					renderColoredCutoutModel((EntityModel)this.mobWorn[kind], textures[kind], poseStack, collector, lightCoords, living, -1, 1);
				}
			}
		}
	}

	private static int bit(BodyPart part) {
		return 1 << part.ordinal();
	}
}
