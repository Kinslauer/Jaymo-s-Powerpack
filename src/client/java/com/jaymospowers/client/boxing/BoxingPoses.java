package com.jaymospowers.client.boxing;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.boxing.BoxingEvades;
import com.jaymospowers.client.PoseTakeover;
import com.jaymospowers.client.power.wind.CombatAnimCompat;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (Jung) How a boxer stands and moves ({@link Boxing}): third person, for everyone who sees them. A style's stance
 * replaces the Fang Gauntlets' plain fists-up guard for anyone with fist gear in hand and a style
 * ({@code armory/FangGauntletsClient} hands over to {@link #apply}).
 * <ul>
 * <li><b>The stances move</b>, and each gives its style away: the Arrow Slit crouches behind both gloves and sways
 * from side to side; the Long Guard holds its lead arm out and paws the air with it; the Bastion stands southpaw
 * (right side leading) and side on, the lead forearm across the belly, and shrugs its lead shoulder now and then.</li>
 * <li><b>Blocks</b> (right click): the Arrow Slit's gloves close in tighter; the Long Guard puts both arms out ahead,
 * hands together; the Bastion turns further side on behind a higher shoulder.</li>
 * <li><b>Punches</b>: the arm that throws it goes out by the punch (a jab, a cross or straight, a hook from the side,
 * an uppercut from below), the other stays home.</li>
 * <li><b>Evades</b> ({@link BoxingEvades#MOVED}): a lean to the side for a slip, a duck for a bob, a lean back for a
 * pull, the lead shoulder turned in for a shoulder roll.</li>
 * <li><b>Gassed</b> ({@link Boxing#GASSED}): the hands drop and the shoulders heave.</li>
 * </ul>
 * The three styles' shapes are copied from fight footage Jung sent ("Every Boxing Guard Explained"): the Arrow Slit is
 * the peekaboo (both gloves on the cheeks, elbows in, a forward crouch with the chin down, the head never still), the
 * Long Guard has its lead arm straight out at shoulder height with the rear glove by the chin and the body upright, and
 * the Bastion is the Philly shell (side on, the lead shoulder up by the chin, the lead arm low across the belly, the
 * rear glove by the cheek, the weight back; its roll turns the shoulder in and sways the head away).
 * <p>
 * <b>Elbows.</b> The arms bend ({@link com.jaymospowers.client.KneeBend}, as the crawl's and the climb's do): each pose
 * gives an arm its upper arm's pitch and turn, and a fold of the forearm at the elbow, either forward and up (a glove
 * raised to the cheek) or across the body (the Bastion's lead forearm over the belly, a hook). {@link #apply} leaves
 * the folds on the render state ({@link #BENDS}); {@link #bendLimbs} folds the arms as each model is drawn, and
 * {@code FangGauntletsClient} turns the worn fist gear with the forearm.
 * Set by numbers, without having been seen on a model: expect to tune the knobs below.
 */
public final class BoxingPoses {
	// ================================================ tuning knobs =================================================
	// An arm's pose: its upper arm's pitch (radians; 0 hanging, -1.57 straight ahead, further is higher), how far it is
	// turned in across the body (radians; negative is out to the side), and its elbow's fold (radians): forward and up
	// (0 straight, -1.57 a right angle, -2.2 the glove back by the shoulder) or, where it says "across", over the body.
	/** The elbow: this far down the arm from the shoulder (pixels; the arm reaches 10, so the forearm is as long as the upper arm). */
	public static final float ELBOW = 5.0F;
	/** The Arrow Slit's guard (both arms: elbows in, forearms up, gloves on the cheeks), its sway (radians, and radians a tick), and its block. */
	static final float SLIT_PITCH = -1.2F, SLIT_IN = 0.25F, SLIT_FOLD = -0.8F, SLIT_SWAY = 0.12F, SLIT_SWAY_RATE = 0.14F;
	static final float SLIT_BLOCK_PITCH = -1.3F, SLIT_BLOCK_IN = 0.25F, SLIT_BLOCK_FOLD = -0.8F;
	/** The Arrow Slit's forward crouch (radians), standing and behind its block; the head stays up. */
	static final float SLIT_CROUCH = 0.25F, SLIT_BLOCK_CROUCH = 0.3F;
	/** Its rounded back: the upper half of the spine curled this much further forward than the lower (radians). */
	static final float SLIT_HUNCH = 0.2F;
	// A base is three numbers: the feet apart (each leg out this far, radians), the lead foot ahead and the rear one behind
	// (radians at the hip), and the knees bent (each thigh this far forward, the shin folded back twice that).
	/** The Arrow Slit's base: wide and low, and lower still behind its block. */
	static final float SLIT_SPREAD = 0.2F, SLIT_STAGGER = 0.2F, SLIT_KNEES = 0.5F, SLIT_BLOCK_KNEES = 0.6F;
	/** The Long Guard's lead arm out ahead, all but straight, and its pawing (up and down, side to side; radians and radians a tick). */
	static final float LONG_LEAD_PITCH = -1.6F, LONG_LEAD_IN = 0.05F, LONG_LEAD_FOLD = -0.12F, LONG_PAW = 0.06F, LONG_PAW_RATE = 0.3F, LONG_PAW_SIDE = 0.06F, LONG_PAW_SIDE_RATE = 0.17F;
	/** Its rear glove by the chin, and its block: both arms out ahead, a little bent, the hands together. */
	static final float LONG_REAR_PITCH = -1.2F, LONG_REAR_IN = -0.35F, LONG_REAR_FOLD = -1.2F, LONG_BLOCK_PITCH = -1.3F, LONG_BLOCK_IN = 0.25F, LONG_BLOCK_FOLD = -0.3F;
	/** The Long Guard's lead shoulder turned forward, its slight lean in behind the lead arm and its tucked chin (radians). */
	static final float LONG_BLADE = 0.6F, LONG_LEAN = 0.08F, LONG_CHIN = 0.1F;
	/**
	 * Its base: the feet about under the hips, the lead one a little ahead, the knees soft, and the toes straight ahead
	 * (Jung: turned out with the body they looked awkward). The Bastion's feet turn with its body by {@code FEET_TURN} of its turn.
	 */
	static final float LONG_SPREAD = 0.1F, LONG_STAGGER = 0.2F, LONG_KNEES = 0.2F, FEET_TURN = 0.8F;
	/** The Bastion's lead arm: the upper arm down and a little forward, the forearm folded across the belly. Its rear glove by the cheek. */
	static final float BASTION_LEAD_PITCH = -0.19F, BASTION_LEAD_IN = 0.06F, BASTION_LEAD_ACROSS = 0.5F, BASTION_REAR_PITCH = -1.17F, BASTION_REAR_IN = 0.06F, BASTION_REAR_FOLD = -1.71F;
	/** Its base: feet under the shoulders, the lead one ahead, the knees soft. */
	static final float BASTION_SPREAD = 0.22F, BASTION_STAGGER = 0.2F, BASTION_KNEES = 0.34F;
	/** The Bastion side on (its lead shoulder turned forward, radians), that shoulder held up (pixels), the weight back, the head tipped to the rear shoulder and the chin tucked. */
	static final float BASTION_BLADE = 0.45F, BASTION_SHOULDER = 1.0F, BASTION_LEAN = -0.04F, BASTION_HEAD_TILT = 0.12F, BASTION_CHIN = 0.1F;
	/** How much further side on its block stands. */
	static final float BASTION_BLOCK_BLADE = 0.45F;
	/** (Jung: "make it look like the video with overlapping") How far forward each shoulder rolls round the chest (pixels). */
	static final float BASTION_LEAD_ROLL = 2.9F, BASTION_REAR_ROLL = 3.35F;
	/** How far the lead upper arm swings in across the body, in the stance and the block (radians). */
	static final float BASTION_LEAD_ADDUCT = 0.48F, BASTION_BLOCK_ADDUCT = 0.51F;
	/** The shrug: every this many ticks, this long, this high (pixels). */
	static final float SHRUG_EVERY = 90.0F, SHRUG_TICKS = 12.0F, SHRUG_UP = 1.0F;
	/** The Bastion's block: the lead shoulder higher, the forearm a little higher over the body, the rear glove tight to the jaw. */
	static final float BASTION_BLOCK_LEAD_PITCH = -0.2F, BASTION_BLOCK_UP = 0.85F, BASTION_BLOCK_ACROSS = 0.66F, BASTION_BLOCK_REAR_PITCH = -1.3F, BASTION_BLOCK_REAR_IN = 0.1F, BASTION_BLOCK_REAR_FOLD = -1.6F;
	/**
	 * A punch lasts this long (ticks), whatever the game's own arm swing does; a straight one is at full reach this
	 * far through (it snaps out and comes home slower).
	 */
	static final float PUNCH_TICKS = 5.0F, SNAP = 0.4F;
	/**
	 * (Andy's pick, 2026-12-18, after the Boxing M1 footage: "snap out in about 2 ticks, home in 2 to 3") A punch lasts
	 * {@link #PUNCH_TICKS} (at full reach {@link #SNAP} of the way in: 2 ticks), shorter when the punches come quicker than
	 * that (the gap since the last one, down to this: the quickest fists' two ticks since Andy doubled the pace on 2026-12-22),
	 * so a quick boxer's poses never fall behind his blows.
	 */
	static final float QUICKEST_PUNCH = 2.0F;
	/**
	 * Before it goes, a punch winds up for {@link Boxing#windup} ticks: a straight punch's arm draws back this share
	 * of its reach (and the body coils the other way by as much of its turn); a hook's arm rises out wide while the
	 * body coils back this share of its turn; an uppercut dips this far (radians) as the fist drops.
	 */
	/** How far a straight's windup draws the glove itself back (of the arm's whole reach; the body coils the rest). */
	static final float STRAIGHT_GLOVE_COIL = 0.05F;
	static final float STRAIGHT_COIL = 0.3F, HOOK_COIL = 0.45F, UPPERCUT_DIP = 0.18F;
	/**
	 * (Jung: "the torso set more over the hits") How far each punch leans the trunk in about the hips (the cross's
	 * and the hook's are with their own numbers), and how much deeper it sits into the knees as it lands (radians);
	 * a hook's tilt over the leg on its side.
	 */
	static final float JAB_LEAN = 0.15F, JAB_DUCK = 0.1F, CROSS_DUCK = 0.14F, HOOK_DUCK = 0.12F, HOOK_TILT = 0.09F, UPPERCUT_DUCK = 0.24F;
	/**
	 * (Jung: "animations don't awkwardly cancel mid-frame") A punch told while the last one is still coming home waits for
	 * it to come most of the way home, and winds up quicker to land on time; its windup is never shown shorter than this (ticks).
	 */
	static final float LEAST_WINDUP = 0.5F;
	/**
	 * How far home a punch comes before the next may take over (a share of its way back), so a quick flurry neither
	 * cuts a punch off at full reach nor falls behind the blows.
	 */
	static final float HOME_FIRST = 0.5F;
	/** A jab: the lead arm straight out at chin height, its shoulder up to the chin (pixels) and turned in behind it (radians). The rear glove stays home. */
	static final float JAB_PITCH = -1.62F, JAB_SHOULDER = 0.8F, JAB_TURN = 0.3F;
	/**
	 * A cross (and the straights that are thrown like it): the rear arm straight out, the rear shoulder and hip turned
	 * right through, the body leaning into it, the rear knee turned in on the ball of the foot, and the lead glove
	 * brought home to the cheek (its upper arm's pitch and turn in, and its fold).
	 */
	static final float STRAIGHT_PITCH = -1.57F, CROSS_TURN = 0.82F, CROSS_LEAN = 0.24F, CROSS_KNEE = 0.6F, HOME_PITCH = -1.6F, HOME_IN = 0.0F, HOME_FOLD = -0.6F;
	/**
	 * A hook, after the lesson Jung sent ("Throw a Perfect Lead and Rear Hook"): the arm level at shoulder height, the
	 * elbow open between a right angle and 120 degrees (so the fist reaches, rather than hugging the chest), swung from
	 * out wide to land ahead on the centre line while the hips and shoulders turn with it and the foot on that side
	 * pivots. The numbers: the upper arm's pitch, its sweep (turned in, radians) from start to landing, the forearm's
	 * fold across, the body's turn, the pivoting leg's turn and the lean into it. Light in a string (the Arrow Slit's
	 * flurry); the full hook is the one a slip to the side sets up.
	 */
	static final float HOOK_PITCH = -1.5F, HOOK_FROM = -1.0F, HOOK_TO = 0.2F, HOOK_ACROSS = 0.9F, HOOK_TURN = 0.78F, HOOK_PIVOT = 0.7F, HOOK_LEAN = 0.17F;
	static final float LIGHT_HOOK_FROM = -0.55F, LIGHT_HOOK_TO = 0.15F, LIGHT_HOOK_ACROSS = 1.1F, LIGHT_HOOK_TURN = 0.4F, LIGHT_HOOK_PIVOT = 0.35F;
	/** A hook's timing, as shares of the punch: the arm is up into the swing by the first, lands at the second, and is on its way home over the last. */
	static final float HOOK_UP = 0.15F, HOOK_LANDS = 0.55F, HOOK_HOME = 0.3F;
	/** A hook is the full one for this long after a slip (ticks). */
	static final float HEAVY_HOOK_TICKS = 30.0F;
	/** An uppercut: the upper arm from by the hip up to ahead, the forearm up, the fist rising under the chin; the body's turn into it. */
	static final float UPPERCUT_FROM = 0.15F, UPPERCUT_TO = -1.2F, UPPERCUT_IN = 0.3F, UPPERCUT_FOLD = -1.7F, PUNCH_TURN = 0.3F;
	/**
	 * A body shot (Andy, 2026-12-10, "Body shots aim low"): the arm aimed this much lower than at the head (radians),
	 * the knees bent and the trunk leant this much more into it.
	 */
	static final float BODY_DROP = 0.42F, BODY_DUCK = 0.22F, BODY_LEAN = 0.1F;
	/** A double jab: the first, a flick, goes this far out (of a full jab) over the windup, and is back before the real one. */
	static final float DOUBLE_FLICK = 0.6F;
	/** A stepping straight: the lead foot steps in (the stance's stagger widens by this) and the trunk leans this much more behind it. */
	static final float STEP_STAGGER = 0.35F, STEP_LEAN = 0.14F;
	/**
	 * An overhand: the rear arm drawn up and back over the shoulder in the windup, then looped down over the top to land
	 * at {@code TO}, swept in across the line; the body rolls over and down behind it.
	 */
	static final float OVERHAND_FROM = -2.55F, OVERHAND_TO = -1.3F, OVERHAND_IN_FROM = -0.25F, OVERHAND_IN_TO = 0.3F, OVERHAND_FOLD = -1.1F;
	static final float OVERHAND_LEAN = 0.3F, OVERHAND_DUCK = 0.16F, OVERHAND_TILT = 0.1F;
	/** A check hook: as it lands the boxer pivots on the lead foot, the rear leg swung round and the body turned off the line. */
	static final float CHECK_PIVOT = 0.9F, CHECK_TURN = 0.45F, CHECK_SIDE = 0.1F;
	/** A shovel hook: the lead fist scooped up and in from by the hip, the elbow tucked to the ribs; the knees dip into it. */
	static final float SHOVEL_FROM = 0.05F, SHOVEL_TO = -1.05F, SHOVEL_IN = 0.5F, SHOVEL_FOLD = -1.25F, SHOVEL_DUCK = 0.28F;
	/**
	 * (Andy, 2026-12-17) An elbow strike: the lead upper arm raised level and swung in from out wide, the forearm folded
	 * tight across so the point of the elbow leads; the shoulder lifts, the hips turn right through and the lead foot pivots.
	 */
	static final float ELBOW_PITCH = -1.6F, ELBOW_FROM = -0.75F, ELBOW_TO = 0.55F, ELBOW_ACROSS = 2.3F, ELBOW_LIFT = 0.7F, ELBOW_TURN = 0.9F,
		ELBOW_LEAN = 0.16F;
	/**
	 * A spinning backfist: over the windup the boxer turns his back on the foe (half a turn, on the balls of the feet,
	 * the rear fist tucked across the chest); then he comes on round, the rear arm whipping out to the side, the back of
	 * the fist landing at three quarters of the turn ({@code SPIN_LANDS} of the punch), and the turn finishes on the way
	 * home. The tucked arm's pitch, turn in and fold; the struck arm's pitch, turn (out) and fold.
	 */
	static final float SPIN_LANDS = 0.45F, SPIN_TUCK_PITCH = -1.35F, SPIN_TUCK_IN = 0.55F, SPIN_TUCK_FOLD = 1.8F,
		SPIN_HIT_PITCH = -1.55F, SPIN_HIT_IN = -1.35F, SPIN_HIT_FOLD = -0.15F, SPIN_LEAN = 0.08F;
	/**
	 * A superman punch: over the windup the boxer hops (pixels up) off the rear foot, that leg kicked back and the lead
	 * knee up; the cross goes out as he lands, the lead foot stepping in and the body stretched in behind it.
	 */
	static final float HOP = 3.0F, HOP_KICK = 0.9F, HOP_KNEE = 0.5F, HOP_STAGGER = 0.4F, HOP_LEAN = 0.16F;
	/** A hammer fist: the rear fist raised high behind the head over the windup, then brought straight down in front, the trunk bent in over it. */
	static final float HAMMER_FROM = -2.9F, HAMMER_TO = -0.85F, HAMMER_IN = 0.15F, HAMMER_FOLD_FROM = -1.7F, HAMMER_FOLD_TO = -0.3F,
		HAMMER_BACK = -0.1F, HAMMER_LEAN = 0.38F, HAMMER_DUCK = 0.26F, HAMMER_TURN = 0.4F;
	/** First person: how far a punching arm goes forward, in toward the middle and up (blocks), for a straight punch, a hook and an uppercut. */
	static final float[] FIRST_STRAIGHT = {0.5F, 0.12F, 0.04F}, FIRST_HOOK = {0.38F, 0.32F, 0.05F}, FIRST_UPPERCUT = {0.2F, 0.1F, 0.3F};
	/** ... a body shot (lower), an overhand (coming down from above) and a shovel hook (low and in). */
	static final float[] FIRST_BODY = {0.42F, 0.12F, -0.22F}, FIRST_OVERHAND = {0.44F, 0.24F, 0.18F}, FIRST_SHOVEL = {0.26F, 0.26F, 0.08F};
	/** ... an elbow (short, swung across), a spinning backfist (swept in from out wide), a superman punch (long) and a hammer fist (down in front). */
	static final float[] FIRST_ELBOW = {0.22F, 0.34F, 0.08F}, FIRST_SPIN = {0.4F, 0.36F, 0.06F}, FIRST_SUPERMAN = {0.6F, 0.12F, 0.06F},
		FIRST_HAMMER = {0.4F, 0.1F, -0.08F};
	/** An evade's pose lasts this long (ticks): a slip's lean to the side, a bob's duck, a pull's lean back, a shoulder roll's turn and lift. */
	static final float MOVE_TICKS = 8.0F, ROLL_TURN = 0.6F, ROLL_UP = 1.0F;
	/**
	 * (Jung: "a step forward and duck at the same time keeping the body connected") Each evade's side lean and forward
	 * lean about the hips, and how much deeper it bends the knees (radians). A slip leans off the line and in; a bob
	 * folds forward and sinks; the pull shifts the weight back over the rear leg, still sitting down into the knees; a
	 * shoulder roll dips in and away from the blow. The roll also tips the head away ({@code ROLL_HEAD}).
	 */
	static final float SLIP_LEAN = 0.26F, SLIP_FORWARD = 0.16F, SLIP_DUCK = 0.25F;
	static final float BOB_DUCK = 0.38F, BOB_KNEES = 0.45F;
	static final float PULL_LEAN = -0.18F, PULL_DUCK = 0.15F;
	static final float ROLL_SIDE = 0.14F, ROLL_FORWARD = 0.12F, ROLL_DUCK = 0.3F, ROLL_HEAD = 0.15F;
	/** A model's shoulders are this far from its middle, and its hips this far below its neck (pixels). */
	static final float SHOULDER_OUT = 5.0F, TORSO = 12.0F;
	/**
	 * (Jung: "no air between body portions") The body sits this far down over the tops of the thighs (pixels), so a
	 * thigh tipped forward or out doesn't open a gap under it; the chest's half width and half depth (plus a little,
	 * pixels), and how much of the gap a turned arm opens at its shoulder is closed by moving the shoulder in.
	 */
	static final float HIP_TUCK = 1.0F, CHEST_SIDE = 4.0F, CHEST_DEPTH = 2.6F, SHOULDER_SEAT = 0.8F;
	/** A leg's thigh, and its shin (pixels). */
	static final float THIGH = 6.0F, SHIN = 6.0F;
	/** Gassed: the hands dropped, the shoulders' heave (pixels, radians a tick), the slump. */
	static final float GASSED_PITCH = -0.45F, GASSED_IN = 0.15F, GASSED_FOLD = -0.5F, HEAVE = 0.6F, HEAVE_RATE = 0.3F, SLUMP = 0.18F;
	/**
	 * (Andy's picks, 2026-12-18) Walking in the stance: the game's stride rate, how much of its stride is kept (short steps),
	 * and the dip into the knees (radians) with the feet furthest apart.
	 */
	static final float WALK_RATE = 0.6662F, SHORT_STEPS = 0.4F, WALK_DIP = 0.1F;
	/**
	 * Sprinting: the low running guard. Both upper arms' pitch and turn in, the elbows folded so the fists ride at the chest,
	 * how far each arm pumps with the stride (radians, against the leg on its side), and the lean into the run.
	 */
	static final float RUN_PITCH = -0.75F, RUN_IN = 0.2F, RUN_FOLD = -1.85F, RUN_PUMP = 0.35F, RUN_LEAN = 0.3F;
	/**
	 * (Andy's pick, 2026-12-18: "the torso disconnects often") The upper body turns as one piece about the hips: never more
	 * than this (radians, 45 degrees) off them. A punch that turns it further brings the hips round with it, the feet
	 * pivoting under them.
	 */
	static final float MOST_TWIST = 0.785F;
	/** How much of a punch's turn the hips take with it (the rest is the upper body's own, about them). */
	static final float HIPS_FOLLOW = 0.4F;
	/**
	 * (Andy's pick, 2026-12-18: "everything eases ~3 ticks") A change of stance (guard up or down, into the run or out of it,
	 * a line's style, gassed) and coming into the stance or out of it ease over this many ticks from what was drawn.
	 */
	static final float EASE_TICKS = 3.0F;
	// ================================================================================================================

	/**
	 * A boxer, as their render state carries them. {@code punch}: the punch being thrown right now, or null;
	 * {@code wind}: how far through its windup it is (0 to 1); {@code punchAt}: how far through the punch itself (0
	 * until the windup is done, then to 1); {@code heavy}: a hook thrown out of a slip, the full one.
	 * {@code moveAge}: ticks since the evade began.
	 */
	public record Look(Boxing.Style style, int spent, Boxing.@Nullable Punch punch, float wind, float punchAt, boolean heavy, BoxingEvades.@Nullable Move move,
		float moveAge, boolean blocking, boolean adapted, int line, float inspect, boolean run, int id) {
	}

	// ===== a line whose style isn't known: the Z Fighter's guard, adapted to it ======================================
	/**
	 * (Andy, 2026-12-01: "if you dont know that line's style you can adapt the z fighter stance for whichever you're
	 * missing") A boxer on a guard line ({@link com.jaymospowers.combat.GuardStances}) whose style they haven't learned
	 * stands in the Z Fighter's crossed-forearm guard, held at that line: arm pitch, turned in across the body, the elbow's
	 * fold, then the crouch and hunch, for the high, middle and low lines.
	 */
	static final float[] Z_HIGH = {-2.05F, 0.65F, -0.55F, 0.1F, 0.1F};
	static final float[] Z_MID = {-1.45F, 0.7F, -0.85F, 0.15F, 0.12F};
	static final float[] Z_LOW = {-0.85F, 0.6F, -1.05F, 0.35F, 0.25F};
	/** Raised in a block: the crossed arms pulled this much tighter in, and the crouch this much deeper. */
	static final float Z_BLOCK_IN = 0.1F, Z_BLOCK_CROUCH = 0.08F;

	/**
	 * The last punch each player was told to have thrown ({@link Boxing#LOOK}, less its tiredness bits): when its pose
	 * began (game ticks) and how long its windup is shown for. Only the server's word starts a punch's pose (every click
	 * of a boxer's asks for one, at a foe or at the air), so the pose is always the punch the string chose.
	 */
	private record Thrown(int look, Boxing.@Nullable Punch punch, float at, float windup, float length, float told, @Nullable Thrown before) {
		/** When its pose is over: the windup, then the punch ({@code length} ticks). */
		float end() {
			return at + windup + length;
		}

		/** When the next punch may take over: once this one has reached and is {@link #HOME_FIRST} of the way home. */
		float handover() {
			return at + windup + length * (SNAP + (1.0F - SNAP) * HOME_FIRST);
		}
	}

	private static final java.util.Map<Integer, Thrown> THROWN = new java.util.HashMap<>();

	public static final RenderStateDataKey<Look> KEY = RenderStateDataKey.create(() -> "jaymospowers:boxing_look");

	/**
	 * The elbows as {@link #apply} last posed them: each arm's fold (radians, as {@code KneeBend} takes it), and whether
	 * it folds across the body rather than forward; both knees' fold; and the spine's, halfway down the back.
	 */
	public record Bends(float right, boolean rightAcross, float left, boolean leftAcross, float knees, float spine, float rightKnee, float leftKnee) {
		public Bends(float right, boolean rightAcross, float left, boolean leftAcross, float knees, float spine) {
			this(right, rightAcross, left, leftAcross, knees, spine, knees, knees);
		}
	}

	public static final RenderStateDataKey<Bends> BENDS = RenderStateDataKey.create(() -> "jaymospowers:boxing_bends");

	// ===== easing (Andy's pick, 2026-12-18: "everything eases ~3 ticks") ==============================================
	/** A boxer drawn without an entity to keep its easing by (an older caller of {@link #npc}). */
	public static final int NO_TRACK = Integer.MIN_VALUE;
	/** A pose as drawn: each part's place and turn (head, body, arms, legs), then the elbows', knees' and spine's folds and the arms' across. */
	private static final int PART_SLOTS = 36, FOLDS = 6, POSE_SLOTS = PART_SLOTS + FOLDS + 2;
	/** A track's mode while it eases out of the stance, and when it is out. */
	private static final int LEAVING = -2, OUT = -1;

	/** One boxer's easing: what is shown (its {@link #mode}), since when, what it eases from, and what was last drawn. */
	private static final class Track {
		int mode = OUT;
		float changedAt, lastAt = -1000.0F, frame = Float.NaN;
		float @Nullable [] from;
		final float[] last = new float[POSE_SLOTS];
		long seen = System.nanoTime();
	}

	/** By entity id. Render thread only; pruned of boxers not drawn for {@link #FORGET_NANOS}. */
	private static final java.util.Map<Integer, Track> TRACKS = new java.util.HashMap<>();
	private static final long FORGET_NANOS = 5_000_000_000L;

	/** A boxer just out of the stance: the pose last drawn, and how far it has eased off (0 to 1). */
	public record Fade(float[] from, float amount) {
	}

	public static final RenderStateDataKey<Fade> FADE = RenderStateDataKey.create(() -> "jaymospowers:boxing_fade");

	/** One arm's elbow while a pose is worked out: its fold, and whether that is across the body (then positive is in toward it). */
	/**
	 * (Jung: "the body looks disconnected") The trunk as the pose builds it up, put on the model at the end by
	 * {@link #settle}: it leans and turns about the <b>hips</b>, not about the neck the model's body part pivots on, so
	 * the waist stays on the legs, and the neck, head and shoulders ride its top. Render thread only, reset each pose.
	 */
	private static final class Trunk {
		/** Forward lean of the lower back (radians; negative is back), the upper back's further curl, the side lean (positive is the boxer's left) and the twist. */
		float pitch, curl, side, twist;
		/** The part of the lean and side lean an evade adds (the guard tips with its side lean; a punch's leaves the punching arm aimed). */
		float evadePitch, evadeSide;
		/** How far a punch or an evade turns the body past the stance (the guard turns with it), and the punching arm (which doesn't). */
		float guardTwist;
		@Nullable ModelPart punching;
		/** How much of that turn the punching arm goes with: all of it while it is home or winding up, none at full reach. */
		float ride;
		/** The head's own side tip, on top of the look. */
		float headSide;
		/** The stance's base ({@link #base}), and how much deeper an evade or punch bends the knees. */
		float spread, stagger, knees, blade, duck;
		/** How far the whole boxer is off the ground (pixels: a superman punch's hop). */
		float lift;
		boolean based;

		void reset() {
			pitch = curl = side = twist = evadePitch = evadeSide = guardTwist = headSide = spread = stagger = knees = blade = duck = lift = 0.0F;
			punching = null;
			ride = 0.0F;
			based = false;
		}
	}

	private static final Trunk TRUNK = new Trunk();

	private static final class Elbow {
		float fold;
		boolean across;
		/** Both knees' fold (kept on the lead arm's elbow only, for want of a better place). */
		float knees;
		/** The spine's fold (kept here likewise). */
		float spine;

		void forward(float fold) {
			this.fold = fold;
			this.across = false;
		}

		void across(float fold) {
			this.fold = fold;
			this.across = true;
		}
	}

	private BoxingPoses() {
	}

	/** From the avatar renderer's extractRenderState (through FangGauntletsClient): the boxer, if {@code entity} is one. */
	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		// the elbows are set again by apply, if it poses this one
		state.setData(BENDS, null);
		state.setData(FADE, null);
		if (!(entity instanceof Player player)) {
			state.setData(KEY, null);
			return;
		}
		float age = entity.tickCount + partialTicks;
		// not Boxing.boxing: a player's levels are told only to that player, but the style everyone sees is only ever
		// set to a learned one (Boxing.use), so the style and fists up (fist gear, or bare in combat mode: Boxing.fists) are enough here
		Boxing.Style style = Boxing.style(player);
		// (Andy, 2026-12-17: "the arrow slit, bastion and long guard should be the guard poses for their respective lines")
		// fists raised in a guard stand in the guard of the line's style: the Arrow Slit's high, the Long Guard's middle,
		// the Bastion's low (the Branching kicker's long guard past it), whether that style is learnt or not, and for fists
		// that box in no style yet too; the style learnt still throws the punches. (2026-12-18) Fists with no style stand in
		// the line's stance with the guard down as well, and throw their plain punches from it (Boxing.plainThrow): the
		// gauntlet clips they had spun the torso off the hips.
		boolean guard = guardUp(player);
		if (player.isSpectator() || !Boxing.fists(player)) {
			leave(state, player.getId(), age, false);
			return;
		}
		if (CombatAnimCompat.attack(player) != null) {
			// (Andy's pick, 2026-12-18) a Better Combat clip on the body (a sprint attack, a launcher, a knee): the stance
			// lets go of it whole, so the two never pose the body at once
			leave(state, player.getId(), age, true);
			return;
		}
		int form = com.jaymospowers.combat.GuardStances.form(player);
		Boxing.Style lineStyle = com.jaymospowers.combat.GuardStances.boxingStyleAt(form);
		if (guard || style == null) {
			style = lineStyle;
		}
		BoxingEvades.Move move = null;
		float moveAge = 0.0F;
		boolean slipped = false;
		Long moved = player.getAttached(BoxingEvades.MOVED);
		if (moved != null) {
			int index = (int)(moved & 7);
			moveAge = player.level().getGameTime() - (moved >> 3) + partialTicks;
			if (index >= 1 && index <= BoxingEvades.Move.values().length && moveAge >= 0.0F) {
				BoxingEvades.Move made = BoxingEvades.Move.values()[index - 1];
				slipped = moveAge < HEAVY_HOOK_TICKS && (made == BoxingEvades.Move.SLIP_LEFT || made == BoxingEvades.Move.SLIP_RIGHT);
				if (moveAge < MOVE_TICKS) {
					move = made;
				}
			}
		}
		// The punch's pose (a windup, then the punch) runs on its own clock, from when the server says a punch was thrown
		// (so a queued punch, thrown a moment after the click, shows too, and each is the string's own: jab, cross...).
		// One punch is shown at a time: a punch told while the last is still on its way home starts once it is home,
		// with its windup cut short so the blow still lands when the server lands it.
		Integer told = player.getAttached(Boxing.LOOK);
		int seen = told == null ? 0 : told >> 2;
		float now = player.level().getGameTime() + partialTicks;
		if (THROWN.size() > 512) {
			THROWN.clear();
		}
		Thrown thrown = THROWN.get(player.getId());
		if (thrown == null) {
			// first seen: whatever it last threw is long over
			thrown = new Thrown(seen, null, now - 1000.0F, LEAST_WINDUP, PUNCH_TICKS, now - 1000.0F, null);
			THROWN.put(player.getId(), thrown);
		} else if (thrown.look() != seen) {
			// as long as the punches come, shorter when they come quicker (QUICKEST_PUNCH)
			float length = Mth.clamp(now - thrown.told(), QUICKEST_PUNCH, PUNCH_TICKS);
			// (the pose's windup ends a little before the server's, so the punch is at full reach as the blow lands)
			float windup = Boxing.windup(player) - SNAP * length;
			float start = Math.max(now, thrown.handover());
			// (the one before is kept only while it still has to finish)
			thrown = new Thrown(seen, Boxing.shownPunch(player), start, Math.max(LEAST_WINDUP, now + windup - start), length, now,
				start > now ? thrown : null);
			THROWN.put(player.getId(), thrown);
		}
		if (now < thrown.at() && thrown.before() != null) {
			// the last punch is still coming home: it plays out first
			thrown = thrown.before();
		}
		Boxing.Punch punch = thrown.punch();
		// (a heavy held waits at the end of its wind-up)
		now -= com.jaymospowers.combat.HeavyHold.delay(player, partialTicks);
		float since = now - thrown.at(), wind = 0.0F, punchAt = 0.0F;
		// (a dash out of a punch: the punch isn't drawn over it)
		if (punch != null && since >= 0.0F && now < thrown.end()
			&& !(player instanceof net.minecraft.client.player.AbstractClientPlayer dasher && (com.jaymospowers.client.combat.FightingClient.dashing(dasher)
				|| com.jaymospowers.client.stamina.EvadePose.holdsBody(dasher)))) {
			wind = Math.min(1.0F, since / thrown.windup());
			punchAt = Math.max(0.0F, (since - thrown.windup()) / thrown.length());
		} else {
			punch = null;
		}
		if (punch == null && move == null && !guard && !com.jaymospowers.combat.CombatStance.on(player)) {
			// (Andy, 2026-11-30: "you should only enter the stance within combat mode")
			leave(state, player.getId(), age, false);
			return;
		}
		// (guard stances) standing on a line whose style they don't know, guard down: the Z Fighter's guard, adapted to it
		int line = com.jaymospowers.combat.GuardStances.lineOf(form);
		boolean adapted = !guard && lineStyle != style;
		// (Andy, 2026-12-17) looking the fists over: how far in (ticks), or -1
		long began = com.jaymospowers.combat.WeaponShow.inspecting(player);
		float inspect = began >= 0 && punch == null && move == null && !guard && !com.jaymospowers.combat.CombatStance.fighting(player)
			? player.level().getGameTime() - began + partialTicks : -1.0F;
		// (Andy's pick, 2026-12-18) sprinting on the ground with the guard down: the low running guard
		boolean run = player.isSprinting() && !guard && player.onGround();
		state.setData(KEY, new Look(style, Boxing.spent(player), punch, wind, punchAt, slipped, move, moveAge, guard, adapted, line, inspect, run,
			player.getId()));
		if (player == net.minecraft.client.Minecraft.getInstance().player) {
			float spin = spin(punch, wind, punchAt) * Mth.RAD_TO_DEG;
			localSpin = style == Boxing.Style.BASTION ? -spin : spin;
			localSpinAt = player.level().getGameTime() + partialTicks;
		}
	}

	/**
	 * Whether {@code player}'s fists are raised in a guard: a held block (right click), or the guard key's bare-hands
	 * guard ({@code combat.BareGuard}), told to everyone by {@code FieryCombat#GUARDING} and known at once on this side.
	 */
	public static boolean guardUp(Player player) {
		if (player.isBlocking() || com.jaymospowers.client.combat.FieryCombatClient.guarding(player)) {
			return true;
		}
		return player == net.minecraft.client.Minecraft.getInstance().player && com.jaymospowers.client.combat.FightingClient.blocking()
			&& com.jaymospowers.combat.BareGuard.can(player) && !com.jaymospowers.combat.Tempo.guardLocked(player);
	}

	/**
	 * Another mod's humanoid boxer (Kingdoms' pit fighters, through its client by name, as {@code FightPit} drives them):
	 * {@code model} posed for {@code state} as a boxer of style {@code style} ({@link Boxing.Style}'s place), with the
	 * punch {@code punch} ({@link Boxing.Punch}'s place, or -1) thrown {@code since} ticks ago and landing {@code windup}
	 * ticks after it was thrown, the evade {@code move} ({@link BoxingEvades.Move}'s place, or -1) begun {@code moveAge}
	 * ticks ago, and the guard up if {@code blocking}. The same poses a player boxer's are. False if it couldn't be posed
	 * (not a humanoid model, or nothing to show) and the caller goes on as before.
	 */
	public static boolean npc(Object model, Object state, int style, int punch, float since, float windup, int move, float moveAge, boolean blocking) {
		return npc(model, state, style, punch, since, windup, move, moveAge, blocking, NO_TRACK);
	}

	/** {@link #npc}, for the entity {@code id}: its changes of stance ease in as a player's do ({@link #EASE_TICKS}). */
	public static boolean npc(Object model, Object state, int style, int punch, float since, float windup, int move, float moveAge, boolean blocking,
		int id) {
		if (!(model instanceof HumanoidModel<?> humanoid) || !(state instanceof HumanoidRenderState humanoidState)
			|| style < 0 || style >= Boxing.Style.values().length) {
			return false;
		}
		Boxing.Style shown = Boxing.Style.values()[style];
		Boxing.Punch thrown = null;
		float wind = 0.0F, punchAt = 0.0F;
		// (as a player's: the pose's windup ends a little early, so the punch is at full reach as the blow lands)
		float posedWindup = Math.max(LEAST_WINDUP, windup - SNAP * PUNCH_TICKS);
		if (punch >= 0 && punch < Boxing.Punch.values().length && since >= 0.0F && since < posedWindup + PUNCH_TICKS) {
			thrown = Boxing.Punch.values()[punch];
			wind = Math.min(1.0F, since / posedWindup);
			punchAt = Math.max(0.0F, (since - posedWindup) / PUNCH_TICKS);
		}
		BoxingEvades.Move made = move >= 0 && move < BoxingEvades.Move.values().length && moveAge >= 0.0F && moveAge < MOVE_TICKS
			? BoxingEvades.Move.values()[move] : null;
		int line = shown == Boxing.Style.ARROW_SLIT ? com.jaymospowers.combat.GuardStances.HIGH
			: shown == Boxing.Style.BASTION ? com.jaymospowers.combat.GuardStances.LOW : com.jaymospowers.combat.GuardStances.MID;
		humanoidState.setData(KEY, new Look(shown, Boxing.FRESH, thrown, wind, punchAt, false, made, moveAge, blocking, false, line, -1.0F, false, id));
		return apply(humanoid, humanoidState);
	}

	/** {@link #npc}'s pose taken off {@code state} (a render state another mod's boxer left, now drawing someone else). */
	public static void npcClear(Object state) {
		if (state instanceof HumanoidRenderState humanoidState && !(state instanceof AvatarRenderState)) {
			humanoidState.setData(KEY, null);
			humanoidState.setData(BENDS, null);
		}
	}

	/**
	 * Right after a boxer's model is animated (a player's, or another mod's humanoid: {@link #npc}): a boxer's arms, body
	 * and head for where they are in the fight. False if this isn't a boxer (or something else has the body), and the
	 * caller goes on as before.
	 */
	public static boolean apply(HumanoidModel<?> model, HumanoidRenderState state) {
		Look look = state.getData(KEY);
		if (com.jaymospowers.client.PosedCopy.of(model)) {
			// MCA's villager look: each of its layer models loads the body's pose as it was captured, this stance already in
			// it (the body's own pass above posed it), and every move here is laid on from where the model stands, so a second
			// pass leant, lifted and turned the boxer twice over
			return look != null;
		}
		if (look == null) {
			// (a boxer just out of the stance: it eases off over EASE_TICKS)
			fadeOut(model, state);
			return false;
		}
		if (CombatAnimCompat.firstPersonPass(state)) {
			return true;
		}
		if (state.isFallFlying || state.swimAmount > 0.0F || state.isVisuallySwimming || state.isPassenger
			|| state instanceof AvatarRenderState avatar && PoseTakeover.posedOtherwise(avatar)
			|| state.getData(com.jaymospowers.client.wounds.WoundNursePose.KEY) != null
			// (Andy's pick, 2026-12-18) a clip on the body (a broken posture, a rebound, a stun): the stance lets go of it whole
			|| Boolean.TRUE.equals(state.getData(com.jaymospowers.client.combat.FieryCombatClient.SHOWN))) {
			// (what comes back after it eases in afresh)
			drop(look.id());
			return true;
		}
		float[] vanilla = capture(model, null);
		pose(model, state, look);
		ease(model, state, look, vanilla);
		if (com.jaymospowers.client.power.web.FirstPersonCompat.isCameraBody(state)) {
			// your own body seen from your eyes (First-person Model): the fists brought into the view, the punch onto your aim
			BoxingFirstPerson.frame(model, state, TRUNK.punching, look.punch(), Math.max(0.0F, drive(look)));
		}
		return true;
	}

	/** The boxer {@code look} is, on {@code model}: stance or guard, punch, evade, the walk and the run. */
	private static void pose(HumanoidModel<?> model, HumanoidRenderState state, Look look) {
		// the Bastion stands southpaw: its lead is the right arm; the others lead with the left
		boolean leadRight = look.style() == Boxing.Style.BASTION;
		TRUNK.reset();
		KICK.reset();
		ModelPart lead = leadRight ? model.rightArm : model.leftArm, rear = leadRight ? model.leftArm : model.rightArm;
		float time = state.ageInTicks;
		boolean swinging = look.punch() != null;
		if (state.currentSwing != null && state.swingAnimation > 0.0F) {
			// the game's own arm swing has turned the body and carried the shoulders round: a boxer's punch is posed whole here
			model.body.yRot = 0.0F;
			model.rightArm.x = -SHOULDER_OUT;
			model.leftArm.x = SHOULDER_OUT;
			model.rightArm.z = 0.0F;
			model.leftArm.z = 0.0F;
		}
		// how far the lead shoulder is turned forward (radians), added up from the stance, the punch and the evade
		float turn = 0.0F;
		Elbow leadElbow = new Elbow(), rearElbow = new Elbow();
		// (Andy's pick, 2026-12-18: "the sprint and movement is not smooth") walking, the stance keeps its feet: short steps
		// (the game's own stride, cut down), the lead foot still ahead, a light dip into the knees as the feet pass apart, the
		// guard steady (no arm swing). Sprinting with the guard down: the low running guard, full strides.
		float pace = Math.min(1.0F, state.walkAnimationSpeed), stride = Mth.cos(state.walkAnimationPos * WALK_RATE) * pace;
		boolean running = look.run() && !look.blocking() && !look.adapted() && look.spent() != Boxing.GASSED;
		if (!running) {
			model.rightLeg.xRot *= SHORT_STEPS;
			model.leftLeg.xRot *= SHORT_STEPS;
		}
		if (look.spent() == Boxing.GASSED && !swinging) {
			// spent: the hands drop and the shoulders heave
			float heave = Mth.sin(time * HEAVE_RATE) * HEAVE;
			set(lead, leadRight, GASSED_PITCH, GASSED_IN);
			set(rear, !leadRight, GASSED_PITCH, GASSED_IN);
			leadElbow.forward(GASSED_FOLD);
			rearElbow.forward(GASSED_FOLD);
			lead.y += heave;
			rear.y += heave;
			bend(model, SLUMP);
			model.head.xRot += SLUMP;
			settle(model, leadRight, leadElbow);
			keep(state, leadRight, leadElbow, rearElbow);
			return;
		}
		if (look.adapted()) {
			zGuard(model, look.line(), lead, rear, leadElbow, rearElbow, leadRight, look.blocking());
		} else if (look.blocking()) {
			switch (look.style()) {
				case ARROW_SLIT -> {
					set(lead, leadRight, SLIT_BLOCK_PITCH, SLIT_BLOCK_IN);
					set(rear, !leadRight, SLIT_BLOCK_PITCH, SLIT_BLOCK_IN);
					leadElbow.forward(SLIT_BLOCK_FOLD);
					rearElbow.forward(SLIT_BLOCK_FOLD);
					hunch(model, SLIT_BLOCK_CROUCH, SLIT_HUNCH);
					base(model, leadRight, SLIT_SPREAD, SLIT_STAGGER, SLIT_BLOCK_KNEES, 0.0F);
				}
				case LONG_GUARD, BRANCHING -> {
					set(lead, leadRight, LONG_BLOCK_PITCH, LONG_BLOCK_IN);
					set(rear, !leadRight, LONG_BLOCK_PITCH, LONG_BLOCK_IN);
					leadElbow.forward(LONG_BLOCK_FOLD);
					rearElbow.forward(LONG_BLOCK_FOLD);
					bend(model, LONG_LEAN);
					model.head.xRot += LONG_CHIN;
					turn += LONG_BLADE;
					base(model, leadRight, LONG_SPREAD, LONG_STAGGER, LONG_KNEES, 0.0F);
				}
				case BASTION -> {
					set(lead, leadRight, BASTION_BLOCK_LEAD_PITCH, BASTION_LEAD_IN);
					leadElbow.across(BASTION_BLOCK_ACROSS);
					lead.y -= BASTION_BLOCK_UP;
					rollShoulders(lead, rear, leadRight, BASTION_BLOCK_ADDUCT);
					set(rear, !leadRight, BASTION_BLOCK_REAR_PITCH, BASTION_BLOCK_REAR_IN);
					rearElbow.forward(BASTION_BLOCK_REAR_FOLD);
					turn += BASTION_BLOCK_BLADE;
					bend(model, BASTION_LEAN);
					shellHead(model, leadRight);
					base(model, leadRight, BASTION_SPREAD, BASTION_STAGGER, BASTION_KNEES, BASTION_BLADE);
				}
			}
		} else if (running) {
			runGuard(model, lead, rear, leadElbow, rearElbow, leadRight, stride);
		} else {
			turn += stance(model, look.style(), lead, rear, leadElbow, rearElbow, leadRight, time);
			if (look.inspect() >= 0.0F && !swinging && look.move() == null) {
				inspect(model, look.inspect(), lead, rear, leadElbow, rearElbow, leadRight);
			}
		}
		if (!running && TRUNK.based) {
			// the walk's dip: deepest with the feet furthest apart, up as they pass
			TRUNK.duck += WALK_DIP * pace * (1.0F - Math.abs(Mth.sin(state.walkAnimationPos * WALK_RATE)));
		}
		float stood = turn;
		if (swinging && !look.blocking()) {
			float thrown = punch(model, look, lead, rear, leadElbow, rearElbow, leadRight);
			turn += thrown;
			if (!look.punch().turning()) {
				// (Andy's pick, 2026-12-18, the Boxing M1 footage) the hips go round with the shoulders, a share of the punch's
				// turn, the feet pivoting under them: the body turns as one piece rather than wringing at the waist
				model.rightLeg.yRot += (leadRight ? -thrown : thrown) * HIPS_FOLLOW;
				model.leftLeg.yRot += (leadRight ? -thrown : thrown) * HIPS_FOLLOW;
			}
		}
		if (look.move() != null) {
			// out and back over the evade's few ticks
			float amount = Mth.sin(Mth.clamp(look.moveAge() / MOVE_TICKS, 0.0F, 1.0F) * Mth.PI);
			switch (look.move()) {
				// a slip, a bob or a roll steps in and ducks: the knees bend and the trunk goes forward over the lead leg,
				// the slip leaning off the line about the hips; the pull shifts the weight back the same way, about the hips
				case SLIP_LEFT -> evade(SLIP_LEAN * amount, SLIP_FORWARD * amount, SLIP_DUCK * amount);
				case SLIP_RIGHT -> evade(-SLIP_LEAN * amount, SLIP_FORWARD * amount, SLIP_DUCK * amount);
				case BOB -> {
					evade(0.0F, BOB_DUCK * amount, BOB_KNEES * amount);
					model.head.xRot += BOB_DUCK * amount * 0.3F;
				}
				case PULL -> evade(0.0F, PULL_LEAN * amount, PULL_DUCK * amount);
				case ROLL -> {
					// the lead shoulder turns in to take the blow, and the body dips under and away from it
					turn += ROLL_TURN * amount;
					lead.y -= ROLL_UP * amount;
					evade((leadRight ? ROLL_SIDE : -ROLL_SIDE) * amount, ROLL_FORWARD * amount, ROLL_DUCK * amount);
					model.head.zRot += (leadRight ? ROLL_HEAD : -ROLL_HEAD) * amount;
				}
			}
		}
		turn(model, leadRight ? -turn : turn);
		// the guard turns with the body as a punch or a shoulder roll turns it (the stance's own turn is in its numbers)
		TRUNK.guardTwist = leadRight ? stood - turn : turn - stood;
		settle(model, leadRight, leadElbow);
		keep(state, leadRight, leadElbow, rearElbow);
		putKick(model, state, swinging && (look.punch() == Boxing.Punch.TORNADO_KICK || look.punch() == Boxing.Punch.FLYING_SIDE_KICK));
	}

	/** What is shown, as far as easing goes: the style, a guard, the adapted guard's line, gassed and the run. */
	private static int mode(Look look) {
		boolean gassed = look.spent() == Boxing.GASSED && look.punch() == null;
		return look.style().ordinal() | (look.adapted() ? 1 : 0) << 3 | (look.blocking() ? 1 : 0) << 4 | (gassed ? 1 : 0) << 5
			| (look.run() ? 1 : 0) << 6 | (look.adapted() ? look.line() + 2 : 0) << 7;
	}

	/**
	 * After {@link #pose}: what {@code look}'s boxer is drawn as eases over {@link #EASE_TICKS} from what was drawn when it
	 * last changed (a guard raised or dropped, into the run, a new line's style), or from {@code vanilla} (the model as the
	 * game posed it) coming into the stance. A punch, an evade and the walk run on their own curves and aren't eased.
	 */
	private static void ease(HumanoidModel<?> model, HumanoidRenderState state, Look look, float[] vanilla) {
		if (look.id() == NO_TRACK) {
			return;
		}
		float time = state.ageInTicks;
		Track track = track(look.id());
		int mode = mode(look);
		if (track.frame != time) {
			// (once a frame: a model drawn again this frame, the layers' or the armour's, eases the same way)
			track.frame = time;
			if (track.mode != mode) {
				track.from = track.mode >= 0 && time - track.lastAt <= EASE_TICKS ? track.last.clone() : null;
				track.mode = mode;
				track.changedAt = time;
			}
		}
		float amount = (time - track.changedAt) / EASE_TICKS;
		if (amount < 1.0F) {
			blend(model, state, track.from != null ? track.from : vanilla, smooth(amount));
		}
		capture(model, state.getData(BENDS), track.last);
		track.lastAt = time;
	}

	/**
	 * A boxer out of the stance this frame ({@link #extract}): nothing posed; unless {@code letGo} (something else has the
	 * body now, a clip or a takeover), what was last drawn eases off over {@link #EASE_TICKS} ({@link #FADE}).
	 */
	private static void leave(HumanoidRenderState state, int id, float age, boolean letGo) {
		state.setData(KEY, null);
		Track track = TRACKS.get(id);
		if (track == null || track.mode == OUT) {
			return;
		}
		if (letGo || track.mode != LEAVING && age - track.lastAt > EASE_TICKS) {
			track.mode = OUT;
			return;
		}
		if (track.mode != LEAVING) {
			track.mode = LEAVING;
			track.from = track.last.clone();
			track.changedAt = age;
		}
		float amount = (age - track.changedAt) / EASE_TICKS;
		if (amount >= 1.0F || track.from == null) {
			track.mode = OUT;
			return;
		}
		state.setData(FADE, new Fade(track.from, smooth(amount)));
	}

	/** Something else took the body from {@code id}'s boxer: when the stance comes back it eases in afresh. */
	private static void drop(int id) {
		Track track = TRACKS.get(id);
		if (track != null) {
			track.mode = OUT;
		}
	}

	/** The pose a boxer just out of the stance last had, eased off toward the model as it is now ({@link #FADE}). */
	private static void fadeOut(HumanoidModel<?> model, HumanoidRenderState state) {
		Fade fade = state.getData(FADE);
		if (fade == null) {
			return;
		}
		blend(model, state, fade.from(), fade.amount());
	}

	private static Track track(int id) {
		long now = System.nanoTime();
		if (TRACKS.size() > 64) {
			TRACKS.values().removeIf(each -> now - each.seen > FORGET_NANOS);
		}
		Track track = TRACKS.computeIfAbsent(id, key -> new Track());
		track.seen = now;
		return track;
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	private static ModelPart[] parts(HumanoidModel<?> model) {
		return new ModelPart[] {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
	}

	/** {@code model}'s parts and {@code bends} as a pose (into {@code into}, or a new one). */
	private static float[] capture(HumanoidModel<?> model, @Nullable Bends bends) {
		return capture(model, bends, new float[POSE_SLOTS]);
	}

	private static float[] capture(HumanoidModel<?> model, @Nullable Bends bends, float[] into) {
		int i = 0;
		for (ModelPart part : parts(model)) {
			into[i++] = part.x;
			into[i++] = part.y;
			into[i++] = part.z;
			into[i++] = part.xRot;
			into[i++] = part.yRot;
			into[i++] = part.zRot;
		}
		into[i++] = bends == null ? 0.0F : bends.right();
		into[i++] = bends == null ? 0.0F : bends.left();
		into[i++] = bends == null ? 0.0F : bends.knees();
		into[i++] = bends == null ? 0.0F : bends.spine();
		into[i++] = bends == null ? 0.0F : bends.rightKnee();
		into[i++] = bends == null ? 0.0F : bends.leftKnee();
		into[i++] = bends != null && bends.rightAcross() ? 1.0F : 0.0F;
		into[i] = bends != null && bends.leftAcross() ? 1.0F : 0.0F;
		return into;
	}

	/** Puts on {@code model} (and the state's folds) {@code amount} of the way from the pose {@code from} to the model as it is. */
	private static void blend(HumanoidModel<?> model, HumanoidRenderState state, float[] from, float amount) {
		int i = 0;
		for (ModelPart part : parts(model)) {
			part.x = Mth.lerp(amount, from[i++], part.x);
			part.y = Mth.lerp(amount, from[i++], part.y);
			part.z = Mth.lerp(amount, from[i++], part.z);
			part.xRot = turnLerp(amount, from[i++], part.xRot);
			part.yRot = turnLerp(amount, from[i++], part.yRot);
			part.zRot = turnLerp(amount, from[i++], part.zRot);
		}
		Bends now = state.getData(BENDS);
		float[] to = new float[FOLDS];
		if (now != null) {
			to = new float[] {now.right(), now.left(), now.knees(), now.spine(), now.rightKnee(), now.leftKnee()};
		}
		boolean rightAcross = now != null ? amount >= 0.5F ? now.rightAcross() : from[PART_SLOTS + FOLDS] > 0.5F : from[PART_SLOTS + FOLDS] > 0.5F;
		boolean leftAcross = now != null ? amount >= 0.5F ? now.leftAcross() : from[PART_SLOTS + FOLDS + 1] > 0.5F : from[PART_SLOTS + FOLDS + 1] > 0.5F;
		float[] folds = new float[FOLDS];
		for (int f = 0; f < FOLDS; f++) {
			folds[f] = Mth.lerp(amount, from[PART_SLOTS + f], to[f]);
		}
		state.setData(BENDS, new Bends(folds[0], rightAcross, folds[1], leftAcross, folds[2], folds[3], folds[4], folds[5]));
	}

	/** An angle {@code amount} of the way from {@code a} to {@code b}, the short way round. */
	private static float turnLerp(float amount, float a, float b) {
		float d = b - a;
		d -= Mth.TWO_PI * Math.round(d / Mth.TWO_PI);
		return a + d * amount;
	}

	/** Leaves the elbows on the state for {@link #bendLimbs} and the worn gear. An arm's own across is toward the body: +X for the right arm, which is a negative fold. */
	private static void keep(HumanoidRenderState state, boolean leadRight, Elbow lead, Elbow rear) {
		Elbow right = leadRight ? lead : rear, left = leadRight ? rear : lead;
		state.setData(BENDS, new Bends(right.across ? -right.fold : right.fold, right.across, left.fold, left.across, lead.knees, -TRUNK.curl));
	}

	/** Last thing before a model is drawn: a boxer's elbows ({@link #BENDS}), put back straight once it is drawn ({@code KneeBend.restore}). */
	public static void bendLimbs(net.minecraft.client.model.Model<?> model, Object renderState) {
		if (!(renderState instanceof HumanoidRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Bends bends = state.getData(BENDS);
		if (bends == null) {
			return;
		}
		com.jaymospowers.client.KneeBend.bend(h.rightArm, bends.right(), ELBOW, bends.rightAcross());
		com.jaymospowers.client.KneeBend.bend(h.leftArm, bends.left(), ELBOW, bends.leftAcross());
		com.jaymospowers.client.KneeBend.bend(h.rightLeg, bends.rightKnee());
		com.jaymospowers.client.KneeBend.bend(h.leftLeg, bends.leftKnee());
		com.jaymospowers.client.KneeBend.bend(h.body, bends.spine(), TORSO * 0.5F, false);
	}

	/** The style's stance when nothing else is happening: where the hands sit, and the small movement that never stops. Returns how far the lead shoulder is turned forward. */
	private static float stance(HumanoidModel<?> model, Boxing.Style style, ModelPart lead, ModelPart rear, Elbow leadElbow, Elbow rearElbow, boolean leadRight,
		float time) {
		switch (style) {
			case ARROW_SLIT -> {
				float sway = Mth.sin(time * SLIT_SWAY_RATE) * SLIT_SWAY;
				set(lead, leadRight, SLIT_PITCH, SLIT_IN);
				set(rear, !leadRight, SLIT_PITCH, SLIT_IN);
				leadElbow.forward(SLIT_FOLD);
				rearElbow.forward(SLIT_FOLD);
				// the sway is in the shoulders and head; the hips and feet stay where they are
				swayShoulders(model, sway);
				lead.zRot += sway;
				rear.zRot += sway;
				hunch(model, SLIT_CROUCH, SLIT_HUNCH);
				base(model, leadRight, SLIT_SPREAD, SLIT_STAGGER, SLIT_KNEES, 0.0F);
				return 0.0F;
			}
			case LONG_GUARD -> {
				set(lead, leadRight, LONG_LEAD_PITCH + Mth.sin(time * LONG_PAW_RATE) * LONG_PAW, LONG_LEAD_IN + Mth.cos(time * LONG_PAW_SIDE_RATE) * LONG_PAW_SIDE);
				set(rear, !leadRight, LONG_REAR_PITCH, LONG_REAR_IN);
				leadElbow.forward(LONG_LEAD_FOLD);
				rearElbow.forward(LONG_REAR_FOLD);
				bend(model, LONG_LEAN);
				model.head.xRot += LONG_CHIN;
				base(model, leadRight, LONG_SPREAD, LONG_STAGGER, LONG_KNEES, 0.0F);
				return LONG_BLADE;
			}
			case BRANCHING -> {
				return kickStance(model, lead, rear, leadElbow, rearElbow, leadRight, time);
			}
			case BASTION -> {
				set(lead, leadRight, BASTION_LEAD_PITCH, BASTION_LEAD_IN);
				set(rear, !leadRight, BASTION_REAR_PITCH, BASTION_REAR_IN);
				leadElbow.across(BASTION_LEAD_ACROSS);
				rearElbow.forward(BASTION_REAR_FOLD);
				lead.y -= BASTION_SHOULDER;
				rollShoulders(lead, rear, leadRight, BASTION_LEAD_ADDUCT);
				float phase = time % SHRUG_EVERY / SHRUG_TICKS;
				if (phase < 1.0F) {
					lead.y -= Mth.sin(phase * Mth.PI) * SHRUG_UP;
				}
				bend(model, BASTION_LEAN);
				shellHead(model, leadRight);
				base(model, leadRight, BASTION_SPREAD, BASTION_STAGGER, BASTION_KNEES, BASTION_BLADE);
				return BASTION_BLADE;
			}
		}
		return 0.0F;
	}

	/**
	 * The low running guard: both fists up at the chest, pumping with the stride (each arm against the leg on its side, as
	 * anyone's does running), square to the way he runs, leaning into it. The legs keep the game's own full stride.
	 */
	private static void runGuard(HumanoidModel<?> model, ModelPart lead, ModelPart rear, Elbow leadElbow, Elbow rearElbow, boolean leadRight,
		float stride) {
		float right = -stride * RUN_PUMP, left = stride * RUN_PUMP;
		set(lead, leadRight, RUN_PITCH + (leadRight ? right : left), RUN_IN);
		set(rear, !leadRight, RUN_PITCH + (leadRight ? left : right), RUN_IN);
		leadElbow.forward(RUN_FOLD);
		rearElbow.forward(RUN_FOLD);
		bend(model, RUN_LEAN);
	}

	/** The Z Fighter's crossed forearms held at {@code line} (a boxer on a line whose style they don't know); tighter and lower in a block. */
	private static void zGuard(HumanoidModel<?> model, int line, ModelPart lead, ModelPart rear, Elbow leadElbow, Elbow rearElbow, boolean leadRight,
		boolean blocking) {
		float[] z = line > 0 ? Z_HIGH : line < 0 ? Z_LOW : Z_MID;
		float in = z[1] + (blocking ? Z_BLOCK_IN : 0.0F);
		set(lead, leadRight, z[0], in);
		set(rear, !leadRight, z[0] + 0.1F, in);
		leadElbow.forward(z[2]);
		rearElbow.forward(z[2]);
		hunch(model, z[3] + (blocking ? Z_BLOCK_CROUCH : 0.0F), z[4]);
		base(model, leadRight, LONG_SPREAD, LONG_STAGGER, LONG_KNEES + z[3], 0.0F);
	}

	/** The Bastion's head: tipped toward the rear shoulder, off the line of a straight punch, the chin tucked behind the lead one. */
	private static void shellHead(HumanoidModel<?> model, boolean leadRight) {
		model.head.zRot += leadRight ? BASTION_HEAD_TILT : -BASTION_HEAD_TILT;
		model.head.xRot += BASTION_CHIN;
	}

	/**
	 * The punch {@code look} is throwing. The arm that throws it goes out and comes home; the body, the other glove
	 * and the rear leg do their part. Returns how far the punch turns the lead shoulder forward (negative: the rear
	 * one comes through).
	 * <ul>
	 * <li>A <b>jab</b>: the lead arm snaps straight out at chin height, its shoulder up and turned in behind it; the
	 * rear glove doesn't leave the cheek.</li>
	 * <li>A <b>cross</b> (and a straight or pull counter): the rear arm straight out as the rear shoulder and hip
	 * turn right through, the rear knee turning in, the body leaning into it; the lead glove comes home to the cheek.</li>
	 * <li>A <b>hook</b>: the upper arm level, the forearm folded across, swept in as the body turns with it; lighter
	 * in a string than out of a slip.</li>
	 * <li>An <b>uppercut</b>: the fist rising under the chin with the forearm up (off either hand).</li>
	 * <li>The 2026-12-10 ones: a <b>double jab</b> (a flick over the windup, then the real one), <b>body shots</b> (the
	 * jab, cross and lead hook aimed low, the knees bent into them), a <b>stepping straight</b> (the lead foot steps in),
	 * an <b>overhand</b> (looped down over the top), a <b>check hook</b> (pivoting off the line as it lands) and a
	 * <b>shovel hook</b> (scooped in under the ribs off the lead hand).</li>
	 * <li>The 2026-12-17 ones (Andy, "add new moves to fists"): an <b>elbow strike</b> (the lead elbow swung level across,
	 * the hips right through it), a <b>spinning backfist</b> (a whole turn, the back of the rear fist landing at three
	 * quarters), a <b>superman punch</b> (a hop off the rear foot, that leg kicked back, into the cross) and a <b>hammer
	 * fist</b> (raised high and brought straight down, the body bent in over it).</li>
	 * </ul>
	 */
	private static float punch(HumanoidModel<?> model, Look look, ModelPart lead, ModelPart rear, Elbow leadElbow, Elbow rearElbow, boolean leadRight) {
		float at = look.punchAt();
		boolean winding = look.wind() < 1.0F;
		// the windup's coil (0 to 1), then the punch: out fast, home slower
		float coil = Mth.sin(look.wind() * Mth.HALF_PI);
		float out = drive(look);
		float forward = Math.max(0.0F, out);
		TRUNK.ride = 1.0F - forward;
		Boxing.Punch thrown = look.punch();
		boolean body = thrown.body();
		if (thrown.kick()) {
			return kick(model, look, thrown, lead, rear, leadRight);
		}
		switch (thrown) {
			case JAB, DOUBLE_JAB, BODY_JAB -> {
				TRUNK.punching = lead;
				if (thrown == Boxing.Punch.DOUBLE_JAB && winding) {
					// the first of the two: a flick out and back over the windup, in place of the coil
					out = DOUBLE_FLICK * Mth.sin(look.wind() * Mth.PI);
					forward = out;
				}
				// (a forearm folded across, the Bastion's, isn't drawn back into the body by the windup)
				reach(lead, leadRight, JAB_PITCH + (body ? BODY_DROP : 0.0F), 0.0F, leadElbow.across ? forward : out);
				leadElbow.fold *= 1.0F - (leadElbow.across ? forward : out);
				lead.y -= JAB_SHOULDER * forward;
				// the trunk goes in behind it, over the lead knee (and down to the body's height for a body jab)
				bend(model, (JAB_LEAN + (body ? BODY_LEAN : 0.0F)) * forward);
				TRUNK.duck += (JAB_DUCK + (body ? BODY_DUCK : 0.0F)) * forward;
				return JAB_TURN * out;
			}
			case CROSS, STRAIGHT, PULL_COUNTER, STEP_STRAIGHT, BODY_CROSS, SUPERMAN -> {
				TRUNK.punching = rear;
				// the windup coils the body; the glove barely leaves the chin, so it isn't drawn back into the face
				float straight = Math.max(out, -STRAIGHT_GLOVE_COIL);
				reach(rear, !leadRight, STRAIGHT_PITCH + (body ? BODY_DROP : 0.0F), 0.0F, straight);
				rearElbow.fold *= 1.0F - straight;
				homeLead(lead, leadElbow, leadRight, forward);
				bend(model, (CROSS_LEAN + (body ? BODY_LEAN : 0.0F)) * forward);
				TRUNK.duck += (CROSS_DUCK + (body ? BODY_DUCK : 0.0F)) * forward;
				if (thrown == Boxing.Punch.STEP_STRAIGHT) {
					// the lead foot steps in with it, and the whole body goes behind the punch
					TRUNK.stagger += STEP_STAGGER * forward;
					bend(model, STEP_LEAN * forward);
				}
				if (thrown == Boxing.Punch.SUPERMAN) {
					// the hop: up off the rear foot over the windup, that leg kicked back and the lead knee up; down as the cross goes out
					float up = winding ? Mth.sin(look.wind() * Mth.HALF_PI) : 1.0F - Mth.clamp(at / SNAP, 0.0F, 1.0F);
					TRUNK.lift += HOP * up;
					(leadRight ? model.leftLeg : model.rightLeg).xRot += HOP_KICK * up;
					(leadRight ? model.rightLeg : model.leftLeg).xRot -= HOP_KNEE * up;
					TRUNK.stagger += HOP_STAGGER * forward;
					bend(model, HOP_LEAN * forward);
				}
				// the rear knee turns in as the hip comes through
				(leadRight ? model.leftLeg : model.rightLeg).yRot += (leadRight ? CROSS_KNEE : -CROSS_KNEE) * forward;
				return -CROSS_TURN * out;
			}
			case OVERHAND -> {
				TRUNK.punching = rear;
				// drawn up and back over the shoulder, then looped down over the top and across the line
				float home = Math.min(1.0F, (1.0F - at) / HOOK_HOME);
				float sweep = winding ? 0.0F : Mth.sin(Mth.clamp(at / HOOK_LANDS, 0.0F, 1.0F) * Mth.HALF_PI);
				reach(rear, !leadRight, Mth.lerp(sweep, OVERHAND_FROM, OVERHAND_TO), Mth.lerp(sweep, OVERHAND_IN_FROM, OVERHAND_IN_TO), winding ? coil : home);
				rear.zRot = 0.0F;
				rearElbow.forward(Mth.lerp(sweep, OVERHAND_FOLD, OVERHAND_FOLD * 0.3F));
				homeLead(lead, leadElbow, leadRight, winding ? 0.0F : home);
				// the body rolls over and down behind it, toward the lead side
				float over = winding ? 0.0F : sweep * home;
				bend(model, OVERHAND_LEAN * over);
				TRUNK.duck += OVERHAND_DUCK * over;
				TRUNK.side += (leadRight ? -OVERHAND_TILT : OVERHAND_TILT) * over;
				(leadRight ? model.leftLeg : model.rightLeg).yRot += (leadRight ? CROSS_KNEE : -CROSS_KNEE) * over;
				return -CROSS_TURN * (winding ? -HOOK_COIL * coil : over);
			}
			case LEAD_HOOK, REAR_HOOK, LEAD_BODY_HOOK, CHECK_HOOK, ELBOW -> {
				boolean elbowStrike = thrown == Boxing.Punch.ELBOW;
				boolean leading = thrown.lead(), heavy = look.heavy() || elbowStrike;
				ModelPart arm = leading ? lead : rear;
				TRUNK.punching = arm;
				boolean right = leading == leadRight;
				// the windup lifts the arm out wide as the body coils back; then it sweeps in to land ahead, and comes home over the end
				float home = Math.min(1.0F, (1.0F - at) / HOOK_HOME);
				float in = winding ? coil : home;
				float sweep = winding ? 0.0F : Mth.sin(Mth.clamp(at / HOOK_LANDS, 0.0F, 1.0F) * Mth.HALF_PI);
				float from = elbowStrike ? ELBOW_FROM : heavy ? HOOK_FROM : LIGHT_HOOK_FROM, to = elbowStrike ? ELBOW_TO : heavy ? HOOK_TO : LIGHT_HOOK_TO;
				reach(arm, right, elbowStrike ? ELBOW_PITCH : HOOK_PITCH + (body ? BODY_DROP : 0.0F), Mth.lerp(sweep, from, to), in);
				arm.zRot = 0.0F;
				Elbow elbow = leading ? leadElbow : rearElbow;
				if (!winding || look.wind() > 0.5F) {
					elbow.across(elbowStrike ? ELBOW_ACROSS : heavy ? HOOK_ACROSS : LIGHT_HOOK_ACROSS);
				}
				if (elbowStrike) {
					// the shoulder comes up behind the point of the elbow
					arm.y -= ELBOW_LIFT * in;
				}
				// the hips turn with it: the foot on the punching side pivots, and the body leans a little in
				float through = winding ? -HOOK_COIL * coil : Mth.lerp(sweep, -HOOK_COIL, 1.0F) * home;
				float planted = Math.max(0.0F, through);
				ModelPart leg = right ? model.rightLeg : model.leftLeg;
				leg.yRot += (right ? -1.0F : 1.0F) * (heavy ? HOOK_PIVOT : LIGHT_HOOK_PIVOT) * planted;
				bend(model, (elbowStrike ? ELBOW_LEAN : HOOK_LEAN + (body ? BODY_LEAN : 0.0F)) * planted);
				// the weight sits over the leg on the punching side
				TRUNK.side += (right ? -HOOK_TILT : HOOK_TILT) * planted;
				TRUNK.duck += (HOOK_DUCK + (body ? BODY_DUCK : 0.0F)) * planted;
				float turned = (elbowStrike ? ELBOW_TURN : heavy ? HOOK_TURN : LIGHT_HOOK_TURN) * through;
				if (thrown == Boxing.Punch.CHECK_HOOK) {
					// it lands as the boxer pivots on the lead foot: the rear leg swings round, the body turns off the line
					ModelPart rearLeg = leadRight ? model.leftLeg : model.rightLeg;
					rearLeg.yRot += (leadRight ? CHECK_PIVOT : -CHECK_PIVOT) * planted;
					TRUNK.side += (right ? CHECK_SIDE : -CHECK_SIDE) * planted;
					turned += CHECK_TURN * planted;
				}
				return leading ? turned : -turned;
			}
			case SPINNING_BACKFIST -> {
				// the turn, in the stance's own sense (positive brings the lead shoulder on): the rear shoulder goes away first,
				// half a turn over the windup (his back to the foe), on round to land at three quarters, and home to a whole turn
				float spin = spin(thrown, look.wind(), at);
				// (both arms go round with the body: none is left aimed while it turns)
				TRUNK.punching = null;
				float hit = winding ? 0.0F : at < SPIN_LANDS ? Mth.sin(at / SPIN_LANDS * Mth.HALF_PI) : Math.min(1.0F, (1.0F - at) / HOOK_HOME);
				float tuck = winding ? coil : 1.0F - hit;
				if (hit > 0.0F) {
					reach(rear, !leadRight, Mth.lerp(hit, SPIN_TUCK_PITCH, SPIN_HIT_PITCH), Mth.lerp(hit, SPIN_TUCK_IN, SPIN_HIT_IN), 1.0F);
					rearElbow.across(Mth.lerp(hit, SPIN_TUCK_FOLD, 0.0F));
					if (hit > 0.7F) {
						rearElbow.forward(SPIN_HIT_FOLD);
					}
				} else {
					reach(rear, !leadRight, SPIN_TUCK_PITCH, SPIN_TUCK_IN, tuck);
					if (tuck > 0.5F) {
						rearElbow.across(SPIN_TUCK_FOLD);
					}
				}
				rear.zRot = 0.0F;
				homeLead(lead, leadElbow, leadRight, Math.max(tuck, hit));
				// the feet pivot round under him and the head turns with the shoulders (spotting the foe again first)
				spinBody(model, spin, leadRight);
				bend(model, SPIN_LEAN * hit);
				TRUNK.duck += HOOK_DUCK * Mth.sin(spin * 0.5F);
				return spin;
			}
			case HAMMER_FIST -> {
				TRUNK.punching = rear;
				// raised high behind the head over the windup, then brought straight down in front, and home over the end
				float home = Math.min(1.0F, (1.0F - at) / HOOK_HOME);
				float down = winding ? 0.0F : Mth.sin(Mth.clamp(at / SNAP, 0.0F, 1.0F) * Mth.HALF_PI);
				reach(rear, !leadRight, Mth.lerp(down, HAMMER_FROM, HAMMER_TO), HAMMER_IN, winding ? coil : home);
				rear.zRot = 0.0F;
				rearElbow.forward(Mth.lerp(down, HAMMER_FOLD_FROM, HAMMER_FOLD_TO));
				homeLead(lead, leadElbow, leadRight, winding ? coil : home);
				// the trunk rears back a little as it goes up, then bends in over the blow, down into the knees
				float over = winding ? 0.0F : down * home;
				bend(model, winding ? HAMMER_BACK * coil : HAMMER_LEAN * over);
				TRUNK.duck += HAMMER_DUCK * over;
				(leadRight ? model.leftLeg : model.rightLeg).yRot += (leadRight ? CROSS_KNEE : -CROSS_KNEE) * over;
				return -HAMMER_TURN * over;
			}
			case UPPERCUT, LEAD_UPPERCUT, SHOVEL_HOOK -> {
				// the windup drops the fist by the hip and dips the body; then it rises (the shovel hook scoops in under the ribs)
				boolean leading = thrown.lead(), shovel = thrown == Boxing.Punch.SHOVEL_HOOK;
				ModelPart arm = leading ? lead : rear;
				Elbow elbow = leading ? leadElbow : rearElbow;
				boolean right = leading == leadRight;
				TRUNK.punching = arm;
				float dip = winding ? coil : 1.0F - Mth.clamp(at * 2.0F, 0.0F, 1.0F);
				reach(arm, right, Mth.lerp(at, shovel ? SHOVEL_FROM : UPPERCUT_FROM, shovel ? SHOVEL_TO : UPPERCUT_TO), shovel ? SHOVEL_IN : UPPERCUT_IN,
					winding ? coil : 1.0F);
				arm.zRot = 0.0F;
				elbow.forward(Mth.lerp(winding ? coil : 1.0F, elbow.across ? 0.0F : elbow.fold, shovel ? SHOVEL_FOLD : UPPERCUT_FOLD));
				bend(model, UPPERCUT_DIP * dip);
				TRUNK.duck += (shovel ? SHOVEL_DUCK : UPPERCUT_DUCK) * dip;
				float turned = PUNCH_TURN * (winding ? -HOOK_COIL * coil : Mth.sin(at * Mth.PI));
				return leading ? turned : -turned;
			}
		}
		return 0.0F;
	}

	/**
	 * (Andy, 2026-12-17: "crack the knuckles, roll the wrists, raise the guard"; no fingers to crack, so it is in the
	 * arms and shoulders) A boxer's inspect, {@code age} ticks in, over the stance: the fists come together in front of
	 * the chest and press (the three cracks a jolt of the shoulders each), then go out ahead and the wrists roll round
	 * while the head rolls the neck, then the guard comes back up with a bounce. Its stages' ends (ticks), out of
	 * {@code WeaponShow#INSPECT_TICKS}; the fists-together arms' pitch, turn in and fold; the wrist roll's.
	 */
	static final float INSPECT_IN = 8.0F, INSPECT_CRACKS = 28.0F, INSPECT_ROLLS = 48.0F, INSPECT_END = 64.0F;
	static final float CRACK_PITCH = -0.95F, CRACK_IN = 0.6F, CRACK_FOLD = -1.45F, CRACK_JOLT = 0.18F, CRACK_SHRUG = 0.8F;
	static final float ROLL_PITCH = -1.25F, ROLL_IN = 0.22F, ROLL_FOLD = -0.75F, ROLL_CIRCLE = 0.14F, ROLL_RATE = 0.7F, NECK_ROLL = 0.22F;

	private static void inspect(HumanoidModel<?> model, float age, ModelPart lead, ModelPart rear, Elbow leadElbow, Elbow rearElbow, boolean leadRight) {
		if (age >= INSPECT_END) {
			return;
		}
		if (age < INSPECT_CRACKS) {
			float w = Mth.clamp(age / INSPECT_IN, 0.0F, 1.0F);
			w = w * w * (3.0F - 2.0F * w);
			// a crack at a third, two thirds and the end of the press: the fists push down and the shoulders jolt
			float press = (age - INSPECT_IN) / (INSPECT_CRACKS - INSPECT_IN) * 3.0F;
			float jolt = press > 0.0F ? Math.max(0.0F, 1.0F - Math.abs(press - Mth.floor(press) - 0.5F) * 6.0F) : 0.0F;
			reach(lead, leadRight, CRACK_PITCH + CRACK_JOLT * jolt, CRACK_IN, w);
			reach(rear, !leadRight, CRACK_PITCH + CRACK_JOLT * jolt, CRACK_IN, w);
			leadElbow.forward(Mth.lerp(w, leadElbow.fold, CRACK_FOLD));
			rearElbow.forward(Mth.lerp(w, rearElbow.fold, CRACK_FOLD));
			lead.y -= CRACK_SHRUG * jolt;
			rear.y -= CRACK_SHRUG * jolt;
			model.head.xRot += 0.25F * w;
			return;
		}
		float w = age < INSPECT_ROLLS ? 1.0F : 1.0F - (age - INSPECT_ROLLS) / (INSPECT_END - INSPECT_ROLLS);
		w = w * w * (3.0F - 2.0F * w);
		// the wrists rolled round, each the other way about, and the neck rolled with them
		float t = age - INSPECT_CRACKS;
		reach(lead, leadRight, ROLL_PITCH + ROLL_CIRCLE * Mth.sin(t * ROLL_RATE), ROLL_IN + ROLL_CIRCLE * Mth.cos(t * ROLL_RATE), w);
		reach(rear, !leadRight, ROLL_PITCH + ROLL_CIRCLE * Mth.cos(t * ROLL_RATE), ROLL_IN + ROLL_CIRCLE * Mth.sin(t * ROLL_RATE), w);
		leadElbow.forward(Mth.lerp(w, leadElbow.fold, ROLL_FOLD));
		rearElbow.forward(Mth.lerp(w, rearElbow.fold, ROLL_FOLD));
		model.head.zRot += NECK_ROLL * Mth.sin(t * ROLL_RATE * 0.5F) * w;
		// and back up into the guard with a bounce on the knees
		TRUNK.duck += 0.12F * Mth.sin((1.0F - w) * Mth.PI);
	}

	/** The feet pivot round under a spinning boxer, and the head turns with the shoulders (spotting the foe again first). */
	private static void spinBody(HumanoidModel<?> model, float spin, boolean leadRight) {
		float world = leadRight ? -spin : spin;
		model.rightLeg.yRot += world;
		model.leftLeg.yRot += world;
		float head = Math.min(Mth.TWO_PI, spin * 1.1F);
		model.head.yRot += leadRight ? -head : head;
	}

	// ===== Branching: the kicks (Andy, 2026-12-17) ===================================================================
	/**
	 * Branching's stance (Andy's pick: "side-on, hands held lower, bouncing on the balls of the feet"): each arm's pitch,
	 * turn in and fold; the feet's spread, stagger and knees, the blade (side-on), the lean; the bounce (pixels up) and
	 * its rate.
	 */
	static final float KICK_LEAD_PITCH = -0.8F, KICK_LEAD_IN = 0.15F, KICK_LEAD_FOLD = -1.45F, KICK_REAR_PITCH = -0.65F, KICK_REAR_IN = 0.3F,
		KICK_REAR_FOLD = -1.75F;
	static final float KICK_SPREAD = 0.12F, KICK_STAGGER = 0.32F, KICK_KNEES = 0.28F, KICK_BLADE = 0.9F, KICK_LEAN = 0.04F, BOUNCE = 0.6F,
		BOUNCE_RATE = 0.32F;
	/**
	 * Each kick's leg, chambered and then out, as {pitch (negative: raised ahead), turn (the toes out), out to the side,
	 * knee fold} for a right leg (a left leg's turn and side are the other way), taken from where the stance has the leg:
	 * the knee lifted and folded over the windup, snapped out at the punch's {@code SNAP}, folded back and set down over
	 * the rest.
	 */
	static final float[] FRONT_CHAMBER = {-1.5F, 0.0F, 0.05F, 2.0F}, FRONT_OUT = {-1.5F, 0.0F, 0.05F, 0.05F};
	static final float[] ROUND_CHAMBER = {-0.95F, 0.7F, 0.95F, 2.1F}, ROUND_OUT = {-1.35F, 0.9F, 0.35F, 0.1F};
	static final float[] SIDE_CHAMBER = {-1.2F, 1.2F, 0.4F, 2.2F}, SIDE_OUT = {-1.45F, 1.45F, 0.2F, 0.05F};
	static final float[] BACK_CHAMBER = {-1.1F, 0.0F, 0.1F, 2.3F}, BACK_OUT = {-1.4F, 0.0F, 0.05F, 0.05F};
	static final float[] AXE_CHAMBER = {-2.55F, 0.0F, 0.3F, 0.0F}, AXE_OUT = {-0.55F, 0.0F, 0.1F, 0.0F};
	static final float[] HOOK_CHAMBER = {-0.7F, 0.6F, 1.25F, 0.2F}, HOOK_OUT = {-1.3F, 0.4F, 0.1F, 1.2F};
	static final float[] TUCK = {-1.3F, 0.0F, 0.1F, 2.3F};
	/**
	 * The body behind a kick: the lean back of a turning or side kick, its tip away from the kicking leg, the hips turned
	 * with a lead kick and through with a rear one, the forward lean of a back kick (away from the foe), the tornado's
	 * jump (pixels up), and how far the arm on the kicking side swings down for balance.
	 */
	static final float KICK_LEAN_BACK = 0.25F, KICK_TIP = 0.3F, KICK_LEAD_TURN = 0.45F, KICK_REAR_TURN = 0.95F, BACK_KICK_LEAN = 0.45F,
		TORNADO_LIFT = 4.5F, KICK_ARM_DROP = 0.7F;

	/** The kicking leg's pose to put on after the trunk is settled: which leg, its {pitch, turn, side, knee}, and the other's tuck, if any. */
	private static final class Kick {
		@Nullable ModelPart leg;
		boolean right;
		final float[] pose = new float[4];
		float tuck;

		void reset() {
			leg = null;
			tuck = 0.0F;
		}
	}

	private static final Kick KICK = new Kick();

	/** Branching's stance: side-on, the hands low, bouncing; its turn (the blade). */
	private static float kickStance(HumanoidModel<?> model, ModelPart lead, ModelPart rear, Elbow leadElbow, Elbow rearElbow, boolean leadRight, float time) {
		set(lead, leadRight, KICK_LEAD_PITCH, KICK_LEAD_IN);
		set(rear, !leadRight, KICK_REAR_PITCH, KICK_REAR_IN);
		leadElbow.forward(KICK_LEAD_FOLD);
		rearElbow.forward(KICK_REAR_FOLD);
		bend(model, KICK_LEAN);
		float bounce = Math.abs(Mth.sin(time * BOUNCE_RATE));
		TRUNK.lift += BOUNCE * bounce;
		base(model, leadRight, KICK_SPREAD, KICK_STAGGER, KICK_KNEES, KICK_BLADE);
		return KICK_BLADE;
	}

	/** A kick: the leg (put on after the trunk settles, {@link #KICK}), the body behind it; its turn. */
	private static float kick(HumanoidModel<?> model, Look look, Boxing.Punch thrown, ModelPart lead, ModelPart rear, boolean leadRight) {
		float at = look.punchAt();
		boolean winding = look.wind() < 1.0F;
		float coil = Mth.sin(look.wind() * Mth.HALF_PI);
		boolean leading = thrown.lead();
		boolean right = leading == leadRight;
		float[] chamber, out;
		switch (thrown) {
			case FRONT_KICK -> {
				chamber = FRONT_CHAMBER;
				out = FRONT_OUT;
			}
			case SIDE_KICK, FLYING_SIDE_KICK -> {
				chamber = SIDE_CHAMBER;
				out = SIDE_OUT;
			}
			case BACK_KICK -> {
				chamber = BACK_CHAMBER;
				out = BACK_OUT;
			}
			case AXE_KICK -> {
				chamber = AXE_CHAMBER;
				out = AXE_OUT;
			}
			case SPINNING_HOOK_KICK -> {
				chamber = HOOK_CHAMBER;
				out = HOOK_OUT;
			}
			default -> {
				chamber = ROUND_CHAMBER;
				out = ROUND_OUT;
			}
		}
		// how far from the stance to the chamber (c), and from the chamber out (e)
		float c, e;
		if (winding) {
			c = coil;
			e = 0.0F;
		} else if (at < SNAP) {
			c = 1.0F;
			e = Mth.sin(at / SNAP * Mth.HALF_PI);
		} else {
			float back = (at - SNAP) / (1.0F - SNAP);
			c = back < 0.5F ? 1.0F : 1.0F - (back - 0.5F) * 2.0F;
			e = back < 0.5F ? 1.0F - back * 2.0F : 0.0F;
		}
		KICK.leg = right ? model.rightLeg : model.leftLeg;
		KICK.right = right;
		for (int i = 0; i < 4; i++) {
			KICK.pose[i] = Mth.lerp(e, chamber[i], out[i]);
		}
		// (how far the leg is from the stance toward the kick)
		KICK.tuck = c;
		float spin = spin(thrown, look.wind(), at);
		if (spin != 0.0F) {
			spinBody(model, spin, leadRight);
		}
		if (thrown == Boxing.Punch.TORNADO_KICK) {
			// the jump, the other knee tucked up under it
			TRUNK.lift += TORNADO_LIFT * (winding ? coil : 1.0F - Math.max(0.0F, (at - SNAP) / (1.0F - SNAP)));
		}
		// the arm on the kicking side swings down for balance; the trunk leans back off a turning or side kick, away from the leg
		ModelPart arm = right ? model.rightArm : model.leftArm;
		arm.xRot = Mth.lerp(c * KICK_ARM_DROP, arm.xRot, 0.2F);
		float heave = c * (0.5F + 0.5F * e);
		switch (thrown) {
			case BACK_KICK -> bend(model, BACK_KICK_LEAN * heave);
			case FRONT_KICK, AXE_KICK -> bend(model, -KICK_LEAN_BACK * 0.5F * heave);
			default -> {
				bend(model, -KICK_LEAN_BACK * heave);
				TRUNK.side += (right ? KICK_TIP : -KICK_TIP) * heave;
			}
		}
		float hips = leading ? KICK_LEAD_TURN * heave : -KICK_REAR_TURN * heave;
		return spin != 0.0F ? spin : hips;
	}

	/** After the trunk settles: the kicking leg put on, from where the stance left it by the kick's amount ({@link #KICK}). */
	private static void putKick(HumanoidModel<?> model, HumanoidRenderState state, boolean flying) {
		ModelPart leg = KICK.leg;
		if (leg == null) {
			return;
		}
		float c = KICK.tuck, side = KICK.right ? 1.0F : -1.0F;
		leg.xRot = Mth.lerp(c, leg.xRot, KICK.pose[0]);
		leg.yRot = Mth.lerp(c, leg.yRot, KICK.pose[1] * side);
		leg.zRot = Mth.lerp(c, leg.zRot, KICK.pose[2] * side);
		Bends bends = state.getData(BENDS);
		if (bends != null) {
			float knee = Mth.lerp(c, bends.knees(), KICK.pose[3]);
			float other = flying ? Mth.lerp(c, bends.knees(), TUCK[3]) : bends.knees();
			state.setData(BENDS, new Bends(bends.right(), bends.rightAcross(), bends.left(), bends.leftAcross(), bends.knees(), bends.spine(),
				KICK.right ? knee : other, KICK.right ? other : knee));
		}
		if (flying) {
			ModelPart tucked = KICK.right ? model.leftLeg : model.rightLeg;
			tucked.xRot = Mth.lerp(c, tucked.xRot, TUCK[0]);
		}
	}

	/**
	 * How far round a spinning move has turned the boxer (radians, in the stance's own sense: positive brings the lead
	 * shoulder on), {@code wind} through its windup and {@code at} through the punch; 0 for any other.
	 */
	static float spin(Boxing.@Nullable Punch punch, float wind, float at) {
		if (punch == null || !punch.turning()) {
			return 0.0F;
		}
		if (wind < 1.0F) {
			// (each turns its back on the foe over the windup)
			return Mth.PI * (0.5F - 0.5F * Mth.cos(wind * Mth.PI));
		}
		if (punch == Boxing.Punch.BACK_KICK || punch == Boxing.Punch.TORNADO_KICK) {
			// the back kick goes out with the back to the foe, then the turn comes on round home; the tornado comes round
			// as it kicks, and lands facing
			float hold = punch == Boxing.Punch.BACK_KICK ? SNAP : 0.0F;
			if (at < hold) {
				return Mth.PI;
			}
			return Mth.PI + Mth.PI * Mth.sin(Math.min(1.0F, (at - hold) / (punch == Boxing.Punch.BACK_KICK ? 1.0F - SNAP : SNAP)) * Mth.HALF_PI);
		}
		if (at < SPIN_LANDS) {
			return Mth.PI + Mth.HALF_PI * Mth.sin(at / SPIN_LANDS * Mth.HALF_PI);
		}
		return Mth.PI * 1.5F + Mth.HALF_PI * Mth.sin(Math.min(1.0F, (at - SPIN_LANDS) / (1.0F - SPIN_LANDS)) * Mth.HALF_PI);
	}

	/** The spin the local player's own boxer was last drawn at (degrees, positive to the right), and when (game time + partial ticks). */
	private static float localSpin;
	private static float localSpinAt = -1000.0F;

	/**
	 * (Andy, 2026-12-17: "any turning attacks need to really turn the player camera too") In first person the view
	 * turns right round with a spinning move, from the spin the boxer's own body was last drawn at.
	 */
	public static void applyCamera(com.mojang.blaze3d.vertex.PoseStack poseStack, float partialTicks) {
		net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
		if (minecraft.player == null || minecraft.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON || localSpin == 0.0F
			|| minecraft.player.level().getGameTime() + partialTicks - localSpinAt > 2.0F) {
			return;
		}
		poseStack.rotateDegrees(com.mojang.math.Axis.YP, localSpin);
	}

	/** The lead glove comes home to the cheek {@code amount} of the way (the Bastion's, folded across, stays low where it lives). */
	private static void homeLead(ModelPart lead, Elbow leadElbow, boolean leadRight, float amount) {
		if (!leadElbow.across && amount > 0.0F) {
			reach(lead, leadRight, HOME_PITCH, HOME_IN, amount);
			leadElbow.fold = Mth.lerp(amount, leadElbow.fold, HOME_FOLD);
		}
	}

	/**
	 * How far out a punch is: during the windup it draws back (down to minus {@link #STRAIGHT_COIL}), then it snaps
	 * out to 1 by {@link #SNAP} of the punch and comes home to 0 slower.
	 */
	private static float drive(Look look) {
		if (look.wind() < 1.0F) {
			return -STRAIGHT_COIL * Mth.sin(look.wind() * Mth.HALF_PI);
		}
		float at = look.punchAt();
		return at < SNAP ? Mth.lerp(Mth.sin(at / SNAP * Mth.HALF_PI), -STRAIGHT_COIL, 1.0F) : Mth.cos((at - SNAP) / (1.0F - SNAP) * Mth.HALF_PI);
	}

	/**
	 * First person: where a boxer's own {@code right} or left arm is in its punch, as how far it has gone forward, in
	 * toward the middle of the view and up (blocks); all zero for an arm that isn't punching. Null if this isn't a boxer.
	 */
	public static float @Nullable [] firstPerson(AvatarRenderState state, boolean right) {
		Look look = state.getData(KEY);
		if (look == null) {
			return null;
		}
		Boxing.Punch punch = look.punch();
		boolean leadRight = look.style() == Boxing.Style.BASTION;
		if (punch == null) {
			// (the inspect: both fists in to the middle and up, then ahead with the wrists rolling)
			float age = look.inspect();
			if (age < 0.0F || age >= INSPECT_END) {
				return new float[3];
			}
			if (age < INSPECT_CRACKS) {
				float w = Mth.clamp(age / INSPECT_IN, 0.0F, 1.0F);
				return new float[] {0.12F * w, 0.28F * w, 0.12F * w};
			}
			float w = age < INSPECT_ROLLS ? 1.0F : 1.0F - (age - INSPECT_ROLLS) / (INSPECT_END - INSPECT_ROLLS);
			float t = (age - INSPECT_CRACKS) * ROLL_RATE;
			return new float[] {0.2F * w, (0.12F + 0.04F * Mth.cos(right ? t : -t)) * w, (0.06F + 0.04F * Mth.sin(right ? t : -t)) * w};
		}
		boolean leading = punch.lead();
		if (look.blocking() || leading != (right == leadRight)) {
			return new float[3];
		}
		// (drawn back a little through the windup, then out)
		float out = drive(look);
		if (punch == Boxing.Punch.DOUBLE_JAB && look.wind() < 1.0F) {
			// (the first of the two: a flick out and back over the windup)
			out = DOUBLE_FLICK * Mth.sin(look.wind() * Mth.PI);
		}
		float[] reach = switch (punch) {
			case SHOVEL_HOOK -> FIRST_SHOVEL;
			case OVERHAND -> FIRST_OVERHAND;
			case ELBOW -> FIRST_ELBOW;
			case SPINNING_BACKFIST -> FIRST_SPIN;
			case SUPERMAN -> FIRST_SUPERMAN;
			case HAMMER_FIST -> FIRST_HAMMER;
			default -> punch.body() ? FIRST_BODY : punch.hook() ? FIRST_HOOK : punch.rising() ? FIRST_UPPERCUT : FIRST_STRAIGHT;
		};
		float light = punch.hook() && !look.heavy() ? 0.7F : 1.0F;
		return new float[] {reach[0] * out * light, reach[1] * out * light, reach[2] * out * light};
	}

	/** Puts {@code arm} at {@code pitch}, turned {@code in} across the body. */
	private static void set(ModelPart arm, boolean right, float pitch, float in) {
		arm.xRot = pitch;
		arm.yRot = right ? -in : in;
		arm.zRot = 0.0F;
	}

	/** Moves {@code arm} {@code amount} (0 to 1) of the way from where it is to {@code pitch}, turned {@code in}. */
	private static void reach(ModelPart arm, boolean right, float pitch, float in, float amount) {
		arm.xRot = Mth.lerp(amount, arm.xRot, pitch);
		arm.yRot = Mth.lerp(amount, arm.yRot, right ? -in : in);
	}

	/**
	 * Turns the body {@code amount} radians about its upright (positive brings the left shoulder forward), and carries
	 * the shoulders round with it, the way the model's own swing does: the arms are not the body's children. Where the
	 * arms point is left alone, so a jab from a side-on stance still goes straight at the foe.
	 */
	private static void turn(HumanoidModel<?> model, float amount) {
		TRUNK.twist += amount;
	}

	/** Leans the trunk {@code amount} radians forward about the hips (negative: back); the head and shoulders ride its top. */
	private static void bend(HumanoidModel<?> model, float amount) {
		TRUNK.pitch += amount;
	}

	/** An evade's share of the trunk: a side lean, a forward lean (both about the hips; the guard goes with them) and a deeper knee bend. */
	private static void evade(float side, float forward, float duck) {
		TRUNK.side += side;
		TRUNK.evadeSide += side;
		TRUNK.pitch += forward;
		TRUNK.evadePitch += forward;
		TRUNK.duck += duck;
		TRUNK.headSide += side * 0.6F;
	}

	/**
	 * Sways the shoulders and head {@code amount} radians to the side (positive is the boxer's left) about the hips,
	 * which stay where they are: the body turns about its foot, and the head and arms ride its top.
	 */
	private static void swayShoulders(HumanoidModel<?> model, float amount) {
		TRUNK.side += amount;
		TRUNK.headSide += amount * 0.6F;
	}

	/**
	 * A boxer's base: the feet {@code spread} apart, the lead foot {@code stagger} ahead and the rear one as far
	 * behind, both knees bent by {@code knees} (each thigh that far forward; the shin's fold back, twice that, is
	 * returned for {@link #bendLimbs}), and the feet turned with a body whose lead shoulder is {@code blade} forward.
	 * The step ahead and behind is along the way the boxer faces, whichever way the toes are turned, so a bladed
	 * stance's feet don't cross. Everything above the feet sinks by what the legs shorten, so the feet stay grounded.
	 */
	private static float base(HumanoidModel<?> model, boolean leadRight, float spread, float stagger, float knees, float blade) {
		TRUNK.spread = spread;
		TRUNK.stagger = stagger;
		TRUNK.knees = knees;
		TRUNK.blade = blade;
		TRUNK.based = true;
		return knees * 2.0F;
	}

	/**
	 * Puts the trunk on the model, last of all. The legs take the base, the knees bent by the stance and whatever an
	 * evade adds; the hips sink by what the legs shorten, so the feet stay on the ground. The body part is turned
	 * about the hips: its waist is put back on them, so its neck (the part's own pivot) moves with the lean, and the
	 * head and shoulders go with the neck. The shoulders turn round with the twist and lean; an arm's own aim is left
	 * alone (a punch still goes where it is thrown, and the gloves stay at the face as the trunk dips) except that the
	 * guard tips with an evade's side lean.
	 */
	private static void settle(HumanoidModel<?> model, boolean leadRight, Elbow leadElbow) {
		Trunk t = TRUNK;
		// the hips turn with the feet; the upper body is never more than MOST_TWIST off them: past it, the hips come round
		// too (the feet pivoting on the balls, as a cross or a hook pivots the back foot)
		float hips = (t.based ? (leadRight ? -t.blade : t.blade) * FEET_TURN : 0.0F) + (model.rightLeg.yRot + model.leftLeg.yRot) * 0.5F;
		float off = t.twist - hips, past = off - Mth.clamp(off, -MOST_TWIST, MOST_TWIST);
		if (past != 0.0F) {
			model.rightLeg.yRot += past;
			model.leftLeg.yRot += past;
		}
		float knees = t.knees + t.duck;
		float sink = t.based || t.duck != 0.0F ? (THIGH + SHIN) * (1.0F - Mth.cos(knees) * Mth.cos(t.stagger) * Mth.cos(t.spread)) : 0.0F;
		if (t.based || t.duck != 0.0F) {
			model.rightLeg.y += sink - t.lift;
			model.leftLeg.y += sink - t.lift;
			float feet = (leadRight ? -t.blade : t.blade) * FEET_TURN;
			// (a punch's pivot of a foot is in the leg's turn already)
			leg(model.rightLeg, t.spread, leadRight ? -t.stagger : t.stagger, feet + model.rightLeg.yRot, knees);
			leg(model.leftLeg, -t.spread, leadRight ? t.stagger : -t.stagger, feet + model.leftLeg.yRot, knees);
			leadElbow.knees = knees * 2.0F;
		}
		float upper = t.pitch + t.curl;
		float[] lower = times(times(turnZ(t.side), turnY(t.twist)), turnX(t.pitch));
		float[] top = times(times(turnZ(t.side), turnY(t.twist)), turnX(upper));
		// the hips, and from them up the lower back, then the upper back, to the neck
		float hipY = TORSO + sink + HIP_TUCK - t.lift, half = TORSO * 0.5F;
		float neckX = -(lower[1] + top[1]) * half, neckY = hipY - (lower[4] + top[4]) * half, neckZ = -(lower[7] + top[7]) * half;
		model.body.x += neckX;
		model.body.y += neckY;
		model.body.z += neckZ;
		model.body.xRot += upper;
		model.body.yRot += t.twist;
		model.body.zRot += t.side;
		model.head.x += neckX;
		model.head.y += neckY;
		model.head.z += neckZ;
		model.head.zRot += t.headSide;
		for (ModelPart arm : new ModelPart[] {model.rightArm, model.leftArm}) {
			float[] guard = times(turnZ(t.evadeSide), turnY(arm == t.punching ? t.guardTwist * t.ride : t.guardTwist));
			// the shoulder, where the stance put it relative to the neck, carried by the upper back
			float x = arm.x, y = arm.y, z = arm.z;
			arm.x = neckX + top[0] * x + top[1] * y + top[2] * z;
			arm.y = neckY + top[3] * x + top[4] * y + top[5] * z;
			arm.z = neckZ + top[6] * x + top[7] * y + top[8] * z;
			float[] m = times(guard, times(times(turnZ(arm.zRot), turnY(arm.yRot)), turnX(arm.xRot)));
			if (t.evadeSide != 0.0F || t.guardTwist != 0.0F) {
				arm.yRot = -(float) Math.asin(Mth.clamp(m[6], -1.0F, 1.0F));
				arm.xRot = (float) Math.atan2(m[7], m[8]);
				arm.zRot = (float) Math.atan2(m[3], m[0]);
			}
			seat(arm, arm == model.rightArm, m, top, neckX, neckY, neckZ);
		}
	}

	/**
	 * (Jung: "no air between body portions") Keeps an upper arm against the side of the chest. A box arm turned in
	 * or out about its shoulder swings the back of its inside face off the chest; this finds how far the corners of
	 * that face that are beside the chest stand off it, and moves the shoulder in by {@link #SHOULDER_SEAT} of that.
	 * {@code m}: the arm's turn; {@code top}: the upper back's; the neck's place.
	 */
	private static void seat(ModelPart arm, boolean right, float[] m, float[] top, float neckX, float neckY, float neckZ) {
		// the inside face of the upper arm (the part's own box: x from -3 to 1 on the right arm, -1 to 3 on the left;
		// y from 2 above the shoulder down to the elbow; z from -2 to 2), and the chest's side, from the neck
		float inside = right ? 1.0F : -1.0F, chest = right ? -CHEST_SIDE : CHEST_SIDE, off = 0.0F;
		for (float cy : new float[] {-2.0F, ELBOW}) {
			for (float cz : new float[] {-2.0F, 2.0F}) {
				float wx = arm.x - neckX + m[0] * inside + m[1] * cy + m[2] * cz;
				float wy = arm.y - neckY + m[3] * inside + m[4] * cy + m[5] * cz;
				float wz = arm.z - neckZ + m[6] * inside + m[7] * cy + m[8] * cz;
				float bx = top[0] * wx + top[3] * wy + top[6] * wz;
				float by = top[1] * wx + top[4] * wy + top[7] * wz;
				float bz = top[2] * wx + top[5] * wy + top[8] * wz;
				if (Math.abs(bz) <= CHEST_DEPTH && by >= 0.0F && by <= TORSO) {
					off = Math.max(off, right ? chest - bx : bx - chest);
				}
			}
		}
		float in = SHOULDER_SEAT * off * (right ? 1.0F : -1.0F);
		arm.x += top[0] * in;
		arm.y += top[3] * in;
		arm.z += top[6] * in;
	}

	/**
	 * Points one leg: out to the side by {@code spread}, stepped by {@code step} (negative is ahead) the way the boxer
	 * faces, the toes turned by {@code toes}, and the thigh {@code knee} forward the way the toes point (on top of
	 * the walk's own swing). A part turns about Z, then Y, then X, so the three angles are worked out from the whole turn.
	 */
	private static void leg(ModelPart leg, float spread, float step, float toes, float knee) {
		float[] m = times(times(times(turnZ(spread), turnX(step)), turnY(toes)), turnX(leg.xRot - knee));
		leg.yRot = -(float) Math.asin(Mth.clamp(m[6], -1.0F, 1.0F));
		leg.xRot = (float) Math.atan2(m[7], m[8]);
		leg.zRot = (float) Math.atan2(m[3], m[0]);
	}

	// 3 by 3 turns, row by row
	private static float[] turnX(float a) {
		float c = Mth.cos(a), s = Mth.sin(a);
		return new float[] {1, 0, 0, 0, c, -s, 0, s, c};
	}

	private static float[] turnY(float a) {
		float c = Mth.cos(a), s = Mth.sin(a);
		return new float[] {c, 0, s, 0, 1, 0, -s, 0, c};
	}

	private static float[] turnZ(float a) {
		float c = Mth.cos(a), s = Mth.sin(a);
		return new float[] {c, -s, 0, s, c, 0, 0, 0, 1};
	}

	private static float[] times(float[] a, float[] b) {
		float[] out = new float[9];
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 3; col++) {
				out[row * 3 + col] = a[row * 3] * b[col] + a[row * 3 + 1] * b[3 + col] + a[row * 3 + 2] * b[6 + col];
			}
		}
		return out;
	}

	/**
	 * A crouch with a rounded back: the body leans {@code crouch} forward, and half the {@code hunch} more, in one piece
	 * about the hips (no fold of the spine: 0 is returned for {@link #bendLimbs}); the legs stay under the hips, and the
	 * head is left as it is, up.
	 */
	private static float hunch(HumanoidModel<?> model, float crouch, float hunch) {
		// (Andy's pick, 2026-12-18) one piece: the rounded back is leant over whole, never folded halfway down the spine
		TRUNK.pitch += crouch + hunch * 0.5F;
		return 0.0F;
	}

	/**
	 * The Bastion's shoulders rolled forward round the chest ({@link #BASTION_LEAD_ROLL}, {@link #BASTION_REAR_ROLL},
	 * pixels): the arms stay against the body's sides, a little further forward, so the lead forearm can lie across the
	 * belly and the rear glove reach the chin past a body turned side on. The lead upper arm also swings in across the
	 * body by {@code adduct} (radians).
	 */
	private static void rollShoulders(ModelPart lead, ModelPart rear, boolean leadRight, float adduct) {
		lead.z -= BASTION_LEAD_ROLL;
		rear.z -= BASTION_REAR_ROLL;
		// the lead upper arm swung in across the front of the body, so its forearm can reach across the belly
		lead.zRot += leadRight ? -adduct : adduct;
	}

	/** Tips the body and head to the side ({@code amount} radians; positive is the boxer's left). */
	private static void lean(HumanoidModel<?> model, float amount) {
		TRUNK.side += amount;
		TRUNK.headSide += amount * 0.6F;
	}

}
