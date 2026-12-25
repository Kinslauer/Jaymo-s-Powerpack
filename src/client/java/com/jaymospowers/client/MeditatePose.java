package com.jaymospowers.client;

import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Shadowbox;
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
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a meditating player looks (see {@link Meditate}), drawn for everyone. Meditating: they sit down on the ground,
 * legs folded out to the sides, hands resting on the knees, head a little bowed, breathing slowly. A Z Fighter or a
 * Gravity user shadowboxes instead: a fighting stance, bouncing on the feet, running through combos ({@link Shadowbox}).
 * The basic one ends in a high kick with the body tipped over at the hip, then next time round in a side kick (turned
 * side-on, leaning away); six more combos come with unlocked abilities. Under heavy gravity the stance sinks lower and
 * every blow trembles.
 *
 * <p>(0.19.67) Sitting has {@link Meditate#POSES} ways each, on the ground (cross-legged, knees up, leaning back on the
 * hands) and on a seat (upright, legs crossed, slouched), changed with the Sit key. On a seat the body keeps the seat's
 * way and the head turns within {@link #SEAT_LOOK}. What's in the main hand changes the arms: a book held open to read,
 * a cup (anything drunk) raised, a sword across the lap.
 *
 * <p>Andy: "using the sit key while kneeling, should smoothly transition between the animations". A sit that starts on
 * the knee (CrouchPose's) starts from the kneel itself, as far onto the knee as it was drawn: the legs, the arms with what
 * they hold, the knees, the lean and the height all blend from the kneel into the sit over {@link #SETTLE} ticks, where
 * they used to snap to standing first.
 *
 * <p>(Andy, 2026-12-17: "rework all the sit animations", picks on the sit page) Our own poses are back on the ground (Take
 * a Seat keeps seats, fences, beds and fires): four each, on the ground (cross-legged, knees up with the arms round them,
 * leaning back on the hands, legs tucked to one side) and on a seat (upright, legs crossed, slouched, leaning forward with
 * the elbows on the knees). Sitting down lowers the hips over half a second with a hand put down to the floor, and
 * getting up pushes off it the same way ({@link #RISE}); sat, a small move comes every few seconds (a weight shift, a
 * glance about, a neck stretch, a deep breath). Meditation ({@code Meditate.MEDITATING}) has one pose only: cross-legged,
 * back straight, hands on the knees, head bowed, eyes closed (PlayerFaces), slow deep breaths; seiza with a katana.
 */
public final class MeditatePose {
	/** How long sitting down (or settling into the stance) takes, in ticks. */
	static final float SETTLE = 10.0F;
	/** (2026-12-17) How long getting up takes, pushing off the floor (ticks); moving, jumping or a hit cuts it short. */
	static final float RISE = 10.0F;
	/** Our own ways of sitting, each place (2026-12-17: all {@link Meditate#POSES} of them). */
	static final int OWN_POSES = 4;
	/** (2026-12-17) A small move while sat, one in so many ticks, and how long each takes (ticks). */
	static final float IDLE_EVERY = 90.0F, IDLE_TAKES = 36.0F;
	/** (2026-12-17) Eye height above the hips, sat (blocks): how far a lean lowers the eyes ({@link #eyeDrop}). */
	static final float HIPS_TO_EYES = 0.87F;
	/** Sitting: how far the body sinks (blocks), so the hips rest on the ground. */
	static final float SIT_SINK = 0.62F;
	/** (0.19.67) On a seat, how far the head may turn from the seat's way (degrees). */
	static final float SEAT_LOOK = 80.0F;
	/** (0.19.67) What's in the main hand while sitting. */
	static final int EMPTY = 0, BOOK = 1, CUP = 2, BLADE = 3, KATANA = 4;
	/**
	 * Kinslauer (2026-12-12, second katana page): on the ground with a katana in hand, the sit is seiza: on the knees, sat
	 * back on the heels, the shins flat under the thighs and the hands on them ({@code Meditate.seiza}), not as far down.
	 */
	static final float SEIZA_SINK = 0.38F, SEIZA_KNEE = 2.9F;
	/** Shadowboxing: the heavy stance's sink. */
	static final float HEAVY_SINK = 0.12F;

	/**
	 * {@code time}: ticks since they began; {@code kind}: {@link Meditate#MEDITATING}...; {@code frame}: the shadowboxing pose;
	 * (0.19.67) {@code pose}: which way they sit; {@code seated}: on a seat; {@code held}: {@link #EMPTY}, {@link #BOOK}...
	 */
	public record State(float time, int kind, float[] frame, int pose, boolean seated, int held, float kneel, CrouchPose.Style style,
		boolean offFree, float in, int id) {
		/** (2026-12-17) A sit of either kind (a plain sit or meditation), not a shadowbox. */
		boolean sat() {
			return kind == Meditate.SITTING || kind == Meditate.MEDITATING;
		}

		boolean meditating() {
			return kind == Meditate.MEDITATING;
		}
	}

	/** (2026-12-17) The last sit drawn on each body, and a getting-up from it (the sit, and when it ended, game time). */
	private record Rise(State last, long ended) {
	}

	private static final Int2ObjectOpenHashMap<State> SHOWN = new Int2ObjectOpenHashMap<>();
	private static final Int2ObjectOpenHashMap<Rise> RISES = new Int2ObjectOpenHashMap<>();

	/**
	 * How far onto the knee each body was when its sit began (the sit's start, game time, and 0 to 1), so the sit blends out
	 * of the kneel ({@code kneel} on {@link State}).
	 */
	private record Start(long since, float kneel) {
	}

	private static final Int2ObjectOpenHashMap<Start> STARTS = new Int2ObjectOpenHashMap<>();

	/** How much of the kneel a sit from the knee still shows (1 as it starts, 0 once settled). */
	static float kneelLeft(State m) {
		return m.kneel() * (1.0F - m.in());
	}

	public static final RenderStateDataKey<State> KEY = RenderStateDataKey.create(() -> "jaymospowers:meditate");

	// frame slots: right arm x y z, left arm x y z, right leg x z, left leg x z, waist twist (y), tip at the hip (x: + forward,
	// z: + over to the left), whole-body turn (turns, + brings the right side forward), how much the head keeps facing ahead
	private static final int RAX = 0, RAY = 1, RAZ = 2, LAX = 3, LAY = 4, LAZ = 5, RLX = 6, RLZ = 7, LLX = 8, LLZ = 9, BY = 10, TX = 11,
		TZ = 12, TURN = 13, HOLD = 14, SLOTS = 15;

	/** Fists up before the chin, elbows in, left foot forward, knees soft. */
	private static final float[] STANCE = {-1.35F, -0.45F, 0.0F, -1.35F, 0.45F, 0.0F, 0.3F, 0.1F, -0.3F, -0.1F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F};
	/** Shares of a move: wound up, struck (the blow lands just before), held. Then back to the stance. */
	private static final float WOUND = 0.3F, STRUCK = 0.5F, HELD = 0.72F;
	/** The hips, in model units: the tip pivots here. */
	private static final Vector3f HIP = new Vector3f(0.0F, 12.0F, 0.0F);

	/** Each move's wind-up and strike, as changes from the stance (slot, value pairs). */
	private static final Map<Shadowbox.Move, float[][]> MOVES = new EnumMap<>(Shadowbox.Move.class);

	static {
		move(Shadowbox.Move.JAB,
			new float[] {LAX, -1.2F, LAY, 0.55F, BY, 0.15F},
			new float[] {LAX, -1.62F, LAY, 0.08F, BY, 0.45F, LLX, -0.4F});
		move(Shadowbox.Move.CROSS,
			new float[] {RAX, -1.1F, RAY, -0.3F, BY, 0.3F},
			new float[] {RAX, -1.62F, RAY, -0.05F, BY, -0.55F, RLX, 0.45F});
		move(Shadowbox.Move.LEAD_HOOK,
			new float[] {LAX, -1.5F, LAY, -0.7F, LAZ, -0.3F, BY, -0.25F},
			new float[] {LAX, -1.55F, LAY, 0.75F, BY, 0.6F, TZ, 0.06F});
		move(Shadowbox.Move.REAR_HOOK,
			new float[] {RAX, -1.5F, RAY, 0.7F, RAZ, 0.3F, BY, 0.25F},
			new float[] {RAX, -1.55F, RAY, -0.75F, BY, -0.6F, TZ, -0.06F});
		move(Shadowbox.Move.LEAD_UPPERCUT,
			new float[] {LAX, -0.25F, LAY, 0.15F, BY, -0.3F, TX, 0.2F, LLX, 0.0F},
			new float[] {LAX, -2.85F, LAY, 0.2F, BY, 0.45F, TX, -0.12F});
		move(Shadowbox.Move.REAR_UPPERCUT,
			new float[] {RAX, -0.25F, RAY, -0.15F, BY, 0.3F, TX, 0.2F, RLX, 0.35F, LLX, -0.4F},
			new float[] {RAX, -2.85F, RAY, -0.2F, BY, -0.45F, TX, -0.12F});
		move(Shadowbox.Move.REAR_ELBOW,
			new float[] {RAX, -1.6F, RAY, 0.6F, RAZ, 0.4F, BY, 0.35F},
			new float[] {RAX, -1.7F, RAY, -1.15F, BY, -0.7F, TZ, -0.06F, RLX, 0.45F});
		move(Shadowbox.Move.REAR_KNEE,
			new float[] {RLX, 0.45F, TX, 0.05F, RAX, -1.5F, LAX, -1.5F},
			new float[] {RLX, -1.5F, RAX, -1.0F, RAY, -0.2F, LAX, -1.0F, LAY, 0.2F, TX, -0.25F, LLX, 0.05F});
		move(Shadowbox.Move.TEEP,
			new float[] {RLX, -1.25F, TX, -0.05F},
			new float[] {RLX, -1.6F, TX, -0.3F, LLX, 0.05F, RAX, -0.9F, RAZ, 0.25F});
		// the high kick in the pictures: the leg swings up and out, the body tips over at the hip the other way
		move(Shadowbox.Move.HIP_KICK,
			new float[] {RLX, -1.3F, RLZ, 0.5F, TURN, 0.06F, TZ, 0.15F, BY, -0.15F},
			new float[] {RLX, -0.75F, RLZ, 1.45F, TURN, 0.15F, TZ, 0.55F, TX, -0.12F, BY, -0.3F, LLX, 0.0F, LLZ, -0.05F, RAX, -1.5F,
				LAX, -1.5F});
		move(Shadowbox.Move.LEAD_HIP_KICK,
			new float[] {LLX, -1.3F, LLZ, -0.5F, TURN, -0.06F, TZ, -0.15F, BY, 0.15F},
			new float[] {LLX, -0.75F, LLZ, -1.45F, TURN, -0.15F, TZ, -0.55F, TX, -0.12F, BY, 0.3F, RLX, 0.0F, RLZ, 0.05F, RAX, -1.5F,
				LAX, -1.5F});
		// the side kick: turned side-on, knee up, then the leg drives straight out with the body leaning right away from it
		move(Shadowbox.Move.SIDE_KICK,
			new float[] {RLX, -1.45F, RLZ, 0.3F, TURN, 0.2F, TZ, 0.15F, HOLD, 0.85F},
			new float[] {RLX, -0.1F, RLZ, 1.5F, TURN, 0.25F, TZ, 0.85F, HOLD, 0.85F, LLX, 0.0F, LLZ, -0.05F, RAX, -0.35F, RAZ, 0.45F,
				LAX, -1.4F});
		move(Shadowbox.Move.LEAD_SIDE_KICK,
			new float[] {LLX, -1.45F, LLZ, -0.3F, TURN, -0.2F, TZ, -0.15F, HOLD, 0.85F},
			new float[] {LLX, -0.1F, LLZ, -1.5F, TURN, -0.25F, TZ, -0.85F, HOLD, 0.85F, RLX, 0.0F, RLZ, 0.05F, LAX, -0.35F, LAZ, -0.45F,
				RAX, -1.4F});
		move(Shadowbox.Move.LOW_KICK,
			new float[] {RLX, -0.2F, RLZ, 0.7F, TURN, 0.05F, BY, -0.2F},
			new float[] {RLX, -0.55F, RLZ, -0.25F, TURN, 0.12F, TZ, 0.2F, BY, -0.5F, RAX, -0.6F, RAZ, 0.4F});
		// all the way round: the kick lands with his back to the target, leg driven out behind, body tipped forward
		move(Shadowbox.Move.SPIN_BACK_KICK,
			new float[] {RLX, 0.1F, TX, 0.15F, TURN, -0.3F},
			new float[] {RLX, 1.25F, RLZ, 0.2F, TX, 0.5F, TURN, -0.5F, LLX, 0.0F, RAX, -1.0F, LAX, -1.0F});
		move(Shadowbox.Move.AXE_KICK,
			new float[] {RLX, -2.5F, RLZ, 0.2F, TX, -0.3F},
			new float[] {RLX, -0.3F, RLZ, 0.0F, TX, 0.25F});
	}

	private static void move(Shadowbox.Move move, float[] wound, float[] struck) {
		MOVES.put(move, new float[][] {apply(wound), apply(struck)});
	}

	private static float[] apply(float[] changes) {
		float[] out = STANCE.clone();
		for (int i = 0; i < changes.length; i += 2) {
			out[(int)changes[i]] = changes[i + 1];
		}
		return out;
	}

	private MeditatePose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		// (the Within) a stand-in left sitting where its owner went within carries the same state, so it sits as they sat
		Meditate.State meditating = entity.getAttached(Meditate.STATE);
		if (meditating == null) {
			STARTS.remove(entity.getId());
			state.setData(KEY, rise(entity, partialTicks));
			return;
		}
		RISES.remove(entity.getId());
		long ticks = Math.max(0L, entity.level().getGameTime() - meditating.since());
		float time = ticks + partialTicks;
		float[] frame = null;
		boolean sat = meditating.sat();
		if (!sat) {
			frame = frame(Shadowbox.step(ticks, meditating.combos()), partialTicks);
			// turning side-on (or all the way round): the whole body goes, the head stays on the target as far as it can
			float turn = frame[TURN] * 360.0F * settle(time);
			if (turn != 0.0F) {
				state.bodyRot -= turn;
				state.yRot += turn * frame[HOLD];
			}
		}
		int held = EMPTY;
		if (sat) {
			held = held(entity.getMainHandItem());
			if (meditating.seated()) {
				// the body keeps the seat's way; the head looks about within reason
				float head = state.bodyRot + state.yRot;
				state.bodyRot = meditating.seatYaw();
				state.yRot = Mth.clamp(Mth.wrapDegrees(head - meditating.seatYaw()), -SEAT_LOOK, SEAT_LOOK);
			}
		}
		if (sat && com.jaymospowers.client.compat.TakeASeatPoses.sitting(entity)) {
			// Take a Seat's sitting pose has the body (on a seat, a fence, a bed, by a fire: Andy's pick 2026-12-17)
			SHOWN.remove(entity.getId());
			state.setData(KEY, null);
			return;
		}
		// a sit begun on the knee starts from it (as far down as the knee was last drawn)
		Start start = STARTS.get(entity.getId());
		if (start == null || start.since() != meditating.since()) {
			start = new Start(meditating.since(), sat ? CrouchPose.kneelShown(entity.getId()) : 0.0F);
			STARTS.put(entity.getId(), start);
		}
		float kneel = time < SETTLE ? start.kneel() : 0.0F;
		CrouchPose.Style style = kneel > 0.0F ? CrouchPose.Style.of(entity.getMainHandItem()) : CrouchPose.Style.EMPTY;
		if (SHOWN.size() > 256) {
			// bodies gone from view while sat: their entries go, not kept for the session
			SHOWN.clear();
			RISES.clear();
		}
		State shown = new State(time, meditating.kind(), frame, meditating.pose(), meditating.seated(), held, kneel, style,
			entity.getOffhandItem().isEmpty(), settle(time), entity.getId());
		if (sat) {
			SHOWN.put(entity.getId(), shown);
		} else {
			SHOWN.remove(entity.getId());
		}
		state.setData(KEY, shown);
	}

	/**
	 * (2026-12-17) Getting up from the sit last drawn on {@code entity}: the sit played backwards over {@link #RISE} ticks,
	 * pushing off the floor; null once up, or cut short by moving, leaving the ground, riding or a hit.
	 */
	private static @org.jspecify.annotations.Nullable State rise(Avatar entity, float partialTicks) {
		int id = entity.getId();
		long now = entity.level().getGameTime();
		State last = SHOWN.remove(id);
		Rise rise = last != null ? new Rise(last, now) : RISES.get(id);
		if (rise == null) {
			return null;
		}
		RISES.put(id, rise);
		float t = now - rise.ended() + partialTicks;
		double dx = entity.getX() - entity.xo, dz = entity.getZ() - entity.zo;
		if (t >= RISE || !entity.onGround() || entity.isPassenger() || entity.hurtTime > 0 || entity.isDeadOrDying()
			|| dx * dx + dz * dz > 0.01 || com.jaymospowers.client.compat.TakeASeatPoses.sitting(entity)) {
			RISES.remove(id);
			return null;
		}
		State l = rise.last();
		float in = l.in() * (1.0F - smooth(t / RISE));
		return new State(l.time() + t, l.kind(), null, l.pose(), l.seated(), l.held(), 0.0F, CrouchPose.Style.EMPTY, l.offFree(), in, id);
	}

	/**
	 * (Andy, 2026-12-17: "make it so the camera drops with the level you go to when you sit, or meditate") How far below
	 * standing {@code player}'s eyes are in their sit or shadowbox now (blocks), as drawn: the sink and any lean of our own
	 * poses, Take a Seat's from its animation, the heavy stance's. 0 when they do neither. SitCamera eases toward it.
	 */
	public static float eyeDrop(net.minecraft.world.entity.player.Player player) {
		Meditate.State m = Meditate.of(player);
		if (m == null) {
			return 0.0F;
		}
		if (!m.sat()) {
			return m.kind() == Meditate.SHADOWBOXING_HEAVY ? HEAVY_SINK : 0.04F;
		}
		float theirs = com.jaymospowers.client.compat.TakeASeatPoses.eyeDrop(player);
		if (!Float.isNaN(theirs)) {
			return theirs;
		}
		if (!m.seated() && com.jaymospowers.power.darktide.DarktideWeapons.isKatana(player.getMainHandItem())) {
			return SEIZA_SINK;
		}
		int pose = m.kind() == Meditate.MEDITATING ? 0 : Math.floorMod(m.pose(), OWN_POSES);
		float lean = LEANS[m.seated() ? 1 : 0][pose];
		return SIT_SINK + HIPS_TO_EYES * (1.0F - Mth.cos(lean));
	}

	/** (2026-12-17) Each pose's lean over at the hip, back (-) or forward (+), radians: {@code [seated ? 1 : 0][pose]}. */
	private static final float[][] LEANS = {{0.0F, 0.0F, -0.35F, 0.0F}, {0.0F, 0.0F, -0.25F, 0.5F}};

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
		if (com.jaymospowers.power.darktide.DarktideWeapons.isKatana(stack)) {
			return KATANA;
		}
		return stack.is(ItemTags.SWORDS) ? BLADE : EMPTY;
	}

	/** Stance, wound up, struck, held, back to the stance; between combos, just the stance. */
	private static float[] frame(Shadowbox.Step step, float partialTicks) {
		if (step.move() == null) {
			return STANCE.clone();
		}
		float[][] keys = MOVES.get(step.move());
		float t = step.progress(partialTicks);
		boolean spin = step.move() == Shadowbox.Move.SPIN_BACK_KICK;
		float[] out = new float[SLOTS];
		for (int i = 0; i < SLOTS; i++) {
			float[] wound = keys[0];
			float[] struck = keys[1];
			float v;
			if (t < WOUND) {
				v = Mth.lerp(smooth(t / WOUND), STANCE[i], wound[i]);
			} else if (t < STRUCK) {
				// the snap: fast out of the wind-up
				float k = (t - WOUND) / (STRUCK - WOUND);
				v = Mth.lerp(1.0F - (1.0F - k) * (1.0F - k), wound[i], struck[i]);
			} else if (t < HELD) {
				v = struck[i];
			} else {
				// a spin carries on round to a whole turn (the same as none)
				float to = spin && i == TURN ? -1.0F : STANCE[i];
				v = Mth.lerp(smooth((t - HELD) / (1.0F - HELD)), struck[i], to);
			}
			out[i] = v;
		}
		return out;
	}

	/** Down onto the ground (sitting), or into the stance's crouch and bounce (shadowboxing). */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		State m = state.getData(KEY);
		if (m == null || state.deathTime > 0.0F) {
			return;
		}
		float in = m.in();
		if (m.sat()) {
			// meditating, slower and deeper breaths
			float breath = m.meditating() ? 0.02F * Mth.sin(m.time() * 0.075F) : 0.012F * Mth.sin(m.time() * 0.12F);
			// from the knee: down from as low as the kneel sat (vanilla's crouch drop and the kneel's sink; CrouchPose
			// leaves the height to this), its lean easing off
			float knelt = kneelLeft(m);
			float kneelSink = (CrouchPose.V_OFFSET * state.scale + CrouchPose.SINK) * knelt;
			float sink = seiza(m) ? SEIZA_SINK : SIT_SINK;
			poseStack.translate(0.0F, -sink * in - kneelSink + breath * in, 0.0F);
			if (knelt > 0.0F) {
				poseStack.translate(0.0F, CrouchPose.HIP, 0.0F);
				poseStack.rotate(com.mojang.math.Axis.XP.rotationDegrees(-CrouchPose.KNEEL_LEAN * knelt));
				poseStack.translate(0.0F, -CrouchPose.HIP, 0.0F);
			}
			return;
		}
		// on the balls of the feet: a bounce twice a beat (still on one foot while kicking)
		float bounce = 0.035F * Math.abs(Mth.sin(m.time() * Mth.PI / Shadowbox.BEAT));
		float kicking = Math.min(1.0F, Math.abs(m.frame()[TZ]) + Math.abs(m.frame()[TX]) * 0.5F);
		float sink = m.kind() == Meditate.SHADOWBOXING_HEAVY ? HEAVY_SINK : 0.04F;
		poseStack.translate(0.0F, (-sink + bounce * (1.0F - kicking)) * in, 0.0F);
	}

	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		State m = state.getData(KEY);
		if (m == null) {
			return;
		}
		float in = m.in();
		if (m.sat()) {
			if (m.kneel() > 0.0F) {
				// begun on the knee: the kneel laid on first (as far down as it was), and the sit blended on from it
				CrouchPose.kneelLimbs(h, state, m.style(), m.offFree(), m.kneel());
			}
			sit(h, m, state.mainArm == HumanoidArm.RIGHT, in);
		} else {
			box(h, m.frame(), m.time(), in, m.kind() == Meditate.SHADOWBOXING_HEAVY);
		}
	}

	/**
	 * Sitting, slow breaths. On the ground: cross-legged with the hands on the knees, knees up with the arms round them,
	 * leaning back on the hands, or the legs tucked to one side, leant on a hand. On a seat: upright, legs crossed,
	 * slouched, or leaning forward with the elbows on the knees. Then the main hand's item, a small move now and then, and
	 * (going down or getting up) the other hand put to the floor. Meditating: cross-legged, the back straight, the hands on
	 * the knees, the head bowed, slower deeper breaths and nothing else.
	 */
	private static void sit(HumanoidModel<?> h, State m, boolean rightHanded, float in) {
		boolean med = m.meditating();
		float breath = med ? Mth.sin(m.time() * 0.075F) : Mth.sin(m.time() * 0.12F);
		float breathe = med ? 0.07F : 0.04F;
		float lean = 0.0F, side = 0.0F;
		float headX = 0.25F;
		int pose = med ? 0 : Math.floorMod(m.pose(), OWN_POSES);
		if (seiza(m)) {
			// seiza: thighs straight ahead and together, the shins folded back under (bendKnees), the hands on the thighs
			blend(h.rightLeg, -1.5F, 0.05F, 0.0F, in);
			blend(h.leftLeg, -1.5F, -0.05F, 0.0F, in);
			ModelPart main = rightHanded ? h.rightArm : h.leftArm;
			ModelPart other = rightHanded ? h.leftArm : h.rightArm;
			arm(main, -0.6F, 0.2F, 0.0F, rightHanded, in);
			arm(other, -0.6F, 0.2F, 0.0F, !rightHanded, in);
			blend(h.body, breathe * breath, 0.0F, 0.0F, in);
			h.head.xRot = Mth.lerp(in, h.head.xRot, (med ? 0.35F : 0.05F) + 0.03F * breath);
			h.head.yRot = Mth.lerp(in, h.head.yRot, 0.0F);
			down(h, m, rightHanded, in, 0.0F, 0.0F);
			return;
		}
		if (!m.seated()) {
			if (pose == 0) {
				// thighs out to the sides along the ground; the shins fold back across in front (bendKnees)
				blend(h.rightLeg, -1.5F, 0.9F, 0.0F, in);
				blend(h.leftLeg, -1.5F, -0.9F, 0.0F, in);
				blend(h.rightArm, -0.75F, 0.25F, 0.2F, in);
				blend(h.leftArm, -0.75F, -0.25F, -0.2F, in);
				if (med) {
					// the head bowed, the back straight
					headX = 0.35F;
				}
			} else if (pose == 1) {
				// knees drawn up together, the shins back down to the feet flat in front (bendKnees)
				blend(h.rightLeg, -2.3F, 0.08F, 0.0F, in);
				blend(h.leftLeg, -2.3F, -0.08F, 0.0F, in);
				blend(h.rightArm, -1.0F, -0.35F, 0.0F, in);
				blend(h.leftArm, -1.0F, 0.35F, 0.0F, in);
				headX = 0.35F;
			} else if (pose == 2) {
				blend(h.rightLeg, -1.5F, 0.12F, 0.0F, in);
				blend(h.leftLeg, -1.5F, -0.12F, 0.0F, in);
				blend(h.rightArm, 0.55F, 0.0F, 0.25F, in);
				blend(h.leftArm, 0.55F, 0.0F, -0.25F, in);
				lean = LEANS[0][2];
				headX = -0.1F;
			} else {
				// both thighs over to the left, the shins folded back beside the hip (bendKnees); leant on the right hand
				blend(h.rightLeg, -1.45F, -0.45F, 0.0F, in);
				blend(h.leftLeg, -1.45F, -0.7F, 0.0F, in);
				blend(h.rightArm, 0.1F, 0.0F, 0.5F, in);
				blend(h.leftArm, -0.7F, 0.15F, 0.0F, in);
				side = -0.08F;
				headX = 0.2F;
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
		} else if (pose == 2) {
			blend(h.rightLeg, -1.4F, 0.2F, 0.0F, in);
			blend(h.leftLeg, -1.4F, -0.2F, 0.0F, in);
			blend(h.rightArm, -0.15F, 0.0F, 0.2F, in);
			blend(h.leftArm, -0.15F, 0.0F, -0.2F, in);
			lean = LEANS[1][2];
			headX = 0.1F;
		} else {
			// bent forward, the elbows on the knees, the hands together before them; the head up to look ahead
			blend(h.rightLeg, -1.5F, 0.12F, 0.0F, in);
			blend(h.leftLeg, -1.5F, -0.12F, 0.0F, in);
			blend(h.rightArm, -1.25F, -0.35F, 0.0F, in);
			blend(h.leftArm, -1.25F, 0.35F, 0.0F, in);
			lean = LEANS[1][3];
			headX = -0.3F;
		}
		ModelPart main = rightHanded ? h.rightArm : h.leftArm;
		ModelPart other = rightHanded ? h.leftArm : h.rightArm;
		switch (med ? EMPTY : m.held()) {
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
		blend(h.body, breathe * breath, 0.0F, 0.0F, in);
		h.head.xRot = Mth.lerp(in, h.head.xRot, headX + 0.03F * breath);
		if (!m.seated()) {
			h.head.yRot = Mth.lerp(in, h.head.yRot, 0.0F);
		}
		if (!med) {
			side += idle(h, m, in);
		}
		down(h, m, rightHanded, in, lean, side);
	}

	/**
	 * (2026-12-17) Now and then while sat, a small move (Andy's pick): a shift of weight, a glance about, a neck stretch or a
	 * deep breath, picked per body and per turn so no two sitters move together. The weight shift's lean (radians, + to the
	 * left) is returned for {@link #tip}.
	 */
	private static float idle(HumanoidModel<?> h, State m, float in) {
		int turn = Mth.floor(m.time() / IDLE_EVERY);
		float into = m.time() - turn * IDLE_EVERY;
		if (into >= IDLE_TAKES) {
			return 0.0F;
		}
		int hash = m.id() * 0x9E3779B1 ^ turn * 0x85EBCA6B;
		hash ^= hash >>> 15;
		float e = Mth.sin(Mth.PI * into / IDLE_TAKES) * in;
		float way = (hash & 16) == 0 ? 1.0F : -1.0F;
		switch (Math.floorMod(hash, 5)) {
			case 1 -> {
				return 0.07F * e * way;
			}
			case 2 -> h.head.yRot += 0.55F * e * way;
			case 3 -> {
				h.head.zRot += 0.3F * e * way;
				h.head.xRot -= 0.25F * e;
			}
			case 4 -> {
				// shoulders up with a deep breath in
				h.body.xRot -= 0.05F * e;
				h.rightArm.zRot += 0.06F * e;
				h.leftArm.zRot -= 0.06F * e;
				h.head.xRot -= 0.12F * e;
			}
			default -> {
			}
		}
		return 0.0F;
	}

	/**
	 * (2026-12-17) Going down (or getting up), on the ground: the other hand put out to the floor beside the hip and the body
	 * over it, most of the way through; then the pose's own lean ({@code lean} back or forward, {@code side} to the left).
	 */
	private static void down(HumanoidModel<?> h, State m, boolean rightHanded, float in, float lean, float side) {
		float plant = m.seated() || m.kneel() > 0.0F ? 0.0F : Mth.sin(Mth.PI * Mth.clamp(in, 0.0F, 1.0F));
		float over = 0.0F;
		if (plant > 0.01F) {
			ModelPart hand = rightHanded ? h.leftArm : h.rightArm;
			boolean right = !rightHanded;
			hand.xRot = Mth.lerp(plant, hand.xRot, -0.35F);
			hand.yRot = Mth.lerp(plant, hand.yRot, 0.0F);
			hand.zRot = Mth.lerp(plant, hand.zRot, right ? 0.55F : -0.55F);
			over = (right ? -0.1F : 0.1F) * plant;
		}
		tip(h, lean * in + 0.25F * plant, side * in + over);
	}

	/**
	 * (0.20.38) The knees, bent for each way of sitting (radians: right, left; Andy: "the knees should bend"): {@code
	 * [seated ? 1 : 0][pose]}. On the ground cross-legged the shins fold sideways, back across in front; knees up, tucked
	 * and on a seat they fold down at the knee. Leaning back on the hands keeps the legs straight.
	 */
	private static final float[][][] KNEES = {
		{{-2.6F, 2.6F}, {2.05F, 2.05F}, {0.0F, 0.0F}, {2.4F, 2.4F}},
		{{1.45F, 1.45F}, {1.35F, 1.55F}, {0.9F, 0.9F}, {1.6F, 1.6F}}};

	/**
	 * (0.20.38) Right before the model is drawn (after {@link #applyModel}): a sitter's knees bent for this one draw
	 * ({@link KneeBend#restore} once it's drawn).
	 */
	public static void bendKnees(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		State m = state.getData(KEY);
		if (m == null || !m.sat()) {
			return;
		}
		float in = m.in();
		int pose = m.meditating() ? 0 : Math.floorMod(m.pose(), OWN_POSES);
		float[] knees = seiza(m) ? new float[] {SEIZA_KNEE, SEIZA_KNEE} : KNEES[m.seated() ? 1 : 0][pose];
		// cross-legged folds across (the right shin toward the left, the left toward the right); the rest at the knee
		boolean sideways = !m.seated() && pose == 0 && !seiza(m);
		// begun on the knee: from the kneel's knees (the front one bent up, the back shin flat behind)
		float right = m.kneel() * CrouchPose.FRONT_KNEE, left = m.kneel() * CrouchPose.BACK_KNEE;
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

	/** Seiza: sat (or meditating) on the ground with a katana in hand. */
	private static boolean seiza(State m) {
		return m.sat() && !m.seated() && m.held() == KATANA;
	}

	/** An arm's pose with its turn toward the middle of the body ({@code inward}) and out to the side ({@code out}), either arm. */
	private static void arm(ModelPart arm, float x, float inward, float out, boolean right, float in) {
		blend(arm, x, right ? -inward : inward, right ? out : -out, in);
	}

	/** The frame's blow; heavy gravity sinks the stance and shakes every blow. */
	private static void box(HumanoidModel<?> h, float[] f, float time, float in, boolean heavy) {
		float shake = heavy ? Mth.sin(time * 2.9F) * 0.05F : 0.0F;
		float spread = heavy ? 0.12F : 0.0F;
		blend(h.body, 0.0F, f[BY], 0.0F, in);
		// the shoulders go round with the waist
		float turn = h.body.yRot;
		h.rightArm.z = Mth.lerp(in, h.rightArm.z, Mth.sin(turn) * 5.0F);
		h.rightArm.x = Mth.lerp(in, h.rightArm.x, -Mth.cos(turn) * 5.0F);
		h.leftArm.z = Mth.lerp(in, h.leftArm.z, -Mth.sin(turn) * 5.0F);
		h.leftArm.x = Mth.lerp(in, h.leftArm.x, Mth.cos(turn) * 5.0F);
		blend(h.rightArm, f[RAX] + shake, f[RAY] + turn, f[RAZ], in);
		blend(h.leftArm, f[LAX] + shake, f[LAY] + turn, f[LAZ], in);
		blend(h.rightLeg, f[RLX], 0.0F, f[RLZ] + spread, in);
		blend(h.leftLeg, f[LLX], 0.0F, f[LLZ] - spread, in);
		h.head.xRot = Mth.lerp(in, h.head.xRot, 0.1F + shake);
		tip(h, f[TX] * in, f[TZ] * in);
	}

	/** Tips everything above the waist over at the hip (the legs stay where they are). */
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
		t = Mth.clamp(t, 0.0F, 1.0F);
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
