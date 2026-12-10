package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.core.Meditate;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a sitting player looks (see {@link Meditate}), drawn for everyone, as in Jaymo's Powers: they sit down on the
 * ground, legs folded out to the sides, hands resting on the knees, head a little bowed, breathing slowly. Powers'
 * shadowboxing, its sits from the knee and Take a Seat's poses are left out of Kitchen.
 *
 * <p>(0.19.67) Sitting has {@link Meditate#POSES} ways each, on the ground (cross-legged, knees up, leaning back on the
 * hands) and on a seat (upright, legs crossed, slouched), changed with the Sit key. On a seat the body keeps the seat's
 * way and the head turns within {@link #SEAT_LOOK}. What's in the main hand changes the arms: a book held open to read,
 * a cup (anything drunk) raised, a sword across the lap.
 */
public final class MeditatePose {
	/** How long sitting down (or settling into the stance) takes, in ticks. */
	static final float SETTLE = 12.0F;
	/** Our own ways of sitting, each place (Take a Seat's, which replace them, have up to {@link Meditate#POSES}). */
	static final int OWN_POSES = 3;
	/** Sitting: how far the body sinks (blocks), so the hips rest on the ground. */
	static final float SIT_SINK = 0.62F;
	/** (0.19.67) On a seat, how far the head may turn from the seat's way (degrees). */
	static final float SEAT_LOOK = 80.0F;
	/** (0.19.67) What's in the main hand while sitting. */
	static final int EMPTY = 0, BOOK = 1, CUP = 2, BLADE = 3;
	/**
	 * {@code time}: ticks since they began; {@code kind}: {@link Meditate#MEDITATING}...; {@code frame}: the shadowboxing pose;
	 * (0.19.67) {@code pose}: which way they sit; {@code seated}: on a seat; {@code held}: {@link #EMPTY}, {@link #BOOK}...
	 */
	public record State(float time, int kind, float[] frame, int pose, boolean seated, int held, float kneel, Object style,
		boolean offFree) {
	}

	/**
	 * How far onto the knee each body was when its sit began (the sit's start, game time, and 0 to 1), so the sit blends out
	 * of the kneel ({@code kneel} on {@link State}).
	 */
	private record Start(long since, float kneel) {
	}

	private static final Int2ObjectOpenHashMap<Start> STARTS = new Int2ObjectOpenHashMap<>();

	/** How much of the kneel a sit from the knee still shows (1 as it starts, 0 once settled). */
	static float kneelLeft(State m) {
		return m.kneel() * (1.0F - settle(m.time()));
	}

	public static final RenderStateDataKey<State> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:meditate");

	/** The hips, in model units: the tip pivots here. */
	private static final Vector3f HIP = new Vector3f(0.0F, 12.0F, 0.0F);

	private MeditatePose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		Meditate.State meditating = entity instanceof Player player ? Meditate.of(player) : null;
		if (meditating == null) {
			STARTS.remove(entity.getId());
			state.setData(KEY, null);
			return;
		}
		long ticks = Math.max(0L, entity.level().getGameTime() - meditating.since());
		float time = ticks + partialTicks;
		float[] frame = null;
		int held = EMPTY;
		if (meditating.kind() == Meditate.MEDITATING) {
			held = held(entity.getMainHandItem());
			if (meditating.seated()) {
				// the body keeps the seat's way; the head looks about within reason
				float head = state.bodyRot + state.yRot;
				state.bodyRot = meditating.seatYaw();
				state.yRot = KMth.clamp(Mth.wrapDegrees(head - meditating.seatYaw()), -SEAT_LOOK, SEAT_LOOK);
			}
		}
		// a sit begun on the knee starts from it (as far down as the knee was last drawn)
		Start start = STARTS.get(entity.getId());
		if (start == null || start.since() != meditating.since()) {
			start = new Start(meditating.since(), 0.0F);
			STARTS.put(entity.getId(), start);
		}
		float kneel = time < SETTLE ? start.kneel() : 0.0F;
		Object style = null;
		state.setData(KEY, new State(time, meditating.kind(), frame, meditating.pose(), meditating.seated(), held, kneel, style,
			entity.getOffhandItem().isEmpty()));
	}

	private static int held(ItemStack stack) {
		if (stack.isEmpty()) {
			return EMPTY;
		}
		if (stack.is(ItemTags.BOOKSHELF_BOOKS)) {
			return BOOK;
		}
		if (stack.getUseAnimation() == ItemUseAnimation.DRINK) {
			return CUP;
		}
		return stack.is(ItemTags.SWORDS) ? BLADE : EMPTY;
	}

	/** Down onto the ground. */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		State m = state.getData(KEY);
		if (m == null || state.deathTime > 0.0F) {
			return;
		}
		float in = settle(m.time());
		float breath = 0.012F * Mth.sin(m.time() * 0.12F);
		poseStack.translate(0.0F, -SIT_SINK * in + breath * in, 0.0F);
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		State m = state.getData(KEY);
		if (m == null) {
			return;
		}
		float in = settle(m.time());
		sit(h, m, state.mainArm == HumanoidArm.RIGHT, in);
	}

	/**
	 * Sitting, slow breaths. On the ground: cross-legged with the hands on the knees, knees up with the arms round them,
	 * or leaning back on the hands. On a seat: upright, legs crossed, or slouched. Then the main hand's item.
	 */
	private static void sit(HumanoidModel<?> h, State m, boolean rightHanded, float in) {
		float breath = Mth.sin(m.time() * 0.12F);
		float lean = 0.0F;
		float headX = 0.25F;
		int pose = Math.floorMod(m.pose(), OWN_POSES);
		if (!m.seated()) {
			if (pose == 0) {
				// thighs out to the sides along the ground; the shins fold back across in front (bendKnees)
				blend(h.rightLeg, -1.5F, 0.9F, 0.0F, in);
				blend(h.leftLeg, -1.5F, -0.9F, 0.0F, in);
				blend(h.rightArm, -0.75F, 0.25F, 0.2F, in);
				blend(h.leftArm, -0.75F, -0.25F, -0.2F, in);
			} else if (pose == 1) {
				// knees drawn up together, the shins back down to the feet flat in front (bendKnees)
				blend(h.rightLeg, -2.3F, 0.08F, 0.0F, in);
				blend(h.leftLeg, -2.3F, -0.08F, 0.0F, in);
				blend(h.rightArm, -1.0F, -0.35F, 0.0F, in);
				blend(h.leftArm, -1.0F, 0.35F, 0.0F, in);
				headX = 0.35F;
			} else {
				blend(h.rightLeg, -1.5F, 0.12F, 0.0F, in);
				blend(h.leftLeg, -1.5F, -0.12F, 0.0F, in);
				blend(h.rightArm, 0.55F, 0.0F, 0.25F, in);
				blend(h.leftArm, 0.55F, 0.0F, -0.25F, in);
				lean = -0.35F;
				headX = -0.1F;
			}
		} else if (pose == 0) {
			// thighs along the seat, knees together, shins hanging down (bendKnees)
			blend(h.rightLeg, -1.5F, 0.04F, 0.0F, in);
			blend(h.leftLeg, -1.5F, -0.04F, 0.0F, in);
			blend(h.rightArm, -0.55F, 0.05F, 0.05F, in);
			blend(h.leftArm, -0.55F, -0.05F, -0.05F, in);
			headX = 0.05F;
		} else if (pose == 1) {
			// the right leg over the left
			blend(h.rightLeg, -1.95F, -0.35F, 0.0F, in);
			blend(h.leftLeg, -1.5F, 0.0F, 0.0F, in);
			blend(h.rightArm, -0.75F, -0.25F, 0.0F, in);
			blend(h.leftArm, -0.45F, 0.35F, 0.0F, in);
			headX = 0.05F;
		} else {
			blend(h.rightLeg, -1.4F, 0.2F, 0.0F, in);
			blend(h.leftLeg, -1.4F, -0.2F, 0.0F, in);
			blend(h.rightArm, -0.15F, 0.0F, 0.2F, in);
			blend(h.leftArm, -0.15F, 0.0F, -0.2F, in);
			lean = -0.25F;
			headX = 0.1F;
		}
		ModelPart main = rightHanded ? h.rightArm : h.leftArm;
		ModelPart other = rightHanded ? h.leftArm : h.rightArm;
		switch (m.held()) {
			case BOOK -> {
				// held open before the chest, head bowed to read
				arm(main, -1.05F, 0.3F, 0.0F, rightHanded, in);
				arm(other, -1.05F, 0.3F, 0.0F, !rightHanded, in);
				headX = 0.5F;
			}
			case CUP -> arm(main, -1.35F, 0.35F, 0.0F, rightHanded, in);
			case BLADE -> {
				// the blade laid across the lap, the other hand resting on it
				arm(main, -0.35F, 1.2F, 0.0F, rightHanded, in);
				arm(other, -0.4F, 0.6F, 0.0F, !rightHanded, in);
			}
			default -> {
			}
		}
		blend(h.body, 0.04F * breath, 0.0F, 0.0F, in);
		h.head.xRot = Mth.lerp(in, h.head.xRot, headX + 0.03F * breath);
		if (!m.seated()) {
			h.head.yRot = Mth.lerp(in, h.head.yRot, 0.0F);
		}
		tip(h, lean * in, 0.0F);
	}

	/**
	 * (0.20.38) The knees, bent for each way of sitting (radians: right, left; Andy: "the knees should bend"): {@code
	 * [seated ? 1 : 0][pose]}. On the ground cross-legged the shins fold sideways, back across in front; knees up and on
	 * a seat they fold down at the knee. Leaning back on the hands keeps the legs straight.
	 */
	private static final float[][][] KNEES = {
		{{-2.6F, 2.6F}, {2.05F, 2.05F}, {0.0F, 0.0F}},
		{{1.45F, 1.45F}, {1.35F, 1.55F}, {0.9F, 0.9F}}};

	/**
	 * (0.20.38) Right before the model is drawn (after {@link #applyModel}): a sitter's knees bent for this one draw
	 * ({@link KneeBend#restore} once it's drawn).
	 */
	public static void bendKnees(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		State m = state.getData(KEY);
		if (m == null || m.kind() != Meditate.MEDITATING) {
			return;
		}
		float in = settle(m.time());
		int pose = Math.floorMod(m.pose(), OWN_POSES);
		float[] knees = KNEES[m.seated() ? 1 : 0][pose];
		// cross-legged folds across (the right shin toward the left, the left toward the right); the rest at the knee
		boolean sideways = !m.seated() && pose == 0;
		// begun on the knee: from the kneel's knees (the front one bent up, the back shin flat behind)
		float right = 0.0F, left = 0.0F;
		if (!sideways) {
			KneeBend.bend(h.rightLeg, Mth.lerp(in, right, knees[0]), KneeBend.KNEE, false);
			KneeBend.bend(h.leftLeg, Mth.lerp(in, left, knees[1]), KneeBend.KNEE, false);
		} else if (m.kneel() > 0.0F && in < 0.5F) {
			// a knee can't fold both ways in one draw: the kneel's straighten out first, then the shins fold across
			KneeBend.bend(h.rightLeg, right * (1.0F - 2.0F * in), KneeBend.KNEE, false);
			KneeBend.bend(h.leftLeg, left * (1.0F - 2.0F * in), KneeBend.KNEE, false);
		} else {
			float k = m.kneel() > 0.0F ? 2.0F * in - 1.0F : in;
			KneeBend.bend(h.rightLeg, knees[0] * k, KneeBend.KNEE, true);
			KneeBend.bend(h.leftLeg, knees[1] * k, KneeBend.KNEE, true);
		}
	}

	/** An arm's pose with its turn toward the middle of the body ({@code inward}) and out to the side ({@code out}), either arm. */
	private static void arm(ModelPart arm, float x, float inward, float out, boolean right, float in) {
		blend(arm, x, right ? -inward : inward, right ? out : -out, in);
	}

	/** The frame's blow; heavy gravity sinks the stance and shakes every blow. */
	/** Tips the upper body over at the hip (radians: x forward, z over to the left). */
	private static void tip(HumanoidModel<?> h, float x, float z) {
		if (Math.abs(x) < 1.0E-4F && Math.abs(z) < 1.0E-4F) {
			return;
		}
		Quaternionf tip = new Quaternionf().rotationZYX(z, 0.0F, x);
		Vector3f at = new Vector3f();
		Vector3f angles = new Vector3f();
		for (ModelPart part : new ModelPart[] {h.body, h.head, h.rightArm, h.leftArm}) {
			tip.transform(at.set(part.x, part.y, part.z).sub(HIP)).add(HIP);
			part.x = at.x;
			part.y = at.y;
			part.z = at.z;
			new Quaternionf(tip).mul(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot)).getEulerAnglesZYX(angles);
			part.xRot = angles.x;
			part.yRot = angles.y;
			part.zRot = angles.z;
		}
	}

	private static float smooth(float t) {
		t = KMth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	private static float settle(float time) {
		return smooth(time / SETTLE);
	}

	private static void blend(ModelPart part, float x, float y, float z, float k) {
		part.xRot = Mth.lerp(k, part.xRot, x);
		part.yRot = Mth.lerp(k, part.yRot, y);
		part.zRot = Mth.lerp(k, part.zRot, z);
	}
}
