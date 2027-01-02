package com.jaymospowers.client.wounds;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The one being finished while not lying downed (Dege's picks, Execution scenes): taken on their feet (a stealth kill
 * from behind, a standing finisher on one broken onto a knee) or in their sleep. Someone downed has {@code DownedPose}.
 * <ul>
 * <li>On their feet, each blow shows: a blade or a shot folds them over it, a blunt blow staggers them, and a hand over
 * the mouth has them struggle in the hold, pulled back into it (ExecutionReact's timings, the same as someone downed).</li>
 * <li>A stealth kill on their feet: after the blow they slump back against you, sagging as their knees go, and their
 * body falls back at your feet as they die ({@code Finishers#dies}).</li>
 * <li>Held from behind for questioning (the choke hold): pulled back into it and fighting it, all the while.</li>
 * <li>Asleep: one jerk under the blow, then still.</li>
 * <li>Held up off its feet by a mob tearing its head off ({@code MobExecutions}' tear): fighting the grip, as in a hold.</li>
 * </ul>
 * Worked on the whole body about its feet, so any mob shows it; anything with a head and arms moves them too.
 */
public final class VictimPose {
	/**
	 * This frame of it: the blow's reaction (null asleep), the slump back (0-1), the sleeper's jerk (0-1), where the
	 * executioner is (degrees round from straight behind them), the body's height (blocks), and its id.
	 */
	public record Victim(ExecutionReact.@Nullable React react, float slump, float jerk, float toward, float height, int id, float threw) {
		Victim(ExecutionReact.@Nullable React react, float slump, float jerk, float toward, float height, int id) {
			this(react, slump, jerk, toward, height, id, -1.0F);
		}
	}

	/** (Andy, 2026-12-17) Throwing off one who took them on their feet: the lean back into it (degrees) and the elbows driven back (radians). */
	static final float THROW_LEAN = 10.0F, THROW_TWIST = 14.0F, THROW_ELBOWS = 1.1F;

	public static final RenderStateDataKey<Victim> KEY = RenderStateDataKey.create(() -> "jaymospowers:finisher_victim");

	/** A blade or a shot folds them forward, a blunt blow rolls them aside (degrees). */
	static final float FOLD = 12.0F, STAGGER_FOLD = 6.0F, STAGGER_ROLL = 12.0F;
	/** How long a blow takes to drive them over (ticks): at once, they'd jump there in one frame. */
	static final float LAND_TICKS = 2.0F;
	/** How far out from the middle the feet stand, of the body's width, and how far ahead and behind they reach (blocks, full-sized). */
	static final float FEET_OUT = 0.42F, FEET_LONG = 0.125F;
	/** In a hold: pulled back into it, and the twist of fighting it (degrees). */
	static final float HELD_LEAN = 8.0F, HELD_TWIST = 8.0F;
	/** Slumped back against you: how far they lean into you (degrees) and sink as the knees go (blocks, full-sized). */
	static final float SLUMP_LEAN = 24.0F, SLUMP_SINK = 0.3F;
	/** A sleeper's jerk: how far it tips and lifts (degrees, blocks). */
	static final float JERK_TIP = 5.0F, JERK_LIFT = 0.05F;
	/** The head and arms (radians): a fold drops the head and pulls the arms in; a stagger throws them out. */
	static final float HEAD_DROP = 0.45F, ARMS_IN = 0.5F, ARMS_OUT = 0.6F;
	/** Struggling in a hold: the hands up at it and how far they claw at it; the slump's head back and arms let hang. */
	static final float HANDS_UP = 1.9F, HANDS_IN = 0.35F, CLAW = 0.25F, HEAD_BACK = 0.5F, ARMS_HANG = 0.15F;

	private VictimPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		Victim victim = of(entity, state, partialTicks);
		state.setData(KEY, victim);
		if (victim != null && victim.react() != null) {
			// held where they stand: the game swings the legs of anyone hurt as if they ran, and the feet slid
			state.walkAnimationSpeed = 0.0F;
		}
	}

	private static @Nullable Victim of(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (Downed.isDowned(entity) || !entity.isAlive()) {
			return null;
		}
		Float threw = ThrowOffPose.of(entity, partialTicks);
		if (threw != null) {
			// (Andy, 2026-12-17) taken on their feet and thrown it off: an elbow back and a heave out of the hold
			return new Victim(null, 0.0F, 0.0F, 0.0F, entity.getDimensions(Pose.STANDING).height(), entity.getId(), threw);
		}
		ExecutionReact.React hoisted = ExecutionReact.hoisted(entity, partialTicks);
		if (hoisted != null) {
			// (taken on its feet by a mob tearing its head off, MobExecutions: held up in its fists and fighting the grip)
			return new Victim(hoisted, 0.0F, 0.0F, 0.0F, entity.getDimensions(Pose.STANDING).height(), entity.getId());
		}
		long now = entity.level().getGameTime();
		for (Player player : entity.level().players()) {
			Finishers.Finish finish = Finishers.of(player);
			if (finish == null || finish.target() != entity.getId()) {
				continue;
			}
			Finishers.Kind kind = finish.type();
			float t = finish.at(now, partialTicks);
			float since = t - kind.kill();
			float height = entity.getDimensions(Pose.STANDING).height();
			if (kind.sleeper()) {
				float jerk = since < 0.0F || since > Finishers.JERK_TICKS ? 0.0F : Mth.sin(Mth.PI * since / Finishers.JERK_TICKS);
				return jerk <= 0.0F ? null : new Victim(null, 0.0F, jerk, 0.0F, height, entity.getId());
			}
			ExecutionReact.Blow blow = blow(kind);
			if (blow == null) {
				return null;
			}
			float slump = kind.settle() > 0 && since > 0.0F ? PoseBlend.smooth(Mth.clamp(since / kind.settle(), 0.0F, 1.0F)) : 0.0F;
			double dx = player.getX() - entity.getX(), dz = player.getZ() - entity.getZ();
			float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
			float toward = Mth.wrapDegrees(yaw - state.bodyRot - 180.0F);
			return new Victim(ExecutionReact.react(blow, kind.beats, t, false), slump, 0.0F, toward, height, entity.getId());
		}
		return null;
	}

	/** How a move's blows land on one on their feet; null for the moves with their own scene, or none to show. */
	private static ExecutionReact.@Nullable Blow blow(Finishers.Kind kind) {
		if (kind == Finishers.Kind.Q_CHOKE) {
			// (2026-12-13) held from behind for questioning: pulled back into the hold, hands up at it, the whole talk long
			return ExecutionReact.Blow.CHOKE;
		}
		if (kind.drop() || kind.questioning()) {
			return null;
		}
		return switch (kind) {
			case S_BLADE -> ExecutionReact.Blow.STAB;
			case S_BLUNT -> ExecutionReact.Blow.CRUSH;
			case S_SNAP, KO_CHOKE -> ExecutionReact.Blow.CHOKE;
			default -> switch (kind.strike) {
				case CUT -> ExecutionReact.Blow.CUT;
				case STAB, PIERCE -> ExecutionReact.Blow.STAB;
				case CRUSH -> ExecutionReact.Blow.CRUSH;
				case SHOT, BOLT, BLAST -> ExecutionReact.Blow.SHOT;
				case SNAP -> ExecutionReact.Blow.CHOKE;
				case KI, POWER, HOLD, SILENT, SCENE -> null;
			};
		};
	}

	/** After the body has been turned to face its way: the whole body, about its feet. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		Victim v = state.getData(KEY);
		if (v == null || state.deathTime > 0.0F) {
			return;
		}
		float size = v.height() / ExecutionReact.FULL_HEIGHT;
		if (v.threw() >= 0.0F) {
			float out = Math.max(0.0F, ThrowOffPose.stroke(v.threw())) * ThrowOffPose.weight(v.threw());
			poseStack.rotateDegrees(Axis.YP, ((v.id() & 1) == 0 ? 1.0F : -1.0F) * THROW_TWIST * out);
			poseStack.rotateDegrees(Axis.XP, THROW_LEAN * out);
			return;
		}
		if (v.jerk() > 0.0F) {
			poseStack.translate(0.0F, JERK_LIFT * v.jerk() * size, 0.0F);
			poseStack.rotateDegrees(Axis.XP, JERK_TIP * v.jerk());
			return;
		}
		if (v.slump() > 0.0F) {
			// back into you, wherever you stand round them (+X tips back onto the heels; turned your way first)
			poseStack.translate(0.0F, -SLUMP_SINK * v.slump() * size, 0.0F);
			poseStack.rotateDegrees(Axis.YP, -v.toward());
			poseStack.rotateDegrees(Axis.XP, SLUMP_LEAN * v.slump());
			poseStack.rotateDegrees(Axis.YP, v.toward());
		}
		ExecutionReact.React r = v.react();
		if (r == null) {
			return;
		}
		float jolt = jolt(r);
		switch (r.blow()) {
			case STAB, CUT, SHOT -> {
				poseStack.translate(0.0F, clear(state, size, FOLD * jolt, 0.0F), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -FOLD * jolt);
			}
			case CRUSH -> {
				float ring = r.since() < 0.0F ? 0.0F : Mth.cos(r.since() * ExecutionReact.CRUSH_RING);
				float roll = STAGGER_ROLL * jolt * ring;
				poseStack.translate(0.0F, clear(state, size, STAGGER_FOLD * jolt, roll), 0.0F);
				poseStack.rotateDegrees(Axis.XP, -STAGGER_FOLD * jolt);
				poseStack.rotateDegrees(Axis.ZP, ((v.id() & 1) == 0 ? 1.0F : -1.0F) * roll);
			}
			case CHOKE -> {
				float struggle = ExecutionReact.struggle(r) * (1.0F - v.slump());
				poseStack.rotateDegrees(Axis.XP, HELD_LEAN * struggle);
				poseStack.rotateDegrees(Axis.YP, HELD_TWIST * struggle * Mth.sin(r.begun() * ExecutionReact.STRUGGLE_RATE));
			}
		}
	}

	/** The shock of the blow that landed (0-1): coming on over {@link #LAND_TICKS}, then dying away. */
	private static float jolt(ExecutionReact.React r) {
		return ExecutionReact.jolt(r) * PoseBlend.smooth(Mth.clamp(r.since() / LAND_TICKS, 0.0F, 1.0F));
	}

	/** How far a body tipped this far (degrees) is lifted (blocks) so that it rocks on the edge of its feet, not through the ground. */
	private static float clear(LivingEntityRenderState state, float size, float fold, float roll) {
		float out = FEET_OUT * state.boundingBoxWidth / Math.max(0.05F, state.scale);
		return out * Mth.sin(Math.abs(roll) * Mth.DEG_TO_RAD) + FEET_LONG * size * Mth.sin(Math.abs(fold) * Mth.DEG_TO_RAD);
	}

	/** After the model animates: the head and arms, on anything that has them. */
	public static void applyModel(Model<?> model, Object state) {
		if (com.jaymospowers.client.EmfCompat.foreignRig(model) || !(state instanceof LivingEntityRenderState living)) {
			return;
		}
		Victim v = living.getData(KEY);
		if (v == null) {
			return;
		}
		ModelPart root = model.root();
		ModelPart head = part(root, "head"), right = part(root, "right_arm"), left = part(root, "left_arm");
		if (head == null) {
			return;
		}
		if (v.threw() >= 0.0F) {
			float s = ThrowOffPose.stroke(v.threw()), w = ThrowOffPose.weight(v.threw());
			// the elbows drawn forward, then driven back into whoever held them
			float elbows = (s < 0.0F ? -0.5F * -s : THROW_ELBOWS * s) * w;
			if (right != null && left != null) {
				right.xRot += elbows;
				left.xRot += elbows;
				right.zRot += 0.3F * w;
				left.zRot -= 0.3F * w;
			}
			head.xRot -= 0.25F * w;
			return;
		}
		if (v.jerk() > 0.0F) {
			head.xRot -= 0.15F * v.jerk();
			if (right != null && left != null) {
				right.xRot -= 0.25F * v.jerk();
				left.xRot -= 0.25F * v.jerk();
			}
			return;
		}
		ExecutionReact.React r = v.react();
		float jolt = r == null ? 0.0F : jolt(r);
		float slump = v.slump();
		if (r != null && r.blow() == ExecutionReact.Blow.CHOKE) {
			// the hands up at the hold, clawing at it, falling away as they slump
			float struggle = Math.max(ExecutionReact.struggle(r), 0.6F) * (1.0F - slump);
			float claw = CLAW * Mth.sin(r.begun() * ExecutionReact.STRUGGLE_RATE * 1.7F);
			if (right != null) {
				right.xRot = Mth.lerp(struggle, right.xRot, -HANDS_UP + claw);
				right.zRot = Mth.lerp(struggle, right.zRot, -HANDS_IN);
			}
			if (left != null) {
				left.xRot = Mth.lerp(struggle, left.xRot, -HANDS_UP - claw);
				left.zRot = Mth.lerp(struggle, left.zRot, HANDS_IN);
			}
			head.xRot -= 0.3F * struggle;
			// (held up for a tear: the neck drawn up out of the shoulders at each wrench)
			head.y -= ExecutionReact.NECK_DRAW * ExecutionReact.neck(r);
		} else if (r != null && r.blow() == ExecutionReact.Blow.CRUSH) {
			head.xRot += HEAD_DROP * jolt;
			if (right != null && left != null) {
				right.zRot += ARMS_OUT * jolt;
				left.zRot -= ARMS_OUT * jolt;
			}
		} else if (r != null) {
			head.xRot += HEAD_DROP * jolt;
			if (right != null && left != null) {
				right.xRot -= ARMS_IN * jolt;
				left.xRot -= ARMS_IN * jolt;
			}
		}
		if (slump > 0.0F) {
			// gone slack against you: the head back, the arms hanging loose
			head.xRot = Mth.lerp(slump, head.xRot, -HEAD_BACK);
			if (right != null && left != null) {
				right.xRot = Mth.lerp(slump, right.xRot, 0.0F);
				right.zRot = Mth.lerp(slump, right.zRot, ARMS_HANG);
				left.xRot = Mth.lerp(slump, left.xRot, 0.0F);
				left.zRot = Mth.lerp(slump, left.zRot, -ARMS_HANG);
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
