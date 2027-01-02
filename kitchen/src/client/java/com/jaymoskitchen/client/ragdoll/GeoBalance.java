package com.jaymoskitchen.client.ragdoll;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskitchen.client.mixin.GeoEntityRendererAccessor;
import com.jaymoskitchen.ragdoll.balance.BalancePose;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A GeckoLib person catching its balance: the trunk's lean goes on the stack as for the game's own models
 * ({@link BalanceDraw}), and the legs are set to their steps under it. The head, the arms and the trunk's own bend stay the
 * animation's, since nothing says when an animation has them at something.
 * <p>
 * Only a model on the game's own figure takes it ({@link #legs}): legs hung where a player's are, cut at the knee, and
 * nothing above them modelled turned. On any other the steps worked out for a player's legs would put the soles through the
 * ground or over it, so it stays as its animation has it.
 */
public final class GeoBalance {
	/** Each leg and its shin: right, left. */
	private record Legs(GeoBone[] leg, GeoBone[] shin) {
	}

	private static final String[][] LEG = {{"right_leg", "rightLeg", "RightLeg"}, {"left_leg", "leftLeg", "LeftLeg"}};
	/** Where the game's figure has its hips and knees (pixels, up from the soles), its hips' distance from the middle, and how far off still fits. */
	private static final float HIP = 12.0F, KNEE = 6.0F, ASIDE = 2.0F, NEAR = 0.15F;
	private static final Map<BakedGeoModel, Optional<Legs>> MODELS = new WeakHashMap<>();

	private GeoBalance() {
	}

