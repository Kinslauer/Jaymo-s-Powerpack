package com.jaymospowers.client.combat;

import com.jaymospowers.combat.Bash;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * A body shoving, bashing or kicking ({@link Bash#MOVE}), drawn so the other side can read it:
 * <ul>
 * <li>A charge: the body turns its shoulder back and settles onto its back foot, the weapon arm drawn back (both hands
 * pulled in to the chest, bare-handed), deeper as it fills.</li>
 * <li>The bash: a lunge forward behind the weapon arm thrust out; the push: both arms shot straight out.</li>
 * <li>The tap's shove: a short lean in, one arm out (both, bare-handed).</li>
 * <li>The kick: the body leans back as the right leg snaps up and out in front, the arms out for balance.</li>
 * <li>The blade spin (the Arsenal's Close stance, {@link Bash#PROP}): the weapon arm held straight out in front and turning
 * over and over on itself, so the blade in the hand whirls round like a propeller (Dante's Prop Shredder), the body
 * leaning into it and the other arm back.</li>
 * <li>The stance abilities ({@link com.jaymospowers.combat.StanceAbility}): the duck drops low and leans in under the
 * blow, arms up over the head; the hop tucks both legs, arms out; the brace sets low and wide behind crossed arms; the turn
 * twists the shoulders as the weapon arm sweeps across; the shoulder turns the body side-on and leans in behind it; the
 * wait sinks the weight back, arms low and loose; the answer snaps the weapon arm straight out.</li>
 * </ul>
 * Set from the move's progress (the parts are lerped toward the pose), so laying it twice changes little.
 */
public final class BashPose {
	/** What the body is doing and how far into it (0-1; a charge's fill). */
	public record Posed(int kind, float p) {
	}

	public static final RenderStateDataKey<Posed> KEY = RenderStateDataKey.create(() -> "jaymospowers:bash_move");

	/** The charge: how far the body turns its shoulder back and leans back (degrees), and the arm drawn back (radians). */
	private static final float CHARGE_TURN = 22.0F, CHARGE_LEAN = 6.0F, CHARGE_ARM = 0.7F;
	/** The bash and push: how far the body lunges forward (degrees), the thrust of the arm (radians). */
	private static final float LUNGE = 16.0F, THRUST = -1.45F;
	/** The shove's lean in (degrees) and arm (radians). */
	private static final float SHOVE_LEAN = 9.0F, SHOVE_ARM = -1.2F;
	/** The kick: the leg's lift and the lean back (degrees), the arms out (radians). */
	private static final float KICK_LEG = -1.65F, KICK_LEAN = 12.0F, KICK_ARMS = 0.55F;
	/** The blade spin: the arm out in front (radians), how fast it turns (radians a tick), the lean in (degrees). */
	private static final float PROP_ARM = -1.5F, PROP_TURN = 1.1F, PROP_LEAN = 7.0F;
	/** The duck: the lean in (degrees) and the drop (blocks); the hop's legs tucked (radians). */
	private static final float DUCK_LEAN = 28.0F, DUCK_DROP = 0.3F, HOP_LEGS = -0.9F;
	/** The brace: the lean in and the drop; the turn's twist; the shoulder's side-on turn and lean; the wait's lean back (degrees, blocks). */
	private static final float BRACE_LEAN = 10.0F, BRACE_DROP = 0.12F, TURN_TWIST = 30.0F, SHOULDER_TURN = 35.0F, SHOULDER_LEAN = 18.0F, WAIT_LEAN = 5.0F;

	private BashPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		CleaveMotion.extract(entity, state, partialTicks);
		Bash.Move move = entity.getAttached(Bash.MOVE);
		if (move == null) {
			state.setData(KEY, null);
			return;
		}
		float age = entity.level().getGameTime() - move.start() + partialTicks;
		if (move.charging()) {
			state.setData(KEY, new Posed(move.kind(), Mth.clamp(age / (Bash.CHARGE_FULL - Bash.CHARGE_MIN), 0.0F, 1.0F)));
			return;
		}
		float p = age / move.ticks();
		state.setData(KEY, p >= 0.0F && p < 1.0F ? new Posed(move.kind(), p) : null);
	}

	private static float shove(float p) {
		float t = p < 0.6F ? p / 0.6F : (1.0F - p) / 0.4F;
		return t * t * (3.0F - 2.0F * t);
	}

	private static float strike(float p) {
		float e = p < 0.25F ? p / 0.25F : p < 0.5F ? 1.0F : 1.0F - (p - 0.5F) / 0.5F;
		return e * e * (3.0F - 2.0F * e);
	}

	/** The blade spin's weight: in over its first tenth, held, out over its last tenth. */
	private static float spin(float p) {
		float e = Mth.clamp(Math.min(p / 0.1F, (1.0F - p) / 0.1F), 0.0F, 1.0F);
		return e * e * (3.0F - 2.0F * e);
	}

	/**
	 * How far round the blade has turned for {@code entity}'s spin just now (radians), or {@link Float#NaN} with none: for
	 * first person ({@code FirstPersonCombatStance}), which turns the held weapon itself.
	 */
	public static float propTurn(LivingEntity entity, float partialTicks) {
		Bash.Move move = entity.getAttached(Bash.MOVE);
		if (move == null || move.kind() != Bash.PROP) {
			return Float.NaN;
		}
		float age = entity.level().getGameTime() - move.start() + partialTicks;
		return age < 0.0F || age >= Bash.PROP_TICKS ? Float.NaN : age * PROP_TURN * spin(age / Bash.PROP_TICKS);
	}

	/** How far into its spin the blade is for {@code entity} (0-1 weight), 0 with none. */
	public static float propWeight(LivingEntity entity, float partialTicks) {
		Bash.Move move = entity.getAttached(Bash.MOVE);
		if (move == null || move.kind() != Bash.PROP) {
			return 0.0F;
		}
		float age = entity.level().getGameTime() - move.start() + partialTicks;
		return age < 0.0F || age >= Bash.PROP_TICKS ? 0.0F : spin(age / Bash.PROP_TICKS);
	}

	/** A held stance's weight (the brace, the wait, the duck): in over its first sixth, held, out over its last sixth. */
	private static float hold(float p) {
		float e = Mth.clamp(Math.min(p / 0.16F, (1.0F - p) / 0.16F), 0.0F, 1.0F);
		return e * e * (3.0F - 2.0F * e);
	}

	/** A charge's weight: eased in as it fills. */
	private static float charge(float p) {
		return p * (2.0F - p);
	}

	/** After the body has been turned to face its way: the lean and the turn, about its feet. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		Posed posed = state.getData(KEY);
		if (posed == null || state.deathTime > 0.0F) {
			return;
		}
		switch (posed.kind()) {
			case Bash.CHARGE, Bash.CHARGE_FISTS -> {
				float e = charge(posed.p());
				poseStack.rotateDegrees(Axis.YP, CHARGE_TURN * e);
				poseStack.rotateDegrees(Axis.XP, -CHARGE_LEAN * e);
			}
			case Bash.BASH, Bash.PUSH -> poseStack.rotateDegrees(Axis.XP, LUNGE * strike(posed.p()));
			case Bash.SHOVE, Bash.SHOVE_HANDS -> poseStack.rotateDegrees(Axis.XP, SHOVE_LEAN * shove(posed.p()));
			case Bash.KICK -> poseStack.rotateDegrees(Axis.XP, -KICK_LEAN * strike(posed.p()));
			case Bash.PROP -> poseStack.rotateDegrees(Axis.XP, PROP_LEAN * spin(posed.p()));
			case Bash.DUCK -> {
				float e = hold(posed.p());
				poseStack.translate(0.0F, -DUCK_DROP * e, 0.0F);
				poseStack.rotateDegrees(Axis.XP, DUCK_LEAN * e);
			}
			case Bash.BRACE -> {
				float e = hold(posed.p());
				poseStack.translate(0.0F, -BRACE_DROP * e, 0.0F);
				poseStack.rotateDegrees(Axis.XP, BRACE_LEAN * e);
			}
			case Bash.TURN -> poseStack.rotateDegrees(Axis.YP, -TURN_TWIST * strike(posed.p()));
			case Bash.SHOULDER -> {
				float e = strike(posed.p());
				poseStack.rotateDegrees(Axis.YP, SHOULDER_TURN * e);
				poseStack.rotateDegrees(Axis.XP, SHOULDER_LEAN * e);
			}
			case Bash.WAIT -> poseStack.rotateDegrees(Axis.XP, -WAIT_LEAN * hold(posed.p()));
			case Bash.ANSWER -> poseStack.rotateDegrees(Axis.XP, LUNGE * strike(posed.p()));
			default -> {
			}
		}
	}

	/** After the model animates: the arms and the kicking leg. */
	public static void applyModel(Model<?> model, Object state) {
		if (com.jaymospowers.client.EmfCompat.foreignRig(model)) {
			// a resource pack's own rig (Fresh Animations' golem, wolf...): its parts aren't vanilla's, EMF animates it
			return;
		}
		if (!(state instanceof LivingEntityRenderState living)) {
			return;
		}
		Posed posed = living.getData(KEY);
		if (posed == null && !(living instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState)) {
			return;
		}
		ModelPart root = model.root();
		ModelPart right = part(root, "right_arm");
		ModelPart left = part(root, "left_arm");
		if (right == null || left == null) {
			return;
		}
		CleaveMotion.arm(living, right, left);
		if (posed == null) {
			return;
		}
		switch (posed.kind()) {
			case Bash.CHARGE -> {
				float e = charge(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, CHARGE_ARM);
				right.zRot = Mth.lerp(e, right.zRot, 0.25F);
				left.xRot = Mth.lerp(e, left.xRot, -0.5F);
			}
			case Bash.CHARGE_FISTS -> {
				float e = charge(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, -0.7F);
				left.xRot = Mth.lerp(e, left.xRot, -0.7F);
				right.zRot = Mth.lerp(e, right.zRot, -0.35F);
				left.zRot = Mth.lerp(e, left.zRot, 0.35F);
			}
			case Bash.BASH -> {
				float e = strike(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, THRUST);
				right.yRot = Mth.lerp(e, right.yRot, -0.2F);
				left.xRot = Mth.lerp(e, left.xRot, 0.3F);
			}
			case Bash.PUSH, Bash.SHOVE_HANDS -> {
				float e = posed.kind() == Bash.PUSH ? strike(posed.p()) : shove(posed.p());
				float arm = posed.kind() == Bash.PUSH ? THRUST : SHOVE_ARM;
				right.xRot = Mth.lerp(e, right.xRot, arm);
				left.xRot = Mth.lerp(e, left.xRot, arm);
				right.zRot = Mth.lerp(e, right.zRot, 0.1F);
				left.zRot = Mth.lerp(e, left.zRot, -0.1F);
			}
			case Bash.SHOVE -> {
				float e = shove(posed.p());
				left.xRot = Mth.lerp(e, left.xRot, SHOVE_ARM);
			}
			case Bash.KICK -> {
				float e = strike(posed.p());
				ModelPart leg = part(root, "right_leg");
				ModelPart other = part(root, "left_leg");
				if (leg != null) {
					leg.xRot = Mth.lerp(e, leg.xRot, KICK_LEG);
					leg.zRot = Mth.lerp(e, leg.zRot, 0.0F);
				}
				if (other != null) {
					other.xRot = Mth.lerp(e, other.xRot, 0.2F);
				}
				right.zRot = Mth.lerp(e, right.zRot, KICK_ARMS);
				left.zRot = Mth.lerp(e, left.zRot, -KICK_ARMS);
				right.xRot = Mth.lerp(e, right.xRot, -0.3F);
				left.xRot = Mth.lerp(e, left.xRot, -0.3F);
			}
			case Bash.PROP -> {
				float e = spin(posed.p());
				// (the arm points ahead, so turning it about the model's front-back axis rolls it on itself: the blade whirls)
				right.xRot = Mth.lerp(e, right.xRot, PROP_ARM);
				right.yRot = Mth.lerp(e, right.yRot, 0.0F);
				right.zRot = Mth.lerp(e, right.zRot, 0.0F) + posed.p() * Bash.PROP_TICKS * PROP_TURN * e;
				left.xRot = Mth.lerp(e, left.xRot, 0.4F);
				left.zRot = Mth.lerp(e, left.zRot, -0.35F);
			}
			case Bash.DUCK -> {
				float e = hold(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, -2.4F);
				left.xRot = Mth.lerp(e, left.xRot, -2.4F);
				right.zRot = Mth.lerp(e, right.zRot, -0.3F);
				left.zRot = Mth.lerp(e, left.zRot, 0.3F);
			}
			case Bash.HOP -> {
				float e = strike(posed.p());
				ModelPart leg = part(root, "right_leg");
				ModelPart other = part(root, "left_leg");
				if (leg != null) {
					leg.xRot = Mth.lerp(e, leg.xRot, HOP_LEGS);
				}
				if (other != null) {
					other.xRot = Mth.lerp(e, other.xRot, HOP_LEGS);
				}
				right.zRot = Mth.lerp(e, right.zRot, 0.9F);
				left.zRot = Mth.lerp(e, left.zRot, -0.9F);
			}
			case Bash.BRACE -> {
				float e = hold(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, -1.3F);
				left.xRot = Mth.lerp(e, left.xRot, -1.3F);
				right.yRot = Mth.lerp(e, right.yRot, 0.6F);
				left.yRot = Mth.lerp(e, left.yRot, -0.6F);
				ModelPart leg = part(root, "right_leg");
				ModelPart other = part(root, "left_leg");
				if (leg != null) {
					leg.zRot = Mth.lerp(e, leg.zRot, 0.25F);
				}
				if (other != null) {
					other.zRot = Mth.lerp(e, other.zRot, -0.25F);
				}
			}
			case Bash.TURN -> {
				float e = strike(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, -1.4F);
				right.yRot = Mth.lerp(e, right.yRot, 0.9F * posed.p() - 0.5F);
				left.xRot = Mth.lerp(e, left.xRot, 0.2F);
			}
			case Bash.SHOULDER -> {
				float e = strike(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, -0.5F);
				left.xRot = Mth.lerp(e, left.xRot, -0.5F);
				right.zRot = Mth.lerp(e, right.zRot, -0.2F);
				left.zRot = Mth.lerp(e, left.zRot, 0.2F);
			}
			case Bash.WAIT -> {
				float e = hold(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, -0.35F);
				left.xRot = Mth.lerp(e, left.xRot, -0.2F);
				right.zRot = Mth.lerp(e, right.zRot, 0.1F);
				left.zRot = Mth.lerp(e, left.zRot, -0.1F);
			}
			case Bash.ANSWER -> {
				float e = strike(posed.p());
				right.xRot = Mth.lerp(e, right.xRot, THRUST);
				left.xRot = Mth.lerp(e, left.xRot, 0.3F);
			}
			default -> {
			}
		}
	}

	/** A part on the root, or on its body. */
	private static @Nullable ModelPart part(ModelPart root, String name) {
		if (root.hasChild(name)) {
			return root.getChild(name);
		}
		if (root.hasChild("body")) {
			ModelPart body = root.getChild("body");
			if (body.hasChild(name)) {
				return body.getChild(name);
			}
		}
		return null;
	}
}
