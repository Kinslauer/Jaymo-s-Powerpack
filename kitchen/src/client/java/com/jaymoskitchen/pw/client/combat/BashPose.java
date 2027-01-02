package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.HitStopClient;
import com.jaymoskitchen.pw.combat.Bash;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A body shoving, bashing or kicking ({@link Bash#MOVE}), drawn so the other side can read it:
 * <ul>
 * <li>A charge: the body turns its weapon shoulder back and settles onto its back foot, the weapon arm drawn back (both hands
 * pulled in to the chest, bare-handed), deeper as it fills.</li>
 * <li>The bash: a lunge forward behind the weapon arm thrust out; the push: both arms shot straight out.</li>
 * <li>The tap's shove: a short lean in, the other arm out (both, bare-handed).</li>
 * <li>The kick: the body leans back as the right leg snaps up and out in front, the arms out for balance.</li>
 * </ul>
 * The trunk leans about the hips over planted feet, and the step a bash takes is seen as a step ({@link TrunkLean}). Every
 * strike starts from nothing and ends at nothing, and a charge let go fades while the blow comes up, so no part of it
 * jumps. In a hit-stop the blow goes on slowly instead of stopping half way out.
 * Set from the move's progress (the parts are lerped toward the pose), on a model that has just animated.
 */
public final class BashPose {
	/**
	 * What the body is doing: the strike (a {@link Bash} kind, or -1) and how much of it shows, a charge's share, whether that
	 * is with bare fists, whether the right hand is the main one, and the trunk.
	 */
	public record Posed(int kind, float strike, float charge, boolean fists, boolean right, TrunkLean trunk) {
	}

	public static final RenderStateDataKey<Posed> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:bash_move");

	/** The charge: how far the body turns its shoulder back and leans back (degrees), and the arm drawn back (radians). */
	private static final float CHARGE_TURN = 22.0F, CHARGE_LEAN = 6.0F, CHARGE_ARM = 0.7F;
	/** The bash and push: how far the body lunges forward (degrees), the thrust of the arm (radians). */
	private static final float LUNGE = 16.0F, THRUST = -1.45F;
	/** The shove's lean in (degrees) and arm (radians). */
	private static final float SHOVE_LEAN = 9.0F, SHOVE_ARM = -1.2F;
	/** The kick: the leg's lift and the lean back (degrees), the arms out (radians). */
	private static final float KICK_LEG = -1.65F, KICK_LEAN = 12.0F, KICK_ARMS = 0.55F;
	/** How long a strike takes to come up, and a charge that's over to go (ticks). */
	private static final float UP = 2.5F, LET_GO = 3.0F;
	/** How fast a strike goes on while a hit-stop holds the body, and how fast it catches up after. */
	private static final float HELD = 0.6F, AFTER = 1.5F;
	/** The longest step drawn, and the least that is one (pixels). */
	private static final float LONGEST = 14.0F, LEAST = 0.4F;
	/** Slower than this a body was standing (the walk's own measure). */
	private static final float STOOD = 0.15F;
	/** How much faster a step goes for someone who was walking already. */
	private static final float HURRY = 1.27F;
	/** So long after a strike began (ticks) its step has left the walk again. */
	private static final float SETTLED = 16.0F;
	/** How much of the lean the head is spared, to go on looking ahead. */
	private static final float LOOK = 0.7F;
	/** A swing begun within so long of a strike (ticks) is the strike's own. */
	private static final float WITH_IT = 4.0F;
	private static final int MOST = 128;

	/** A move under way as it's drawn: its own clock runs slower in a hit-stop. */
	private static final class Course {
		long start = Long.MIN_VALUE / 2;
		int kind = -1, ticks;
		double seen, x, y, z;
		float shown, steppedAt = -1.0F, charge, walked;
		boolean fists;
	}

	private static final Map<Integer, Course> COURSES = new HashMap<>();

	private BashPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Bash.Move move = entity.getAttached(Bash.MOVE);
		Course course = COURSES.get(entity.getId());
		state.setData(KEY, null);
		if (move == null && course == null) {
			return;
		}
		double now = entity.level().getGameTime() + (double) partialTicks;
		if (course == null) {
			if (COURSES.size() > MOST) {
				COURSES.clear();
			}
			course = new Course();
			course.seen = now;
			COURSES.put(entity.getId(), course);
		}
		float passed = Mth.clamp((float) (now - course.seen), 0.0F, 3.0F);
		course.seen = now;
		Vec3 at = entity.getPosition(partialTicks);
		if (move != null && move.charging()) {
			course.fists = move.kind() == Bash.CHARGE_FISTS;
			course.charge = charge(Mth.clamp((float) (now - move.start()) / (Bash.CHARGE_FULL - Bash.CHARGE_MIN), 0.0F, 1.0F));
		} else {
			course.charge = Math.max(0.0F, course.charge - passed / LET_GO);
			if (move != null && move.start() != course.start) {
				float age = (float) (now - move.start());
				course.start = move.start();
				course.ticks = move.ticks();
				course.kind = age < move.ticks() ? move.kind() : -1;
				course.shown = Mth.clamp(age, 0.0F, 1.0F);
				course.steppedAt = -1.0F;
				course.x = at.x;
				course.y = at.y;
				course.z = at.z;
				course.walked = state.walkAnimationSpeed;
				passed = 0.0F;
			}
		}
		float before = course.shown;
		// (the feet may still be on their way when the strike is over; someone who was walking takes that step in their stride)
		float quick = course.walked < STOOD ? 1.0F : HURRY;
		boolean steps = course.steppedAt >= 0.0F && (course.shown - course.steppedAt) * quick < TrunkLean.STEP;
		if (course.kind >= 0 || steps) {
			float pace = HitStopClient.held(entity.getId()) ? HELD : AFTER;
			course.shown = Math.max(course.shown, Math.min((float) (now - course.start), course.shown + passed * pace));
			if (course.shown >= course.ticks) {
				course.kind = -1;
			}
		}
		float since = (float) (now - course.start);
		if (since >= 0.0F && since < SETTLED && course.walked < STOOD && state.walkAnimationSpeed > course.walked) {
			// (thrown from standing, its step is this one: the walk the game starts for having moved would swing the planted feet)
			state.walkAnimationSpeed = Mth.lerp(TrunkLean.smooth(since / (SETTLED * 0.5F) - 1.0F), course.walked, state.walkAnimationSpeed);
		}
		if (course.kind < 0 && course.charge <= 0.0F && !steps) {
			if (move == null && !(since < SETTLED)) {
				COURSES.remove(entity.getId());
			}
			return;
		}
		float strike = course.kind < 0 ? 0.0F : strike(course.shown, course.ticks);
		boolean right = entity.getMainArm() == HumanoidArm.RIGHT;
		float lean = -CHARGE_LEAN * course.charge + switch (course.kind) {
			case Bash.BASH, Bash.PUSH -> LUNGE * strike;
			case Bash.SHOVE, Bash.SHOVE_HANDS -> SHOVE_LEAN * strike;
			case Bash.KICK -> -KICK_LEAN * strike;
			default -> 0.0F;
		};
		TrunkLean trunk = new TrunkLean().set(lean, (right ? CHARGE_TURN : -CHARGE_TURN) * course.charge);
		Minecraft minecraft = Minecraft.getInstance();
		boolean own = entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
		if ((course.kind >= 0 || steps) && !own) {
			// how far it has stepped ahead since (your own body, seen from its eyes, has to stay under them)
			float yaw = state.bodyRot * Mth.DEG_TO_RAD;
			float far = (float) ((at.x - course.x) * -Mth.sin(yaw) + (at.z - course.z) * Mth.cos(yaw)) / (pixel(state) * Math.max(0.01F, entity.getScale()));
			if (far > LEAST && course.steppedAt < 0.0F) {
				course.steppedAt = before;
			}
			if (course.steppedAt >= 0.0F) {
				trunk.step(Mth.clamp(far, 0.0F, LONGEST), (float) (at.y - course.y) * 16.0F, (course.shown - course.steppedAt) * quick);
			}
		}
		state.setData(KEY, new Posed(course.kind, strike, course.charge, course.fists, right, trunk));
	}

	/** A model pixel on the stack (blocks, before the entity's own scale): a player is drawn a little smaller than its model. */
	private static float pixel(LivingEntityRenderState state) {
		return (state instanceof AvatarRenderState ? 0.9375F : 1.0F) / 16.0F;
	}

	/** Whether {@code entity} is throwing one now (not charging): the swing that goes with it is no blow of its weapon. */
	static boolean striking(LivingEntity entity) {
		Bash.Move move = entity.getAttached(Bash.MOVE);
		return move != null && !move.charging() && entity.level().getGameTime() - move.start() < move.ticks();
	}

	/**
	 * Whether the swing of {@code entity}'s hand now is the one that goes with a strike of ours: it can last a little longer than the
	 * strike does (a good deal longer with mining fatigue), and is no blow of its weapon to its very end.
	 */
	static boolean swinging(LivingEntity entity) {
		if (striking(entity)) {
			return true;
		}
		Course course = COURSES.get(entity.getId());
		LivingEntity.SwingDescription swing = course == null ? null : entity.getCurrentSwing();
		// (a blow after it can't begin before half of the strike's own swing is over)
		return swing != null && entity.level().getGameTime() - course.start - entity.getSwingAnimation(1.0F) * swing.durationTicks() < WITH_IT;
	}

	/** How far the right foot (or the left) of a step under way is off the ground (pixels). */
	static float lifted(LivingEntityRenderState state, boolean right) {
		Posed posed = state.getData(KEY);
		return posed == null ? 0.0F : right == posed.right() ? posed.trunk().trailUp : posed.trunk().leadUp;
	}

	/** A strike's weight {@code age} ticks in: brought up, held to its middle, eased out again. */
	static float strike(float age, float ticks) {
		return age < UP ? TrunkLean.smooth(age / UP) : 1.0F - TrunkLean.smooth(2.0F * age / ticks - 1.0F);
	}

	/** A charge's weight: eased in as it fills. */
	private static float charge(float p) {
		return p * (2.0F - p);
	}

	/** After the body has been turned to face its way: the trunk's lean and turn, about its hips. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		Posed posed = state.getData(KEY);
		if (posed != null && state.deathTime <= 0.0F) {
			posed.trunk().rotate(poseStack, pixel(state));
		}
	}

	/** After the model animates: the arms, and the legs under the trunk. */
	public static void applyModel(Model<?> model, Object state) {
		if (com.jaymoskitchen.client.ragdoll.PackRig.of(model)) {
			// a resource pack's own rig (Fresh Animations' golem, wolf...): its parts aren't vanilla's, EMF animates it
			return;
		}
		if (!(state instanceof LivingEntityRenderState living) || living.deathTime > 0.0F) {
			return;
		}
		Posed posed = living.getData(KEY);
		if (posed == null || model instanceof net.minecraft.client.model.HumanoidModel<?> copy && com.jaymoskitchen.pw.client.PosedCopy.of(copy)) {
			return;
		}
		ModelPart root = model.root();
		lay(posed, part(root, "head"), part(root, "right_arm"), part(root, "left_arm"), part(root, "right_leg"), part(root, "left_leg"));
	}

	/** The last thing before the model is drawn: the knees of its step. */
	public static void fold(Model<?> model, Object state) {
		if (!(model instanceof net.minecraft.client.model.HumanoidModel<?> person) || !(state instanceof LivingEntityRenderState living) || living.deathTime > 0.0F) {
			return;
		}
		Posed posed = living.getData(KEY);
		if (posed != null && !com.jaymoskitchen.pw.client.PosedCopy.of(person)) {
			posed.trunk().fold(posed.right() ? person.leftLeg : person.rightLeg, posed.right() ? person.rightLeg : person.leftLeg);
		}
	}

	/** How far the right knee (or the left) of a step under way, or of a finisher, is bent (radians). */
	static float knee(LivingEntityRenderState state, boolean right) {
		com.jaymoskitchen.pw.client.finisher.FinisherPose.Limbs limbs = com.jaymoskitchen.pw.client.finisher.FinisherPose.limbs(state);
		if (limbs != null) {
			return limbs.knee(right);
		}
		Posed posed = state.getData(KEY);
		return posed == null ? 0.0F : right == posed.right() ? posed.trunk().trailKnee : posed.trunk().leadKnee;
	}

	static void lay(Posed posed, @Nullable ModelPart head, @Nullable ModelPart right, @Nullable ModelPart left, @Nullable ModelPart rightLeg,
		@Nullable ModelPart leftLeg) {
		float e = posed.strike(), c = posed.charge();
		if (right != null && left != null) {
			// (a left-hander's is the same the other way round)
			int side = posed.right() ? 1 : -1;
			ModelPart weapon = posed.right() ? right : left, other = posed.right() ? left : right;
			if (c > 0.0F && posed.fists()) {
				arm(weapon, c, -0.7F, -0.35F * side);
				arm(other, c, -0.7F, 0.35F * side);
			} else if (c > 0.0F) {
				arm(weapon, c, CHARGE_ARM, 0.25F * side);
				other.xRot = Mth.lerp(c, other.xRot, -0.5F);
			}
			switch (posed.kind()) {
				case Bash.BASH -> {
					weapon.xRot = Mth.lerp(e, weapon.xRot, THRUST);
					weapon.yRot = Mth.lerp(e, weapon.yRot, 0.1F * side);
					other.xRot = Mth.lerp(e, other.xRot, 0.3F);
				}
				case Bash.PUSH, Bash.SHOVE_HANDS -> {
					float out = posed.kind() == Bash.PUSH ? THRUST : SHOVE_ARM;
					arm(right, e, out, 0.1F);
					arm(left, e, out, -0.1F);
				}
				case Bash.SHOVE -> other.xRot = Mth.lerp(e, other.xRot, SHOVE_ARM);
				case Bash.KICK -> {
					arm(right, e, -0.3F, KICK_ARMS);
					arm(left, e, -0.3F, -KICK_ARMS);
				}
				default -> {
				}
			}
		}
		// (the foot on the weapon's side stands back, so the other one leads)
		if (rightLeg != null) {
			posed.trunk().leg(rightLeg, !posed.right());
		}
		if (leftLeg != null) {
			posed.trunk().leg(leftLeg, posed.right());
		}
		ModelPart kicks = posed.right() ? rightLeg : leftLeg;
		if (posed.kind() == Bash.KICK && kicks != null) {
			kicks.xRot = Mth.lerp(e, kicks.xRot, KICK_LEG);
			kicks.zRot = Mth.lerp(e, kicks.zRot, 0.0F);
		}
		if (head != null) {
			posed.trunk().head(head, LOOK);
		}
	}

	private static void arm(ModelPart arm, float e, float xRot, float zRot) {
		arm.xRot = Mth.lerp(e, arm.xRot, xRot);
		arm.zRot = Mth.lerp(e, arm.zRot, zRot);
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