	/** A model pixel of {@code entity} as a GeckoLib renderer draws it (blocks), or 0 if it isn't drawn by one. */
	static double pixel(LivingEntity entity) {
		return (Object) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity) instanceof GeoEntityRenderer<?, ?> renderer
			? ((GeoEntityRendererAccessor) renderer).jaymoskitchen$scaleHeight() * entity.getScale() / 16.0 : 0.0;
	}

	/** After GeckoLib has turned the body to face its way: the trunk's lean. */
	public static void rotate(RenderPassInfo<?> info, PoseStack poseStack) {
		if (!((Object) info.renderState() instanceof LivingEntityRenderState state)) {
			return;
		}
		BalanceDraw.Frame frame = state.getData(BalanceDraw.KEY);
		if (frame == null) {
			return;
		}
		if (legs(info.model()) == null) {
			frame.share = 0.0F;
			frame.track.useless = true;
			return;
		}
		// (the stack is at the model's own size here: a pixel of it is a sixteenth)
		BalanceDraw.lean(frame, state, poseStack, new Vector3f(), 1.0F / 16.0F, 24.0F);
	}

	/** An illager's arms folded on its chest as one (its bone, and the one its boxes hang from), and the two it has besides. */
	private static final String PAIR = "arms", PAIR_TURN = "arms_rotation";
	private static final String[] ARMS = {"right_arm", "left_arm"};

	/**
	 * A GeckoLib illager (the Plague Bearer) folds its arms as the game's own do, and lying limp or getting up it has the other two
	 * out likewise ({@link RagdollPose#unfoldArms}): they come off its chest from where the pair's upper arms were, and go back there
	 * as it has risen. Both are one piece, so there's no elbow to fold. It doesn't catch its balance: its legs have no knees.
	 */
	private static void arms(RenderPassInfo<?> info) {
		if (!((Object) info.renderState() instanceof EntityRenderState state)) {
			return;
		}
		RagdollPose limp = state.getData(RagdollPose.KEY);
		RisePose.Frame rise = limp == null ? state.getData(RisePose.KEY) : null;
		if (limp == null && (rise == null || !rise.rise().person())) {
			return;
		}
		info.addBoneUpdater((pass, bones) -> {
			BoneSnapshot pair = bones.get(PAIR).orElse(null), over = bones.get(PAIR_TURN).orElse(null);
			BoneSnapshot[] own = {bones.get(ARMS[0]).orElse(null), bones.get(ARMS[1]).orElse(null)};
			if (pair == null || over == null || own[0] == null || own[1] == null || pair.isHidden() || pair.areChildrenHidden() || !own[0].isHidden() || !own[1].isHidden()) {
				return;
			}
			pair.skipRender(true).skipChildrenRender(true);
			GeoBone rest = over.getBone();
			Quaternionf tucked = turn(pair).mul(new Quaternionf().rotationZYX(rest.baseRotZ() + over.getRotZ(), rest.baseRotY() + over.getRotY(), rest.baseRotX() + over.getRotX()));
			float share = limp != null ? limp.tucked : RisePose.back(rise);
			for (int i = 0; i < 2; i++) {
				BoneSnapshot arm = own[i];
				arm.skipRender(false).skipChildrenRender(false);
				Quaternionf turn = turn(arm);
				Vector3f moved = new Vector3f(arm.getTranslateX(), arm.getTranslateY(), arm.getTranslateZ());
				if (rise != null && rise.lay() != null && rise.lies() > 0.0F) {
					// (as it lay, out of which it rises)
					Quaternionf lay = rise.lay().turn(i + 1);
					turn.slerp(new Quaternionf(-lay.x, -lay.y, lay.z, lay.w), rise.lies());
					moved.mul(1.0F - rise.lies());
				}
				turn.slerp(tucked, share);
				moved.lerp(new Vector3f(pair.getTranslateX(), pair.getTranslateY() + rest.pivotY() - arm.getBone().pivotY(), pair.getTranslateZ()), share);
				Vector3f angles = turn.getEulerAnglesZYX(new Vector3f());
				arm.setRotation(angles.x, angles.y, angles.z).setTranslation(moved.x, moved.y, moved.z);
			}
		});
	}

	/** Once the animation has set the bones: the legs, where the pose has them in the world. */
	public static void legs(RenderPassInfo<?> info) {
		arms(info);
		BalanceDraw.Frame frame = (Object) info.renderState() instanceof EntityRenderState state ? state.getData(BalanceDraw.KEY) : null;
		Legs legs = frame == null || frame.share <= 0.0F ? null : legs(info.model());
		if (legs == null) {
			return;
		}
		info.addBoneUpdater((pass, bones) -> {
			for (int i = 0; i < 2; i++) {
				leg(frame, bones, legs.leg[i], legs.shin[i], i);
			}
		});
	}

	/**
	 * One leg, its hip and turn worked out in the game's model space (y down, x the other way from GeckoLib's) and set on
	 * the bone against whatever the bones over it are doing.
	 */
	private static void leg(BalanceDraw.Frame frame, BoneSnapshots bones, GeoBone leg, GeoBone shin, int side) {
		Quaternionf over = new Quaternionf();
		Vector3f by = new Vector3f();
		for (GeoBone bone = leg.parent(); bone != null; bone = bone.parent()) {
			BoneSnapshot set = bones.get(bone);
			if (set.hasScale()) {
				// (stretched by its animation: left to it)
				return;
			}
			// v is drawn at turn(v - pivot) + pivot + shift, and that under the next bone up
			Quaternionf turn = turn(set);
			Vector3f pivot = pivot(bone);
			turn.transform(by.sub(pivot)).add(pivot).add(shift(set));
			over.premul(turn);
		}
		BoneSnapshot set = bones.get(leg);
		Vector3f pivot = pivot(leg);
		// as the animation has it, in the game's space
		Quaternionf turn = across(new Quaternionf(over).mul(turn(set)));
		Vector3f at = across(over.transform(new Vector3f(pivot).add(shift(set))).add(by));
		BalanceDraw.stepped(frame, side == 0 ? BalancePose.R_LEG : BalancePose.L_LEG, across(new Vector3f(pivot)), at, turn);
		// and back under the bones over it
		Quaternionf back = over.conjugate(new Quaternionf());
		Vector3f shift = back.transform(across(at).sub(by)).sub(pivot);
		Vector3f angles = back.mul(across(turn)).getEulerAnglesZYX(new Vector3f());
		set.setTranslation(-shift.x, shift.y, shift.z).setRotation(angles.x, angles.y, angles.z);
		BoneSnapshot low = bones.get(shin);
		float keep = 1.0F - frame.share;
		low.setTranslation(low.getTranslateX() * keep, low.getTranslateY() * keep, low.getTranslateZ() * keep)
			.setRotation(low.getRotX() * keep - frame.pose.bend[side == 0 ? BalancePose.R_KNEE : BalancePose.L_KNEE] * frame.share, low.getRotY() * keep, low.getRotZ() * keep);
	}

	private static Vector3f pivot(GeoBone bone) {
		return new Vector3f(bone.pivotX(), bone.pivotY(), bone.pivotZ());
	}

	private static Quaternionf turn(BoneSnapshot set) {
		return new Quaternionf().rotationZYX(set.getRotZ(), set.getRotY(), set.getRotX());
	}

	/** (GeckoLib moves a bone the other way along x from what it's told.) */
	private static Vector3f shift(BoneSnapshot set) {
		return new Vector3f(-set.getTranslateX(), set.getTranslateY(), set.getTranslateZ());
	}

	/** A place from the game's model space to GeckoLib's, or back. */
	private static Vector3f across(Vector3f at) {
		return at.set(-at.x, 24.0F - at.y, at.z);
	}

	/** A turn from the one to the other, or back. */
	private static Quaternionf across(Quaternionf turn) {
		return turn.set(-turn.x, -turn.y, turn.z, turn.w);
	}

	/** The legs of a model built on the game's own figure, or null. */
	private static @Nullable Legs legs(BakedGeoModel model) {
		return MODELS.computeIfAbsent(model, GeoBalance::find).orElse(null);
	}

	private static Optional<Legs> find(BakedGeoModel model) {
		GeoBone[] leg = new GeoBone[2], shin = new GeoBone[2];
		for (int i = 0; i < 2; i++) {
			for (String name : LEG[i]) {
				if (leg[i] == null) {
					leg[i] = model.getBone(name).orElse(null);
				}
			}
			if (leg[i] == null || !near(leg[i].pivotY(), HIP) || !near(leg[i].pivotZ(), 0.0F) || !near(leg[i].pivotX(), i == 0 ? ASIDE : -ASIDE)) {
				return Optional.empty();
			}
			for (GeoBone bone = leg[i]; bone != null; bone = bone.parent()) {
				if (bone.baseRotX() != 0.0F || bone.baseRotY() != 0.0F || bone.baseRotZ() != 0.0F) {
					return Optional.empty();
				}
			}
			for (GeoBone child : leg[i].children()) {
				if (near(child.pivotY(), KNEE) && near(child.pivotZ(), 0.0F) && near(child.pivotX(), leg[i].pivotX())
					&& child.baseRotX() == 0.0F && child.baseRotY() == 0.0F && child.baseRotZ() == 0.0F) {
					shin[i] = child;
				}
			}
			if (shin[i] == null) {
				return Optional.empty();
			}
		}
		return Optional.of(new Legs(leg, shin));
	}

	private static boolean near(float a, float b) {
		return Math.abs(a - b) <= NEAR;
	}
}
