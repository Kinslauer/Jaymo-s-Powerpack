package com.jaymospowers.client;

import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.DownedStruggle;
import com.jaymospowers.core.wounds.Wounds;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * How a player crawling looks, in place of vanilla's swimming strokes: by the gesture, downed ({@link Downed}: the downed
 * state holds them in the crawl) or on two broken legs. A roll turns the body over once along its length, arms
 * stretched past the head and legs together.
 * <p>
 * (0.15.42) An army crawl: one forearm reaches ahead, lifted off the ground, and plants while the other pulls back under
 * the chest; the opposite knee drives up the side as each arm reaches; the body rocks onto the driving side and the
 * head lifts to look ahead on each pull. A broken arm or leg (Wounds, synced to all) is left to drag (it hangs limp,
 * {@code Dismembered}) and the good ones work harder, the body rocking more onto them. Downed, it's slower and uneven,
 * the breathing laboured; lying still they rest the head, now and then try to push up and sink back. Passed out, they
 * lie limp, the head turned to one side; (Andy, 2026-12-17) knocked out too, and out cold the body moves only when a key
 * is pressed ({@code OutColdTwitch}). Falling down they hit the ground with a jolt. It all eases in and out
 * ({@link PoseBlend}).
 * <p>
 * (0.15.86) Andy (2026-10-22): "legs and torso should go limp when downed ... animate arms dragging you". Downed, the legs
 * and torso go limp and trail along behind (no knees driving, no twist at the waist, only a slight sway from each pull),
 * and the arms haul the body hand over hand, the chest lifting with each pull, quick enough for the slow downed crawl to
 * read as dragging rather than gliding. Sneak (held to give up) no longer flattens the upper body into the ground
 * (vanilla's crouch on a body lying flat): it plays the push-up struggle instead.
 * <p>
 * (0.18.5) Getting up by themselves ({@link Downed#RISING}): pushed up on straight arms, then the knees drawn under and a
 * hand on one knee, then up onto their feet, the whole body turned up off the ground about the feet till it stands. Once
 * up, the swimming tilt vanilla eases out over a few ticks is cancelled ({@link #RISEN_KEY}), so they don't pitch
 * forward again as they stand.
 * <p>
 * (0.19.30) Andy: "realistically animate your hands moving and grabbing and dragging you, same with the prone movement on
 * your back, you shuffle forward with your hips, so you move slower than you would prone on your stomach" (Smart Moving's
 * crawl as the feel to aim for; GPL, so ideas only, nothing of it copied). Each hand now reaches ahead, plants, and stays
 * put on the ground while the body is dragged up past it: the hand's path is solved for the shoulder and a bent elbow
 * ({@link #arm}, folded flat along the ground by {@link KneeBend}), and the stroke is tied to the ground covered so the
 * planted hand doesn't slide. Elbow and the opposite knee go together, high-crawl style, the knee drawn up the side bent
 * and pushing back as that arm pulls. Crawling backward plays it in reverse (the hands push). On the back
 * ({@code Crawl.SUPINE}) it's a hip shuffle: heels dug in ahead, knees up, hands pushing beside the hips while the hips
 * scoot up to the heels ({@link #surge}), then the legs slide out again, and it's slower ({@code Crawl.SUPINE_SPEED}).
 * <p>
 * (0.19.55) Andy: "the animation should change as the strength fades" (Death Engine's crawl as the idea, rebuilt). A downed
 * crawl is drawn by how much strength is left ({@link Downed#strength}, {@link #vigour}): on the first adrenaline the
 * hands claw ahead quick and even, the head up looking for cover, the chest heaving high; as they weaken the reach
 * shortens, the hands slide back along the ground instead of lifting, each pull lingers longer (the hitch), the head
 * hangs, the arms tremble and the breathing slows to deep gasps; nearly spent, the pushes up off the ground come rarely
 * and barely lift.
 */
public final class CrawlPose {
	/**
	 * Strokes per unit of the walk cycle (vanilla's walk is 0.6662; the walk cycle runs 4 a block). (The uneven downed
	 * crawl's hitch on each pull: (0.19.55) {@link #STRONG_HITCH}, by strength.) (0.19.30) One stroke (both hands) is 2 PI / (4 * STROKE) blocks, about 1: each hand is
	 * planted for {@link #PLANTED} of it while the body slides about as far as the hand is dragged under it
	 * ({@link #HAND_REACH} to {@link #HAND_PULL}), so it all but stays put on the ground.
	 */
	static final float STROKE = 1.6F;
	/** Moving: how much of the stroke shows at a crawl's speed (walkAnimationSpeed times this, at the most 1). */
	static final float MOVING_PER_SPEED = 6.0F;
	/**
	 * (0.19.30) The hand's path, in model pixels from the shoulder (out to the side, back toward the feet): reached ahead
	 * beside the head, pulled straight back beside the chest (the elbow out and back), folded beside the face at rest.
	 */
	static final float[] HAND_REACH = {1.0F, -9.4F}, HAND_PULL = {1.0F, -2.8F}, HAND_REST = {0.5F, -6.5F};
	/** (0.19.30) The share of each hand's stroke it's planted and pulling (the rest it's lifted, coming forward). */
	static final float PLANTED = 0.5F;
	/** (0.19.30) Swinging forward, the hand arcs out this far (pixels) and lifts off the ground this much (radians). */
	static final float RECOVER_OUT = 2.0F, RECOVER_LIFT = 0.4F;
	/**
	 * (0.19.55) Spent (no strength left): the hand reaches only this far ahead (pixels out, back), lifts this share of
	 * {@link #RECOVER_LIFT}/{@link #RECOVER_OUT} coming forward (sliding along the ground), and the arms tremble this much
	 * (radians). On adrenaline each pull's hitch is cut to this share.
	 */
	static final float[] HAND_REACH_SPENT = {1.6F, -6.2F};
	static final float SPENT_LIFT = 0.2F, SPENT_TREMBLE = 0.05F, ADRENALINE_HITCH = 0.4F;
	/** (0.19.55) The hitch on each pull: full strength, spent (under 0.5, or the stroke would run backward). */
	static final float STRONG_HITCH = 0.3F, SPENT_HITCH = 0.46F;
	/** (0.19.55) Spent: the head hangs this low at rest (radians), its look ahead on a pull this much of a strong one's. */
	static final float SPENT_HEAD = -0.08F, SPENT_LOOK = 0.3F;
	/** (0.19.55) The chest's heave on a pull, and the push-ups, this much of a strong one's spent; on adrenaline this much more. */
	static final float SPENT_HEAVE = 0.35F, ADRENALINE_HEAVE = 1.4F, SPENT_ATTEMPT = 0.35F;
	/** (0.19.55) Breathing spent: this much deeper and this much slower; on adrenaline this much quicker. */
	static final float SPENT_BREATH_DEPTH = 2.2F, SPENT_BREATH_RATE = 0.5F, ADRENALINE_BREATH_RATE = 1.5F;
	/** (0.19.30) The arm: shoulder to elbow and elbow to fingertips (pixels), and the elbow this far down the arm's box. */
	static final float UPPER_ARM = 4.0F, FOREARM = 6.0F, ELBOW = 4.0F;
	/** A straight arm: shoulder to fingertips (pixels), and no nearer the head than this (radians out from straight ahead). */
	static final float FIST = UPPER_ARM + FOREARM, STRAIGHT_OUT = 0.42F;
	/** (0.19.30) The knee folds the shin back flat along the ground by this much of the thigh's drive (keeps the foot behind). */
	static final float KNEE_FOLD = 1.15F;
	/**
	 * The arms sweep flat along the ground (face down, a roll (z) of PI points an arm ahead past the head, PI/2 straight
	 * out to its side): reached ahead, pulled back to the side, and at rest folded ahead under the head. They dip a little
	 * to the ground (x, - is down) and lift off it coming forward.
	 */
	static final float ARM_DIP = -0.15F;
	/** The knees driven up the side (radians out), at rest and at the drive, and the foot lifted with it. (0.19.30) further. */
	static final float LEG_OUT = 0.1F, KNEE_DRIVE = 0.85F, KNEE_LIFT = 0.1F;
	/** The head: resting, and lifted to look ahead on each pull (radians: -PI/2 looks along the ground). */
	static final float HEAD_REST = -0.75F, HEAD_LOOK = -1.3F, HEAD_DOWN_REST = -0.3F;
	/** The body: rocking onto the driving side (degrees) and twisting at the waist against it (radians). */
	static final float ROCK_DEGREES = 6.0F, TWIST = 0.08F;
	/** A broken limb: the good ones work this much harder, and the body rocks this much more onto them. */
	public static final float HURT_EFFORT = 1.35F, HURT_ROCK = 1.8F;
	/**
	 * (0.15.86) Downed, dragging: strokes per unit of the walk cycle (the downed crawl covers little ground, so the arms
	 * work faster per block), how much of the stroke shows at its speed, the chest heaved up off the ground on each pull
	 * (degrees), and the limp torso's sway (share of {@link #ROCK_DEGREES}).
	 */
	static final float DRAG_STROKE = 0.6F, DRAG_MOVING_PER_SPEED = 8.0F, DRAG_HEAVE = 4.0F, LIMP_ROCK = 0.35F;
	/** (0.19.30) Crawling (not downed), the chest lifts this much on each pull too (degrees). */
	static final float CRAWL_HEAVE = 1.5F;
	/** (0.15.86) Downed, the limp legs trailing: spread apart, toes dragging (x), and the small bounce each pull gives them. */
	static final float LIMP_LEG_OUT = 0.12F, LIMP_LEG_X = 0.08F, LIMP_BOUNCE = 0.06F;
	/** Downed: the breathing (degrees of heave, beats per tick), quicker and deeper than at rest. */
	static final float BREATH_DEGREES = 1.4F, BREATH_RATE = 0.22F;
	/** Downed and lying still: an attempt to push up every this many ticks (give or take), how far up (degrees), how long (ticks). */
	static final float ATTEMPT_EVERY = 220.0F, ATTEMPT_DEGREES = 14.0F, ATTEMPT_TICKS = 40.0F;
	/** The arms pressed straight down for the attempt. */
	static final float PRESS_X = -1.6F, PRESS_OUT = 0.3F;
	/** Falling down: the jolt as the body hits (degrees), how fast it rings (per tick) and dies away (per tick). */
	static final float FALL_JOLT = 7.0F, FALL_RING = 0.9F, FALL_DECAY = 0.25F;
	/**
	 * (0.18.5) Rising: the share of the rise spent pushing up, then kneeling (the rest is standing), how far the body is
	 * turned up by the end of each (degrees: 90 stands), the knees drawn under kneeling (radians), and the hand on the knee.
	 * (0.19.41) Andy: "the get up animation should be more gradual so you are only just getting to your feet as the
	 * animation ends": the stages no longer ease out and pause between them, and the standing straightens steadily right
	 * to the last tick, so they reach their feet as the bar fills, not a second before.
	 */
	static final float PUSH_SHARE = 0.35F, KNEEL_SHARE = 0.75F, PUSH_DEGREES = 30.0F, KNEEL_DEGREES = 62.0F, KNEEL_LEGS = -1.25F,
		KNEE_HAND_X = -0.7F;
	/**
	 * (0.21.39) Let go part way up (Andy: "they fall everytime they let go"): how long the drop back to the ground takes
	 * (ticks). It falls faster as it goes, from wherever the rise had got to.
	 */
	static final float SINK_TICKS = 7.0F;
	/** (0.18.5) How long after rising the leftover swimming tilt is cancelled (ticks). */
	static final long RISEN_TICKS = 30L;
	/** Passed out: the head turned to the side, the arms slack by the body. */
	static final float OUT_HEAD_TURN = 1.1F, OUT_ARM_X = -0.35F, OUT_ARM_OUT = 0.25F;
	/**
	 * (0.21.49) Resting in bed, a hand pressed on a held cut ({@link #stem}), lying face down: the arm's pitch and its roll
	 * in toward the body (radians; the roll is mirrored for the left hand). The body's under the chest, the head's at the
	 * neck, an arm's across to the other arm, a leg's back to the thigh on its own side (and further across for the other
	 * leg). The press throbs this much, this fast.
	 */
	static final float[] STEM_BODY = {-0.35F, -0.6F}, STEM_HEAD = {-2.5F, -0.45F}, STEM_ARM = {-0.7F, -0.95F};
	static final float[] STEM_LEG = {0.45F, 0.12F, 0.3F};
	static final float STEM_THROB = 0.04F, STEM_THROB_RATE = 0.35F;

	/**
	 * {@code roll}: progress through a roll (signed by direction), or null; {@code stride}/{@code speed}: the crawl's walk
	 * cycle; {@code downed}: ticks since they went down, or -1; {@code out}: out cold (passed out or knocked out); {@code broken}: the broken limbs
	 * ({@link Dismember} bits); {@code age}: ticks, for the breathing; {@code id}: the player's entity id; {@code sneak}:
	 * (0.15.86) downed and holding Sneak to give up; {@code back}: (0.18.85) 0 to 1, turned over onto the back; {@code fwd}:
	 * (0.19.30) 1 moving the way they face (head first on the belly, feet first on the back), -1 the other way; {@code vigour}:
	 * (0.19.55) downed, the strength left (0 spent to 1), up to {@code 1 + ADRENALINE} on the first adrenaline; 1 otherwise.
	 * {@code held}: (0.21.49) resting in a bed, the cuts their hands hold shut ({@link DownedStruggle#HOLDING}).
	 */
	public record State(@Nullable Float roll, float stride, float speed, float downed, boolean out, int broken, float age, int id,
		boolean sneak, float rise, float back, float fwd, float vigour, int held, @Nullable GroundRise ground) {
		/** (0.19.55) The strength left, 0 to 1 (adrenaline counts as full). */
		float strength() {
			return Mth.clamp(this.vigour, 0.0F, 1.0F);
		}

		/** (0.19.55) How far into the first adrenaline (1 just down, 0 once it's worn off). */
		float rush() {
			return Mth.clamp((this.vigour - 1.0F) / ADRENALINE, 0.0F, 1.0F);
		}
	}

	/** (0.19.55) On the first adrenaline, {@code vigour} runs this far over 1 (fading as it wears off). */
	static final float ADRENALINE = 0.25F;

	/**
	 * (0.18.85) On the back ({@code Crawl.SUPINE}): turning over takes this long (ticks), twisting about the middle of the
	 * body ({@link #BACK_PIVOT} blocks up it) so you end face up with your feet toward where you look, MGSV-style.
	 */
	static final float BACK_TURN_TICKS = 10.0F, BACK_PIVOT = 0.9F;
	/**
	 * Andy (2026-12-01): "a tap of shift should roll them over like prone, except with a slower, wounded animation". Downed,
	 * the turn takes {@code DownedTurn.TURN_TICKS}: heaved up onto the side over the first {@link #HEAVE_SHARE} of it (to
	 * {@link #HEAVE_TO} of the way over), held there straining while it creeps on to {@link #STALL_TO}, then flopped the rest
	 * of the way over (the limbs: {@link #woundedTurn}).
	 */
	static final float HEAVE_SHARE = 0.35F, STALL_SHARE = 0.7F, HEAVE_TO = 0.42F, STALL_TO = 0.5F;
	/** A downed turn: the hand pushing off the ground, the other arm clutched to the middle (radians), and the strain's tremble. */
	static final float TURN_PUSH_X = -1.6F, TURN_PUSH_OUT = 0.35F, TURN_CLUTCH_X = -1.1F, TURN_CLUTCH_IN = 0.6F, TURN_TREMBLE = 0.06F;
	/** A downed player landing on their back falls back about the feet over this long (ticks since going down, at most). */
	static final float BACK_FALL_TICKS = 40.0F;
	/** The log roll's arms (Snake's, from Metal Gear, as a motion reference): bent up across the chest (pitch) and turned in toward each other (radians). */
	static final float ROLL_ARM_X = -1.35F, ROLL_ARM_IN = 0.6F;
	/** On the back: the head up off the ground looking down past the feet; the arms at rest, or brought up to aim (radians). */
	static final float BACK_HEAD = 0.95F, BACK_ARMS_REST = 0.15F, BACK_ARMS_OUT = 0.18F, BACK_ARMS_AIM = -0.45F;
	/** On the back: one knee up, the other leg out straight (radians). */
	static final float BACK_KNEE_UP = -0.55F, BACK_LEG_OUT = 0.12F;
	/**
	 * (0.19.30) The hip shuffle on the back: hip to heel (pixels, along the ground) with the legs slid out and with the hips
	 * scooted up to the heels; the share of each shuffle the heels are dug in (the hips moving); and strokes per unit of the
	 * walk cycle, set so one shuffle covers the hips' scoot (8.3 pixels: 2 PI / (4 * 8.3/16)).
	 */
	static final float HEEL_FAR = 11.8F, HEEL_NEAR = 3.5F, SCOOT = 0.55F, BACK_STROKE = 3.03F;
	/** (0.19.30) On the back: the hands press down beside the hips as they scoot (radians), and the head nods forward with it. */
	static final float BACK_PUSH = 0.35F, BACK_NOD = 0.15F;
	/** (0.19.9) The neck up the body from the feet, and the eyes out from it (up and ahead, blocks). */
	static final float NECK = 1.5F, EYE_FROM_NECK = 0.25F;
	/** (0.18.85) Player id → how far over onto the back (0 to 1), and when it was last stepped (game time). */
	private static final Map<Integer, float[]> TURNED = new HashMap<>();

	public static final RenderStateDataKey<State> KEY = RenderStateDataKey.create(() -> "jaymospowers:crawl");
	/** (0.18.5) Just risen by themselves: vanilla's swimming tilt, still easing out, is cancelled. */
	static final RenderStateDataKey<Boolean> RISEN_KEY = RenderStateDataKey.create(() -> "jaymospowers:risen");
	/** (0.18.5) Player entity id → the game time they were last seen nearly risen (client side). */
	private static final Map<Integer, Long> RISEN = new HashMap<>();
	/** (0.21.39) Player entity id → how far up their last rise was drawn, and (once let go) when the drop began. */
	private static final Map<Integer, float[]> SINKING = new HashMap<>();

	private static final PoseBlend.Channel BLEND = PoseBlend.channel("crawl");

	private CrawlPose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		// (0.19.62) Skitter crawls as its spider, not as a man on its belly (see XenoFormModels.Skitter)
		if (entity instanceof Player skitter && "skitter".equals(skitter.getAttached(com.jaymospowers.power.xenoform.XenoformState.FORM))
			&& com.jaymospowers.client.power.xenoform.SkitterCeiling.spiderOrRising(skitter)) {
			state.setData(ProneTransition.KEY, null);
			state.setData(ProneHaulPose.KEY, null);
			state.setData(KEY, null);
			state.setData(com.jaymospowers.client.wounds.WallSit.KEY, null);
			state.setData(RISEN_KEY, null);
			return;
		}
		// hauling up a block while prone (ProneHaul), drawn over the crawl
		ProneHaulPose.extract(entity, state, partialTicks);
		// (0.19.9) going down into the crawl or getting up from it
		if (entity instanceof Player p) {
			ProneTransition.extract(p, state, partialTicks);
		} else {
			state.setData(ProneTransition.KEY, null);
		}
		// (0.15.108) climbing in onto the belly from a ledge, LedgePose draws it until the climb is done
		if (!(entity instanceof Player player) || !(Crawl.crawling(player) || Downed.isDowned(player)) || player.isInWater()
			|| com.jaymospowers.core.Ledge.proneClimbing(player)) {
			state.setData(KEY, null);
			state.setData(com.jaymospowers.client.wounds.WallSit.KEY, null);
			Long risen = RISEN.get(entity.getId());
			boolean fresh = risen != null && entity.level().getGameTime() - risen <= RISEN_TICKS;
			if (risen != null && !fresh) {
				RISEN.remove(entity.getId());
			}
			state.setData(RISEN_KEY, fresh && !entity.isInWater() ? Boolean.TRUE : null);
			return;
		}
		state.setData(RISEN_KEY, null);
		long time = player.level().getGameTime();
		Float roll = player == Minecraft.getInstance().player ? CrawlTaps.localRollProgress(time, partialTicks)
			: Crawl.rollProgress(player, time, partialTicks);
		boolean downed = Downed.isDowned(player);
		float since = downed ? Math.max(0.0F, time - Downed.since(player) + partialTicks) : -1.0F;
		Long rising = downed ? player.getAttached(Downed.RISING) : null;
		float rise = rising == null ? -1.0F : Mth.clamp((time - rising + partialTicks) / Downed.riseTicks(player), 0.0F, 1.0F);
		if (rise >= 0.0F && Downed.standless(player)) {
			// (Andy, 2026-11-14: "the struggles should make sense dependent on the context") nothing to stand on: the rise is
			// only its push up onto the arms, held there as they pull themselves together; never the knees or the feet
			rise *= PUSH_SHARE;
		}
		if (rise >= 0.0F && com.jaymospowers.core.limbs.LimbLift.kind(player) != com.jaymospowers.core.limbs.LimbLift.NONE) {
			// (Andy, 2026-12-17) hoisted on limbs of their own: they lie still while the limbs plant round them
			// (client/limbs/LimbPose), and the lift itself is Kitchen's get-up once the hold is done
			rise = 0.0F;
		}
		if (rise >= 0.9F) {
			RISEN.put(player.getId(), time);
		} else if (downed) {
			RISEN.remove(player.getId());
		}
		rise = sink(player.getId(), downed, rise, time + partialTicks);
		// (Andy, 2026-11-15) downed and lying still beside a wall a moment: sat up against it
		com.jaymospowers.client.wounds.WallSit.extract(player, state, partialTicks, rise >= 0.0F);
		if (com.jaymospowers.client.wounds.WallSit.upTheWall(state)) {
			// (Andy, 2026-11-16) rising up the wall they sat against: WallSit draws it, and letting go slides them back down it
			SINKING.remove(player.getId());
			rise = -1.0F;
		}
		// (0.19.30) which way they're going along the body: the way they face, or backing up
		float yaw = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
		double along = -Mth.sin(yaw) * (player.getX() - player.xo) + Mth.cos(yaw) * (player.getZ() - player.zo);
		state.setData(KEY, new State(roll, state.walkAnimationPos, state.walkAnimationSpeed, since, downed && !Downed.awake(player),
			Wounds.brokenLimbs(player), player.tickCount + partialTicks, player.getId(), downed && player.isShiftKeyDown(), rise,
			turned(player, time + partialTicks), along < -1.0E-4 ? -1.0F : 1.0F, vigour(player, since),
			downed ? player.getAttachedOrElse(DownedStruggle.HOLDING, 0) : 0, rise >= 0.0F && GETUP != null ? groundRise(rise) : null));
		// just threw an execution off (both feet driven into them), or kicked at one standing over them
		state.setData(com.jaymospowers.client.wounds.ThrowOffPose.KEY, downed ? com.jaymospowers.client.wounds.ThrowOffPose.of(player, partialTicks) : null);
		state.setData(com.jaymospowers.client.wounds.DownKickPose.KEY, downed ? com.jaymospowers.client.wounds.DownKickPose.of(player, partialTicks) : null);
		// (0.15.86) lying flat, Sneak isn't a crouch: vanilla's would bend the upper body down into the ground
		state.isCrouching = false;
	}

	/**
	 * (0.19.55) How much a downed player has left in them ({@code down} ticks after going down): their strength (0 to 1),
	 * and on the first adrenaline more, from {@code 1 + ADRENALINE} just down to 1 as it wears off. 1 when not downed.
	 */
	static float vigour(Player player, float down) {
		if (down < 0.0F) {
			return 1.0F;
		}
		float strength = Downed.strength(player, down);
		if (strength >= 1.0F && down <= Downed.ADRENALINE_TICKS && !Downed.passedOut(player)) {
			return 1.0F + ADRENALINE * (1.0F - down / Downed.ADRENALINE_TICKS);
		}
		return strength;
	}

	/**
	 * (0.19.9) Andy: "the swap from belly down to belly up prone should move your fov with your head so you can see your
	 * body correctly". First person, turning over: how far the eyes have moved from where they are lying on the belly
	 * (world blocks), following the head round the twist ({@link #rotate}) to where it lies face up behind the hips; or
	 * null lying on the belly. The view keeps where it sits on the belly and moves by this.
	 */
	public static @Nullable Vec3 supineEyeShift(Player player, float partialTicks) {
		if (!Crawl.crawling(player) || player.isInWater() || Downed.isDowned(player) && player.getAttached(Downed.RISING) != null) {
			return null;
		}
		float back = turned(player, player.level().getGameTime() + partialTicks);
		if (back <= 0.0F) {
			return null;
		}
		Vector3f belly = bodyEye(0.0F), shift = bodyEye(back).sub(belly);
		// (vanilla's lying eyes are a little higher than the head on the belly: over on the back, right at the head's own)
		shift.y += (belly.y - player.getEyeHeight(net.minecraft.world.entity.Pose.SWIMMING) / player.getScale()) * back;
		// the body's frame turns with its yaw (as setupRotations does), and with the player's size
		float bodyRot = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
		shift.rotateY((180.0F - bodyRot) * Mth.DEG_TO_RAD).mul(player.getScale());
		return new Vec3(shift.x, shift.y, shift.z);
	}

	/** The neck comes back this far past the eyes (blocks), so looking down past the chin shows chest and no floor between. */
	private static final float CHIN = 0.25F;

	/**
	 * Andy (2026-12-31), on the back: "your head looks detached from the torso, instead of right underneath your chin". First-person
	 * Model slides your drawn body half a block back, right for lying on the belly but short of the view on the back
	 * ({@link #supineEyeShift}), so the chest began well out in front. How far to slide it instead (world blocks), so the neck is under
	 * the view: from {@code current}, its own, as you turn over.
	 */
	public static Vec3 supineBodyOffset(Player player, float partialTicks, Vec3 current) {
		if (supineEyeShift(player, partialTicks) == null) {
			return current;
		}
		float back = turned(player, player.level().getGameTime() + partialTicks);
		Vector3f behind = new Vector3f(0.0F, 0.0F, -bodyEye(0.0F).z + CHIN);
		float bodyRot = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
		behind.rotateY((180.0F - bodyRot) * Mth.DEG_TO_RAD).mul(player.getScale());
		return current.lerp(new Vec3(behind.x, 0.0, behind.z), back);
	}

	/**
	 * (0.19.9) Where the eyes are, {@code back} over onto the back, from the feet in the body's own frame (-Z ahead): up
	 * the body to the neck and out from it as the head is pitched, then through vanilla's crawl tilt and the twist.
	 */
	private static Vector3f bodyEye(float back) {
		float pitch = Mth.lerp(back, HEAD_REST, BACK_HEAD);
		float s = Mth.sin(pitch), c = Mth.cos(pitch);
		Vector3f eye = new Vector3f(0.0F, NECK + EYE_FROM_NECK * (c - s), -EYE_FROM_NECK * (s + c));
		Matrix4f m = new Matrix4f().rotateX(-Mth.HALF_PI).translate(0.0F, -1.0F, 0.3F)
			.translate(0.0F, BACK_PIVOT, 0.0F).rotateZ(Mth.PI * back).rotateY(Mth.PI * back).translate(0.0F, -BACK_PIVOT, 0.0F);
		return m.transformPosition(eye);
	}

	/**
	 * Andy (2026-11-20): "it should also follow the rising head as you get up from downed or wall sit, to provide another
	 * visual indicator for fpv players". First person, getting up off the floor by themselves ({@link Downed#RISING}, or
	 * dropping back from part way up): where the view goes, at the eyes of the body as {@link #rotate} turns it up about
	 * the feet, moved over from where vanilla has it lying ({@code view}) as the push up starts, and at vanilla's standing
	 * eyes once up. Null if they aren't rising. (Against a wall it's WallSit#eye.)
	 */
	public static @Nullable Vec3 riseEye(Player player, float partialTicks, Vec3 view) {
		if (!Downed.isDowned(player) || player.isInWater()) {
			return null;
		}
		long time = player.level().getGameTime();
		Long rising = player.getAttached(Downed.RISING);
		float rise = rising == null ? -1.0F : Mth.clamp((time - rising + partialTicks) / Downed.riseTicks(player), 0.0F, 1.0F);
		if (rise >= 0.0F && Downed.standless(player)) {
			rise *= PUSH_SHARE;
		}
		if (rise >= 0.0F && com.jaymospowers.core.limbs.LimbLift.kind(player) != com.jaymospowers.core.limbs.LimbLift.NONE) {
			rise = 0.0F;
		}
		rise = sink(player.getId(), true, rise, time + partialTicks);
		if (rise < 0.0F) {
			return null;
		}
		// from the eyes stood up (where vanilla's view will be once they are), turned and sized with the body
		Vector3f eye = risingEye(rise).sub(risingEye(1.0F));
		float bodyRot = Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
		eye.rotateY((180.0F - bodyRot) * Mth.DEG_TO_RAD).mul(player.getScale());
		Vec3 at = new Vec3(Mth.lerp(partialTicks, player.xo, player.getX()) + eye.x,
			Mth.lerp(partialTicks, player.yo, player.getY()) + player.getEyeHeight(net.minecraft.world.entity.Pose.STANDING) + eye.y,
			Mth.lerp(partialTicks, player.zo, player.getZ()) + eye.z);
		return view.lerp(at, PoseBlend.smooth(PoseBlend.seg(rise, 0.0F, RISE_VIEW_IN)));
	}

	/** First person, rising: how far into the rise the view has moved over from vanilla's lying view onto the eyes. */
	static final float RISE_VIEW_IN = 0.15F;

	/**
	 * Where the eyes are {@code t} through the rise, from the feet in the body's own frame (-Z ahead): up the body to the
	 * neck and out from it as the head is pitched, through vanilla's crawl tilt and the turn up about the hips
	 * ({@link #rotate}).
	 */
	private static Vector3f risingEye(float t) {
		float degrees = riseDegrees(t);
		float pitch = GETUP != null ? GETUP.partX("head", t) : HEAD_LOOK * (1.0F - degrees / 90.0F);
		float s = Mth.sin(pitch), c = Mth.cos(pitch);
		Vector3f eye = new Vector3f(0.0F, NECK + EYE_FROM_NECK * (c - s), -EYE_FROM_NECK * (s + c));
		Matrix4f m = new Matrix4f().rotateX(-Mth.HALF_PI).translate(0.0F, -1.0F, 0.3F);
		if (GETUP != null) {
			m.mul(groundBody(t, degrees));
		} else {
			float up = degrees / 90.0F;
			m.translate(0.0F, up, -0.3F * up).rotateX(degrees * Mth.DEG_TO_RAD);
		}
		return m.transformPosition(eye);
	}

	/**
	 * (0.18.85) How far over onto the back this player is drawn (0 to 1, eased), stepped toward where they lie. Downed, the
	 * turn is slow and wounded ({@link #wounded}), and one first seen (or just gone down) on their back is drawn there
	 * already, not turned over in front of you.
	 */
	private static float turned(Player player, float now) {
		boolean back = Crawl.supine(player);
		boolean downed = Downed.isDowned(player);
		float[] t = TURNED.get(player.getId());
		if (t == null) {
			if (!back && !downed) {
				return 0.0F;
			}
			// {how far over, last stepped, which way it last went (1 over onto the back, -1 back onto the belly)}
			t = new float[] {downed && back ? 1.0F : 0.0F, now, 1.0F};
			TURNED.put(player.getId(), t);
		}
		float dt = Mth.clamp(now - t[1], 0.0F, 5.0F);
		t[1] = now;
		float ticks = downed ? com.jaymospowers.core.wounds.DownedTurn.TURN_TICKS : BACK_TURN_TICKS;
		if (back && t[0] < 1.0F) {
			t[2] = 1.0F;
		} else if (!back && t[0] > 0.0F) {
			t[2] = -1.0F;
		}
		t[0] = back ? Math.min(1.0F, t[0] + dt / ticks) : Math.max(0.0F, t[0] - dt / ticks);
		if (t[0] <= 0.0F && !back && !downed) {
			TURNED.remove(player.getId());
		}
		if (!downed) {
			return PoseBlend.smooth(t[0]);
		}
		// over onto the back the heave comes first; back onto the belly too, so the curve runs the other way
		return t[2] > 0.0F ? wounded(t[0]) : 1.0F - wounded(1.0F - t[0]);
	}

	/** (Andy, 2026-12-01) A downed turn {@code t} through (0 to 1): how far over it's drawn, heaved, stalled on the side, then flopped over. */
	static float wounded(float t) {
		if (t <= HEAVE_SHARE) {
			return HEAVE_TO * PoseBlend.smooth(t / HEAVE_SHARE);
		}
		if (t <= STALL_SHARE) {
			return Mth.lerp(PoseBlend.smooth((t - HEAVE_SHARE) / (STALL_SHARE - HEAVE_SHARE)), HEAVE_TO, STALL_TO);
		}
		// let go of, it falls the rest of the way: slow at first, then all at once
		float u = (t - STALL_SHARE) / (1.0F - STALL_SHARE);
		return Mth.lerp(u * u, STALL_TO, 1.0F);
	}

	/**
	 * After the swimming tilt the model's Y axis runs head to foot (a turn about it rolls the body over) and +Z is up off
	 * the ground (a turn about X lifts the head end, about the feet).
	 */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		State crawl = state.getData(KEY);
		Float move = state.getData(ProneTransition.KEY);
		if (move != null && (crawl == null || crawl.rise() < 0.0F && crawl.downed() < 0.0F)) {
			// (0.19.9) crouching down into it (or getting up), in place of vanilla's tilt
			ProneTransition.rotate(state, poseStack, move);
			return;
		}
		if (crawl == null && state.getData(RISEN_KEY) != null && state.swimAmount > 0.0F) {
			// (0.18.5) up on their feet: vanilla's tilt (and its shift, while the pose lasts) undone as it eases out
			if (state.isVisuallySwimming) {
				poseStack.translate(0.0F, 1.0F, -0.3F);
			}
			poseStack.rotateDegrees(Axis.XP, 90.0F * state.swimAmount);
			return;
		}
		if (crawl == null || !state.isVisuallySwimming) {
			return;
		}
		if (com.jaymospowers.client.wounds.WallSit.rotatePlayer(state, poseStack)) {
			// (2026-11-15) downed, sat against a wall
			return;
		}
		if (ProneHaulPose.rotate(state, poseStack)) {
			// hauling up a block: the body where the struggle has it
			return;
		}
		if (crawl.rise() >= 0.0F) {
			if (crawl.ground() != null) {
				poseStack.mulPose(crawl.ground().body());
				return;
			}
			// (0.18.5) turned up off the ground about the feet; stood, vanilla's tilt and shift are undone outright
			float up = riseDegrees(crawl.rise()) / 90.0F;
			poseStack.translate(0.0F, up, -0.3F * up);
			poseStack.rotateDegrees(Axis.XP, riseDegrees(crawl.rise()) + Mth.sin(crawl.age() * 2.3F) * 0.6F * (1.0F - crawl.rise()));
			return;
		}
		if (crawl.downed() >= 0.0F && crawl.downed() < BACK_FALL_TICKS && crawl.back() >= 1.0F && state.swimAmount < 1.0F) {
			// (Andy, 2026-12-01) just gone down onto their back: vanilla's tilt (forward, onto the face) undone, and the body
			// falls back about the feet instead, to lie where the turn over would have put it once the tilt is full
			poseStack.translate(0.0F, 1.0F, -0.3F);
			poseStack.rotateDegrees(Axis.XP, 90.0F * state.swimAmount);
			float s = state.swimAmount;
			poseStack.translate(0.0F, 0.3F * s, -0.8F * s);
			poseStack.rotateDegrees(Axis.XP, 90.0F * s);
			return;
		}
		if (crawl.back() > 0.0F) {
			// (0.19.30) the hips scooting up to the heels and resting while the legs slide out: the body drawn a little ahead
			// of or behind where it is, along its length (the way they look; feet first)
			float surge = surge(crawl) * crawl.back();
			if (Math.abs(surge) > 1.0E-4F) {
				poseStack.translate(0.0F, surge, 0.0F);
			}
			// (0.18.85) over onto the back: a twist about the middle, head and feet trading ends as the body rolls face up
			poseStack.translate(0.0F, BACK_PIVOT, 0.0F);
			poseStack.rotateDegrees(Axis.ZP, 180.0F * crawl.back());
			poseStack.rotateDegrees(Axis.YP, 180.0F * crawl.back());
			poseStack.translate(0.0F, -BACK_PIVOT, 0.0F);
		}
		if (crawl.downed() < 0.0F) {
			// (down onto the ground: vanilla's swimmer hangs a little above it)
			poseStack.translate(0.0F, 0.0F, -GROUND * (1.0F - crawl.back()));
		}
		if (crawl.roll() != null) {
			float t = Math.abs(crawl.roll());
			// mostly even, eased a little, so held rolls run into each other without a hitch
			float turn = Mth.lerp(0.35F, t, t * t * (3.0F - 2.0F * t));
			poseStack.rotateDegrees(Axis.YP, Math.signum(crawl.roll()) * 360.0F * turn);
			return;
		}
		PoseBlend.Track track = BLEND.peek(crawl.id());
		float w = track == null ? 0.0F : track.amount();
		float lift = 0.0F, rock = 0.0F;
		if (crawl.downed() >= 0.0F) {
			// the jolt of hitting the ground: the chest bouncing up off it, smaller each time
			lift += FALL_JOLT * (float)Math.exp(-crawl.downed() * FALL_DECAY) * Math.abs(Mth.sin(crawl.downed() * FALL_RING));
			if (!crawl.out()) {
				// laboured breathing, and now and then a try at pushing up; (0.19.55) quick and shallow on adrenaline, slowing to
				// deep gasps as they weaken
				float weak = 1.0F - crawl.strength();
				float depth = Mth.lerp(weak, 1.0F, SPENT_BREATH_DEPTH);
				float rate = BREATH_RATE * Mth.lerp(weak, 1.0F, SPENT_BREATH_RATE) * Mth.lerp(crawl.rush(), 1.0F, ADRENALINE_BREATH_RATE);
				lift += BREATH_DEGREES * depth * (0.5F + 0.5F * Mth.sin(crawl.age() * rate)) * w;
				lift += ATTEMPT_DEGREES * attempt(crawl) * Mth.lerp(weak, 1.0F, SPENT_ATTEMPT) * w;
				// (0.15.86) each arm's pull hauls the chest up off the ground a little; (0.19.55) less as they weaken
				float heave = Mth.lerp(weak, 1.0F, SPENT_HEAVE) * Mth.lerp(crawl.rush(), 1.0F, ADRENALINE_HEAVE);
				lift += DRAG_HEAVE * heave * Math.abs(Mth.sin(phase(crawl))) * moving(crawl) * w;
			} else {
				lift += BREATH_DEGREES * 0.5F * (0.5F + 0.5F * Mth.sin(crawl.age() * BREATH_RATE * 0.5F)) * w;
			}
		} else {
			// (0.19.30) the chest lifts a little as each hand pulls
			lift += CRAWL_HEAVE * Math.abs(Mth.sin(phase(crawl))) * moving(crawl) * w;
		}
		if (!crawl.out()) {
			float phase = phase(crawl);
			rock = ROCK_DEGREES * Mth.sin(phase) * moving(crawl) * hurtRock(crawl) * w;
			if (crawl.downed() >= 0.0F) {
				// (0.15.86) the limp torso only sways with the arms' pull
				rock *= LIMP_ROCK;
			}
		}
		// (0.18.85) on the back there's no chest to heave up or shoulders to rock
		rock *= 1.0F - crawl.back();
		lift *= 1.0F - crawl.back();
		if (Math.abs(rock) > 1.0E-3F) {
			poseStack.rotateDegrees(Axis.YP, rock);
		}
		if (Math.abs(lift) > 1.0E-3F) {
			poseStack.rotateDegrees(Axis.XP, lift);
		}
	}

	/** Right after the model animates (vanilla has just posed the swimming strokes): the crawl's or roll's limbs instead. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		State crawl = state.getData(KEY);
		Float move = state.getData(ProneTransition.KEY);
		if (crawl != null && (crawl.rise() >= 0.0F || crawl.downed() >= 0.0F)) {
			move = null;
		}
		boolean on = crawl != null && state.isVisuallySwimming || move != null;
		PoseBlend.Track track = BLEND.track(state.id, on);
		if (track == null) {
			return;
		}
		if (move != null) {
			// (0.19.9) going down into the crawl or getting up: crouched, then onto the hands
			PoseBlend.Frame f = new PoseBlend.Frame(h);
			ProneTransition.pose(f, move, Boolean.TRUE.equals(state.getData(ProneTransition.SLIDE_KEY)));
			lower(f, state, ProneTransition.lain(state));
			track.apply(h, f, 1.6F);
			ProneTransition.legs(h, state, move);
			neck(h, state);
			return;
		}
		if (!on) {
			// eased out over the swimming strokes; stood up, the model's own pose takes over at once
			if (state.isVisuallySwimming) {
				track.apply(h, null);
			}
			return;
		}
		PoseBlend.Frame f = new PoseBlend.Frame(h);
		if (ProneHaulPose.pose(state, f)) {
			// hauling up a block: the reach, the pull up the face, the knee over the edge
			track.apply(h, f, 2.0F);
			return;
		}
		if (crawl.roll() != null) {
			// log roll, Snake's way: the arms folded in to the chest (round a weapon), legs together
			f.set(PoseBlend.RIGHT_ARM, ROLL_ARM_X, -ROLL_ARM_IN, 0.0F);
			f.set(PoseBlend.LEFT_ARM, ROLL_ARM_X, ROLL_ARM_IN, 0.0F);
			f.set(PoseBlend.RIGHT_LEG, 0.0F, 0.0F, 0.03F);
			f.set(PoseBlend.LEFT_LEG, 0.0F, 0.0F, -0.03F);
			f.set(PoseBlend.BODY + 1, 0.0F);
			track.apply(h, f, 2.0F);
			return;
		}
		if (crawl.out()) {
			// out cold: limp, the arms slack by the body, the head turned to one side on the ground
			f.set(PoseBlend.RIGHT_ARM, OUT_ARM_X, 0.0F, OUT_ARM_OUT);
			f.set(PoseBlend.LEFT_ARM, OUT_ARM_X + 0.1F, 0.0F, -OUT_ARM_OUT * 0.6F);
			f.set(PoseBlend.RIGHT_LEG, 0.05F, 0.0F, 0.12F);
			f.set(PoseBlend.LEFT_LEG, 0.02F, 0.0F, -0.08F);
			f.set(PoseBlend.HEAD, HEAD_DOWN_REST, OUT_HEAD_TURN, 0.0F);
			f.set(PoseBlend.BODY + 1, 0.0F);
			// (Andy, 2026-12-17) moving only as your keys twitch it (OutColdTwitch)
			com.jaymospowers.client.wounds.OutColdTwitchClient.shake(f, crawl.id());
			holdArms(track, crawl.broken());
			lay(track, h, state, f, 0.6F);
			return;
		}
		int broken = crawl.broken();
		boolean rightArm = (broken & Dismember.RIGHT_ARM) == 0, leftArm = (broken & Dismember.LEFT_ARM) == 0;
		if (crawl.rise() >= 0.0F) {
			rise(f, crawl, rightArm, leftArm);
			lay(track, h, state, f, 1.2F);
			return;
		}
		stroke(f, phase(crawl), moving(crawl), broken, crawl.downed() >= 0.0F, elbow(state, true), elbow(state, false), crawl.strength());
		if (rightArm && over(state, crawl, true)) {
			turnOver(f, PoseBlend.RIGHT_ARM, 1.0F, state);
		}
		if (leftArm && over(state, crawl, false)) {
			turnOver(f, PoseBlend.LEFT_ARM, -1.0F, state);
		}
		if (crawl.downed() >= 0.0F) {
			// (0.19.55) weakening, the arms tremble with the effort (still or crawling)
			float tremble = SPENT_TREMBLE * (1.0F - crawl.strength()) * Mth.sin(crawl.age() * 2.1F);
			f.shake(PoseBlend.RIGHT_ARM + 2, tremble);
			f.shake(PoseBlend.LEFT_ARM + 2, -tremble * 0.8F);
		}
		float press = crawl.downed() >= 0.0F ? attempt(crawl) : 0.0F;
		if (press > 0.0F) {
			// the try at pushing up: both (good) arms pressed straight down under the shoulders, head up
			if (rightArm) {
				f.mix(PoseBlend.RIGHT_ARM, PRESS_X, 0.0F, PRESS_OUT, press);
			}
			if (leftArm) {
				f.mix(PoseBlend.LEFT_ARM, PRESS_X, 0.0F, -PRESS_OUT, press);
			}
			f.mix(PoseBlend.HEAD, HEAD_REST, 0.0F, 0.0F, press);
			// trembling with the strain
			float shake = Mth.sin(crawl.age() * 2.3F) * 0.04F * press;
			f.shake(PoseBlend.RIGHT_ARM, shake);
			f.shake(PoseBlend.LEFT_ARM, -shake);
		}
		float back = crawl.back();
		if (back > 0.0F) {
			// (0.18.85) on the back: head up looking down past the feet, one knee raised; the arms at the sides, or up
			// and out toward the feet to aim (a drawn bow, a crossbow or gun held ready)
			boolean aiming = state.isUsingItem || aims(state.rightArmPose) || aims(state.leftArmPose);
			// (0.19.30) the belly crawl's stroke (laid past the springs) fades out as they turn over
			for (int i = PoseBlend.RIGHT_ARM; i < PoseBlend.HIP_PITCH; i++) {
				f.raw[i] *= 1.0F - back;
			}
			// (0.19.30) the hip shuffle: heels dug in ahead, the hands pressing down by the hips as they scoot up to them
			float m = moving(crawl);
			float u = backCycle(crawl);
			float push = m * Mth.sin(Mth.PI * Math.min(1.0F, u / SCOOT));
			if (u >= SCOOT) {
				push = 0.0F;
			}
			float arms = aiming ? BACK_ARMS_AIM : BACK_ARMS_REST + BACK_PUSH * push;
			float armsOut = BACK_ARMS_OUT + 0.15F * push;
			f.mix(PoseBlend.HEAD, BACK_HEAD + BACK_NOD * push, f.vanilla(PoseBlend.HEAD + 1) * 0.3F, 0.0F, back);
			f.mix(PoseBlend.RIGHT_ARM, arms, aiming ? -0.1F : 0.0F, aiming ? 0.05F : armsOut, back);
			f.mix(PoseBlend.LEFT_ARM, arms, aiming ? 0.25F : 0.0F, aiming ? -0.05F : -armsOut, back);
			float right = backThigh(crawl, true), left = backThigh(crawl, false);
			f.mix(PoseBlend.RIGHT_LEG, -right, 0.0F, BACK_LEG_OUT, back);
			f.mix(PoseBlend.LEFT_LEG, -left, 0.0F, -BACK_LEG_OUT, back);
		}
		float prop = prop(f, state, crawl, back);
		aimGuns(f, state, crawl, back, prop, rightArm, leftArm);
		if (crawl.downed() >= 0.0F && back > 0.0F && back < 1.0F) {
			woundedTurn(f, crawl, back, rightArm, leftArm);
		}
		if (crawl.held() != 0 && crawl.downed() >= 0.0F) {
			stem(f, crawl, rightArm, leftArm);
		}
		Float threw = state.getData(com.jaymospowers.client.wounds.ThrowOffPose.KEY);
		if (threw != null) {
			// the kick that threw the execution off; with a leg broken, both arms shove instead
			if ((broken & Dismember.LEGS) != 0) {
				com.jaymospowers.client.wounds.ThrowOffPose.shove(f, threw, back >= 0.5F);
			} else {
				com.jaymospowers.client.wounds.ThrowOffPose.kick(f, threw, back >= 0.5F);
			}
			lay(track, h, state, f, 2.4F);
			return;
		}
		com.jaymospowers.client.wounds.DownKickPose.Kick kick = state.getData(com.jaymospowers.client.wounds.DownKickPose.KEY);
		if (kick != null) {
			com.jaymospowers.client.wounds.DownKickPose.pose(f, kick, back >= 0.5F);
			lay(track, h, state, f, 2.8F);
			return;
		}
		if (crawl.downed() < 0.0F) {
			track.hold(PoseBlend.HEAD);
			track.hold(PoseBlend.RIGHT_ARM);
			track.hold(PoseBlend.LEFT_ARM);
		} else {
			holdArms(track, broken);
		}
		lay(track, h, state, f, crawl.downed() >= 0.0F ? 0.7F : 1.0F);
		if (prop > 0.0F && com.jaymospowers.client.power.web.FirstPersonCompat.isCameraBody(state)) {
			// (in your own view the elbows up by your face would fill both sides of it: there they stay down by the chest)
			if (!gunArm(state, true)) {
				h.rightArm.xRot += (over(state, crawl, true) ? -PROP_ARMS : PROP_ARMS) * prop * track.amount();
			}
			if (!gunArm(state, false)) {
				h.leftArm.xRot += (over(state, crawl, false) ? -PROP_ARMS : PROP_ARMS) * prop * track.amount();
			}
		}
	}

	/**
	 * Going down, vanilla's swimming stroke turns the arms half round under the pose over half a second: left to lag behind that, they
	 * hung straight down through the ground. Their springs are at the angles themselves (a broken arm's goes along with the model's).
	 */
	private static void holdArms(PoseBlend.Track track, int broken) {
		if ((broken & Dismember.RIGHT_ARM) == 0) {
			track.hold(PoseBlend.RIGHT_ARM);
		}
		if ((broken & Dismember.LEFT_ARM) == 0) {
			track.hold(PoseBlend.LEFT_ARM);
		}
	}

	/**
	 * (Andy, 2026-12-01) Downed, part way over ({@code back}): one hand pushing hard off the ground, the other arm clutched
	 * to the middle (a broken arm is the one clutched, a good one pushes), a knee drawn up to lever the hips over, the head
	 * tucked, all of it trembling with the strain; most of it on the side, gone again once they're over.
	 */
	private static void woundedTurn(PoseBlend.Frame f, State crawl, float back, boolean rightArm, boolean leftArm) {
		float w = Mth.sin(Mth.PI * back);
		boolean pushRight = rightArm || !leftArm;
		float tremble = TURN_TREMBLE * Mth.sin(crawl.age() * 2.3F) * w;
		if (pushRight) {
			f.mix(PoseBlend.RIGHT_ARM, TURN_PUSH_X, 0.0F, TURN_PUSH_OUT, w);
			f.mix(PoseBlend.LEFT_ARM, TURN_CLUTCH_X, 0.0F, TURN_CLUTCH_IN, w);
		} else {
			f.mix(PoseBlend.LEFT_ARM, TURN_PUSH_X, 0.0F, -TURN_PUSH_OUT, w);
			f.mix(PoseBlend.RIGHT_ARM, TURN_CLUTCH_X, 0.0F, -TURN_CLUTCH_IN, w);
		}
		f.shake(PoseBlend.RIGHT_ARM, tremble);
		f.shake(PoseBlend.LEFT_ARM, -tremble);
		f.mix(PoseBlend.RIGHT_LEG, -0.6F, 0.0F, 0.1F, w);
		f.mix(PoseBlend.LEFT_LEG, -0.1F, 0.0F, -0.08F, w);
		f.mix(PoseBlend.HEAD, 0.35F, 0.0F, 0.0F, w);
		f.shake(PoseBlend.HEAD, tremble * 0.5F);
	}

	/**
	 * (Andy, 2026-11-15) Lays a downed player's limbs on, gone over to the sit's as far as they're getting up against a
	 * wall (WallSit), with what the crawl shook on past the springs going with them.
	 */
	private static void lay(PoseBlend.Track track, HumanoidModel<?> h, AvatarRenderState state, PoseBlend.Frame f, float stiffness) {
		float sat = com.jaymospowers.client.wounds.WallSit.posePlayer(state, f);
		if (sat > 0.0F) {
			for (int i = 0; i < f.raw.length; i++) {
				f.raw[i] *= 1.0F - sat;
			}
		}
		track.apply(h, f, Mth.lerp(sat, stiffness, 1.0F));
		if (sat > 0.0F && !PosedCopy.of(h)) {
			// (its head hung forward off the neck, clear of the wall)
			h.head.z -= com.jaymospowers.client.wounds.WallSit.headForward(state);
			// the arms and legs right where the sit has them, not trailing on the springs: a hand on the floor stays put as the
			// body moves over it, the legs stay along the floor as it sits up
			float w = track.amount();
			pin(h.rightArm, f, PoseBlend.RIGHT_ARM, w, sat);
			pin(h.leftArm, f, PoseBlend.LEFT_ARM, w, sat);
			pin(h.rightLeg, f, PoseBlend.RIGHT_LEG, w, sat);
			pin(h.leftLeg, f, PoseBlend.LEFT_LEG, w, sat);
		}
		neck(h, state);
	}

	/** Half the head's width and depth, half the chest's depth, and how deep the one may be in the other (pixels). */
	private static final float HEAD_HALF = 4.0F, CHEST_HALF = 2.0F, NECK_IN = 0.3F;
	// (the render thread's own, used over and over)
	private static final org.joml.Quaternionf NECK_TURN = new org.joml.Quaternionf(), CHEST_TURN = new org.joml.Quaternionf();
	private static final Vector3f NAPE = new Vector3f(), OUT_OF = new Vector3f();

	/** How high a cape's collar lies on the back, and how much less a head over one is tipped back at the most, before it's raised (pixels, radians). */
	private static final float COLLAR = 1.5F, LESS = 20.0F * Mth.DEG_TO_RAD;

	/** A head tipped far back (on the belly, looking ahead) has its lower edge in the upper back: it's raised off it, as little as does it. */
	public static void neck(HumanoidModel<?> h, LivingEntityRenderState state) {
		if (PosedCopy.of(h)) {
			return;
		}
		float off = CHEST_HALF - NECK_IN;
		if (h.head.xRot < 0.0F && state instanceof AvatarRenderState avatar && caped(avatar)) {
			off += COLLAR;
			float tip = h.head.xRot, less = Math.min(LESS, -tip), in = in(h, off);
			h.head.xRot = tip + less;
			if (in <= 0.0F) {
				h.head.xRot = tip;
			} else if (in(h, off) <= 0.0F) {
				float from = 0.0F;
				for (int i = 0; i < 6; i++) {
					float half = (from + less) * 0.5F;
					h.head.xRot = tip + half;
					if (in(h, off) > 0.0F) {
						from = half;
					} else {
						less = half;
					}
				}
				h.head.xRot = tip + less;
			}
		}
		float in = in(h, off);
		if (in > 0.0F) {
			CHEST_TURN.conjugate().transform(OUT_OF.set(0.0F, 0.0F, Math.min(in, CHEST_HALF)));
			h.head.x += OUT_OF.x;
			h.head.y += OUT_OF.y;
			h.head.z += OUT_OF.z;
		}
	}

	/** How far the head's lower edge is under {@code off} over the middle of the chest (pixels); {@link #CHEST_TURN} is turned back from it after. */
	private static float in(HumanoidModel<?> h, float off) {
		CHEST_TURN.rotationZYX(h.body.zRot, h.body.yRot, h.body.xRot).conjugate();
		NECK_TURN.rotationZYX(h.head.zRot, h.head.yRot, h.head.xRot);
		float in = 0.0F;
		for (int side = -1; side < 2; side += 2) {
			NECK_TURN.transform(NAPE.set(side * HEAD_HALF, 0.0F, HEAD_HALF)).add(h.head.x - h.body.x, h.head.y - h.body.y, h.head.z - h.body.z);
			CHEST_TURN.transform(NAPE);
			if (NAPE.y > 0.0F) {
				in = Math.max(in, off - NAPE.z);
			}
		}
		return in;
	}

	/** Whether a cape lies on its back: its own, a costume's, or one worn in its place. */
	private static boolean caped(AvatarRenderState state) {
		com.jaymospowers.costume.CostumeDesign costume = state.getData(com.jaymospowers.client.costume.CostumeClient.KEY);
		return costume != null && costume.cape() != com.jaymospowers.costume.CostumeDesign.Cape.NONE || state.showCape && state.skin != null && state.skin.cape() != null
			|| com.jaymospowers.client.baubles.WornLooks.capes(state);
	}

	/** {@code part} moved {@code t} of the way to where {@code f} has it (laid on by the track's weight {@code w}). */
	private static void pin(ModelPart part, PoseBlend.Frame f, int slot, float w, float t) {
		part.xRot = Mth.lerp(t, part.xRot, f.vanilla(slot) + (f.get(slot) - f.vanilla(slot)) * w);
		part.yRot = Mth.lerp(t, part.yRot, f.vanilla(slot + 1) + (f.get(slot + 1) - f.vanilla(slot + 1)) * w);
		part.zRot = Mth.lerp(t, part.zRot, f.vanilla(slot + 2) + (f.get(slot + 2) - f.vanilla(slot + 2)) * w);
	}

	/**
	 * (0.21.49) Andy: "animate the hands moving to stem the bleeding". Resting in bed and holding still, each hand presses
	 * on a cut it holds shut ({@code DownedStruggle#HOLDING}): under the chest for the body, up to the neck for the head,
	 * back to the thigh for a leg or foot, across to the other arm for an arm; both hands on a stump. The press throbs a
	 * little with the heartbeat. The track's own stiffness eases the hands there and away.
	 */
	private static void stem(PoseBlend.Frame f, State crawl, boolean rightArm, boolean leftArm) {
		float throb = STEM_THROB * Mth.sin(crawl.age() * STEM_THROB_RATE);
		// the right hand takes the first cut it can reach (not on its own arm), the left the next
		boolean rightFree = rightArm, leftFree = leftArm;
		for (BodyPart part : STEM_ORDER) {
			if ((crawl.held() & 1 << part.ordinal()) == 0) {
				continue;
			}
			boolean right;
			if (rightFree && part != BodyPart.RIGHT_ARM) {
				right = true;
			} else if (leftFree && part != BodyPart.LEFT_ARM) {
				right = false;
			} else {
				continue;
			}
			float[] to = stemTo(part, right);
			f.mix(right ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, to[0] + throb, to[1], to[2], 1.0F);
			if (right) {
				rightFree = false;
			} else {
				leftFree = false;
			}
		}
	}

	/** Where a hand goes to press on {@code part} (the arm's pitch, yaw, roll), the {@code right} hand or the left. */
	private static float[] stemTo(BodyPart part, boolean right) {
		float side = right ? 1.0F : -1.0F;
		return switch (part) {
			case HEAD -> new float[] {STEM_HEAD[0], 0.0F, STEM_HEAD[1] * side};
			case LEFT_ARM, RIGHT_ARM -> new float[] {STEM_ARM[0], 0.0F, STEM_ARM[1] * side};
			case LEFT_LEG, RIGHT_LEG, LEFT_FOOT, RIGHT_FOOT -> {
				// back along the side the leg is on: a reach across for the other one
				boolean own = right == (part == BodyPart.RIGHT_LEG || part == BodyPart.RIGHT_FOOT);
				yield new float[] {STEM_LEG[0], 0.0F, (own ? STEM_LEG[1] : -STEM_LEG[2]) * side};
			}
			default -> new float[] {STEM_BODY[0], 0.0F, STEM_BODY[1] * side};
		};
	}

	/** Which held cut the hands go to first. */
	private static final BodyPart[] STEM_ORDER = {BodyPart.BODY, BodyPart.HEAD, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG,
		BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT};

	/**
	 * Andy (2026-12-31): "the prone model could use work, keeping the user's head elevated so they can look at and see their target".
	 * On the belly the chest is up off the ground on the elbows (bent at the waist, the legs flat), less of it crawling, and the head
	 * is up, facing where they look. How far the chest is up (radians).
	 */
	private static float prop(PoseBlend.Frame f, AvatarRenderState state, State crawl, float back) {
		if (crawl.downed() >= 0.0F || back >= 1.0F) {
			return 0.0F;
		}
		float up = 1.0F - back, moving = moving(crawl), lift = Mth.lerp(moving, PROP, PROP_CRAWL) * up;
		float blade = bladed(state) * up;
		f.set(PoseBlend.HIP_PITCH, -lift);
		f.set(PoseBlend.HIP_ROLL, blade);
		f.mix(PoseBlend.HEAD, -Mth.HALF_PI + lift + Mth.clamp(state.xRot * Mth.DEG_TO_RAD, -GUN_PITCH, PROP_DOWN), 0.0F,
			-Mth.clamp(state.yRot * Mth.DEG_TO_RAD, -GUN_YAW, GUN_YAW) - blade, up);
		// (empty hands and one-handed things: the arms reach down to the ground from the raised shoulders)
		if (!gunArm(state, true)) {
			f.add(PoseBlend.RIGHT_ARM, over(state, crawl, true) ? PROP_ARMS * lift : -PROP_ARMS * lift);
		}
		if (!gunArm(state, false)) {
			f.add(PoseBlend.LEFT_ARM, over(state, crawl, false) ? PROP_ARMS * lift : -PROP_ARMS * lift);
		}
		return lift;
	}

	/** How far the shoulders are turned on the belly behind a long gun, the main hand's back and the other's ahead (radians, about the ground's up). */
	private static float bladed(AvatarRenderState state) {
		return !twoHanded(state) ? 0.0F : state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT ? -PROP_BLADE : PROP_BLADE;
	}

	/** How far vanilla's swimming tilt leaves the belly off the ground (blocks). */
	static final float GROUND = 0.16F;
	/** The chest's rise on the elbows, still and crawling; how far down the head follows the look; the arms' reach down for it; the shoulders' turn (radians). */
	private static final float PROP = 0.38F, PROP_CRAWL = 0.2F, PROP_DOWN = 0.5F, PROP_ARMS = 2.0F, PROP_BLADE = 0.35F;

	/** Lying with a gun that takes both hands: the main hand's, and no other gun in the other. */
	private static boolean twoHanded(AvatarRenderState state) {
		return gunArm(state, true) && gunArm(state, false) && !com.jaymospowers.client.armory.TaczFirstPerson.isGun(
			state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT ? state.leftHandItemStack : state.rightHandItemStack);
	}

	/**
	 * Andy (2026-12-31): "when prone, the arms should face front in third person too". A gun's arm lies out ahead of the head on the
	 * belly, or up over the feet on the back, and follows the look; a long gun has both hands on it. Crawling, the arms still work a
	 * little at it. {@code rightArm}, {@code leftArm}: not broken.
	 */
	private static void aimGuns(PoseBlend.Frame f, AvatarRenderState state, State crawl, float back, float prop, boolean rightArm, boolean leftArm) {
		state.setData(HOLD_KEY, null);
		state.setData(LOADING_KEY, null);
		boolean right = gunArm(state, true), left = gunArm(state, false);
		if (!right && !left) {
			return;
		}
		boolean mainRight = state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT;
		float t = 1.0F - GUN_CRAWL * moving(crawl);
		float pitch = state.xRot * Mth.DEG_TO_RAD, yaw = Mth.clamp(state.yRot * Mth.DEG_TO_RAD, -GUN_YAW, GUN_YAW);
		// (from the shoulders: past the head on the belly, half a turn round from hanging; along the legs on the back, clear of the knee)
		float x = Mth.lerp(back, -Mth.PI + prop + Mth.clamp(pitch, -GUN_PITCH, 0.1F), Mth.clamp(pitch, -GUN_PITCH, 0.0F) - GUN_OVER_KNEE);
		float z = Mth.lerp(back, -yaw, yaw) - bladed(state) * (1.0F - back);
		// (inward is a roll the other way on the back, where the arms point down the body)
		float in = Mth.lerp(back, 1.0F, -1.0F);
		net.minecraft.world.entity.Entity who = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(state.id);
		float ram = com.jaymospowers.client.armory.TaczOneHand.ramming(who);
		if (rightArm && leftArm && twoHanded(state)) {
			float passing = com.jaymospowers.client.armory.TaczOneHand.passing(who);
			float length = LongGunHold.length(com.jaymospowers.armory.TaczGuns.flintlockName(mainRight ? state.rightHandItemStack : state.leftHandItemStack));
			LongGunHold hold = LongGunHold.of(x, z, mainRight, back, Float.isNaN(passing) ? ram : Float.NaN, Float.NaN, length);
			f.mix(PoseBlend.RIGHT_ARM, hold.right().x, hold.right().y, hold.right().z, 1.0F);
			f.mix(PoseBlend.LEFT_ARM, hold.left().x, hold.left().y, hold.left().z, 1.0F);
			if (!Float.isNaN(passing)) {
				// (past the springs: they'd trail behind the gun, and it's placed by where the arm is)
				LongGunHold at = LongGunHold.of(x, z, mainRight, back, Float.NaN, passing, length);
				for (int i = 0; i < 3; i++) {
					f.shake(PoseBlend.RIGHT_ARM + i, at.right().get(i) - hold.right().get(i));
					f.shake(PoseBlend.LEFT_ARM + i, at.left().get(i) - hold.left().get(i));
				}
				hold = at;
			}
			state.setData(HOLD_KEY, hold);
			float kick = com.jaymospowers.client.armory.TaczOneHand.jump(who, !mainRight) * 0.5F;
			f.shake(PoseBlend.RIGHT_ARM, -kick);
			f.shake(PoseBlend.LEFT_ARM, -kick);
			return;
		}
		if (right && rightArm) {
			f.mix(PoseBlend.RIGHT_ARM, x, 0.0F, z + in * GUN_IN, t);
			f.shake(PoseBlend.RIGHT_ARM, -com.jaymospowers.client.armory.TaczOneHand.jump(who, false));
		}
		if (left && leftArm) {
			f.mix(PoseBlend.LEFT_ARM, x, 0.0F, z - in * GUN_IN, t);
			f.shake(PoseBlend.LEFT_ARM, -com.jaymospowers.client.armory.TaczOneHand.jump(who, true));
		}
		mainRight ^= com.jaymospowers.armory.TwinGuns.traded(who);
		if (!Float.isNaN(ram) && (mainRight ? leftArm : rightArm)) {
			// loading a pistol: the other hand comes across to its muzzle and works the ramrod
			state.setData(LOADING_KEY, Boolean.TRUE);
			f.mix(mainRight ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM, x + ram * GUN_RAM, 0.0F, z + (mainRight ? -in : in) * GUN_ACROSS, 1.0F);
		}
	}

	/** Loading a pistol lying down: the other arm is brought across to it ({@link #aimGuns}), straight. */
	private static final RenderStateDataKey<Boolean> LOADING_KEY = RenderStateDataKey.create(() -> "jaymospowers:loading_lying");
	/** How far that arm comes across, and works either way (radians). */
	private static final float GUN_ACROSS = 0.45F, GUN_RAM = 0.16F;

	/** Whether this arm is out with a gun lying down ({@link #aimGuns}): its own, or the main hand's long one it steadies. */
	private static boolean gunArm(AvatarRenderState state, boolean right) {
		net.minecraft.world.item.ItemStack own = right ? state.rightHandItemStack : state.leftHandItemStack, other = right ? state.leftHandItemStack : state.rightHandItemStack;
		if (com.jaymospowers.client.armory.TaczFirstPerson.isGun(own)) {
			return true;
		}
		return right != (state.mainArm == net.minecraft.world.entity.HumanoidArm.RIGHT) && com.jaymospowers.client.armory.TaczFirstPerson.isGun(other)
			&& !com.jaymospowers.armory.TwinGuns.pistol(other);
	}

	/** Both hands on a long gun lying down, as {@link #aimGuns} last had them; none otherwise. */
	private static final RenderStateDataKey<LongGunHold> HOLD_KEY = RenderStateDataKey.create(() -> "jaymospowers:long_gun_lying");

	/** The hold {@code renderState} is drawn with now, or null. */
	private static @Nullable LongGunHold hold(Object renderState) {
		return renderState instanceof AvatarRenderState state && state.isVisuallySwimming && state.getData(KEY) instanceof State crawl
			&& crawl.roll() == null && !crawl.out() && crawl.rise() < 0.0F && state.getData(ProneTransition.KEY) == null ? state.getData(HOLD_KEY) : null;
	}

	/** Right after a held item is brought to {@code arm}'s hand ({@code drawn}: that arm as it's drawn, if it's known): a long gun lying down goes on to the bent arm's, level with the look, any other weapon flat along the ground. */
	public static void gunInHand(Object renderState, net.minecraft.world.entity.HumanoidArm arm, @Nullable ModelPart drawn, PoseStack pose) {
		LongGunHold hold = hold(renderState);
		if (hold != null && arm == ((AvatarRenderState) renderState).mainArm) {
			pose.mulPose(hold.gun());
		}
		if (renderState instanceof AvatarRenderState state && hold == null) {
			weaponFlat(state, arm, drawn, pose);
		}
	}

	/** How near straight ahead an arm in stiff plates lies, as far as the sweep of any other goes past its own nearest (radians, and a share of it). */
	private static final float PLATED_OUT = 0.2F, PLATED_SWEEP = 0.3F;

	/**
	 * Going down into the crawl or getting up from it, the arms, the chest and the head already as far ({@code w}) as they'll be lying: planted
	 * straight down under the shoulders to the end, the arms stood in the ground.
	 */
	private static void lower(PoseBlend.Frame f, AvatarRenderState state, float w) {
		State crawl = state.getData(KEY);
		// (someone who gets up as they crawl has their arms go on with the stroke while they come in)
		float moving = Math.min(1.0F, state.walkAnimationSpeed * MOVING_PER_SPEED);
		for (int i = 0; i < 2 && w > 0.0F; i++) {
			boolean right = i == 0;
			int arm = right ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM;
			if (crawl != null && (crawl.broken() & (right ? Dismember.RIGHT_ARM : Dismember.LEFT_ARM)) != 0) {
				continue;
			}
			float[] planted = {f.get(arm), f.get(arm + 1), f.get(arm + 2)};
			armOnto(f, arm, handAt(state, right), moving, elbow(state, right), right ? 1.0F : -1.0F, 1.0F);
			boolean over = gunArm(state, right) || over(state, crawl, right);
			if (over) {
				turnOver(f, arm, right ? 1.0F : -1.0F, state);
			}
			f.add(arm, over ? PROP_ARMS * PROP : -PROP_ARMS * PROP);
			f.mix(arm, planted[0], planted[1], planted[2], 1.0F - w);
			f.raw[arm] *= w;
			f.raw[arm + 2] *= w;
		}
		f.set(PoseBlend.HIP_PITCH, Mth.lerp(w, f.get(PoseBlend.HIP_PITCH), -PROP));
		f.mix(PoseBlend.HEAD, -Mth.HALF_PI + PROP + Mth.clamp(state.xRot * Mth.DEG_TO_RAD, -GUN_PITCH, PROP_DOWN), 0.0F,
			-Mth.clamp(state.yRot * Mth.DEG_TO_RAD, -GUN_YAW, GUN_YAW), w);
	}

	/** Where a hand is in the crawl's stroke, for someone on the way down into it or up from it. */
	private static float handAt(AvatarRenderState state, boolean right) {
		return cycle(state.walkAnimationPos * STROKE + (right ? 0.0F : Mth.PI));
	}

	/** Whether someone on the way down into the crawl or up from it takes the steps of that: their feet are seen to. */
	public static boolean stepping(Object renderState) {
		return onTheWay(renderState) && ProneTransition.steps((AvatarRenderState) renderState);
	}

	/** Whether someone is on the way down into the crawl by themselves, or up from it: no hand or foot is at one spot yet. */
	public static boolean onTheWay(Object renderState) {
		return renderState instanceof AvatarRenderState state && state.getData(ProneTransition.KEY) != null
			&& !(state.getData(KEY) instanceof State crawl && (crawl.rise() >= 0.0F || crawl.downed() >= 0.0F));
	}

	/** A weapon in a hand lying down is turned in the fist, up off the ground by this much over level (radians), at most so far past the arm's line. */
	private static final float FLAT_UP = 0.06F, FLAT_MOST = 0.9F;

	/** Whether {@code renderState} is down in the crawl, on its belly, with this arm straight along the ground: it's to be kept out of it ({@code PoseGuard}). */
	public static boolean straightArm(Object renderState, boolean right) {
		if (renderState instanceof AvatarRenderState down && onTheWay(down)) {
			return ProneTransition.lain(down) > 0.0F && !elbow(down, right) && !gunArm(down, right)
				&& !(down.getData(KEY) instanceof State crawl && (crawl.broken() & (right ? Dismember.RIGHT_ARM : Dismember.LEFT_ARM)) != 0);
		}
		return renderState instanceof AvatarRenderState state && state.isVisuallySwimming && state.getData(KEY) instanceof State crawl && crawl.back() < 0.5F
			&& crawl.rise() < 0.0F && crawl.roll() == null && (crawl.broken() & (right ? Dismember.RIGHT_ARM : Dismember.LEFT_ARM)) == 0
			&& !elbow(state, right) && !gunArm(state, right) && state.getData(ProneTransition.KEY) == null
			&& com.jaymospowers.client.wounds.WallSit.taken(state) <= 0.0F;
	}

	/**
	 * Whether this arm lies the other way up ({@link #turnOver}): straight, in stiff plates or with something in its hand, and the body not
	 * downed (who gets up from it by other poses).
	 */
	private static boolean over(AvatarRenderState state, @Nullable State crawl, boolean right) {
		return !gunArm(state, right) && (com.jaymospowers.client.fight.PoseGuard.stiff(state)
			|| !elbow(state, right) && (crawl == null || crawl.downed() < 0.0F));
	}

	/**
	 * A straight arm turned half round its own length, as if it had gone up in front and not out to the side: the plate on its shoulder stays
	 * outside and off the head, and a blade comes down with the arm level all the way. In stiff plates it lies nearer straight ahead: out to
	 * the side, the plate on the shoulder turns into the chest's.
	 */
	private static void turnOver(PoseBlend.Frame f, int arm, float side, AvatarRenderState state) {
		float out = Mth.PI - side * f.get(arm + 2);
		if (com.jaymospowers.client.fight.PoseGuard.stiff(state)) {
			out = PLATED_OUT + PLATED_SWEEP * (out - STRAIGHT_OUT);
			f.raw[arm + 2] *= PLATED_SWEEP;
		}
		f.set(arm, -Mth.PI - f.get(arm), f.get(arm + 1), -side * out);
		f.raw[arm] = -f.raw[arm];
	}

	/** Lying down a weapon's point is this far in from straight ahead (radians): the other end of a long one stays off the trunk and the knee. */
	private static final float POINTS_IN = 0.15F, MOST_ROUND = 1.2F;
	/** Where the line of a held weapon is, off the middle of the fist it's turned about (pixels). */
	private static final float LINE_IN = 0.5F, LINE_UP = -2.0F;
	/** How far a weapon on its flat comes down into the fist, which its height reached before (pixels). */
	private static final float INTO_FIST = 1.4F;
	// (the render thread's own, used over and over)
	private static final org.joml.Quaternionf ROUND = new org.joml.Quaternionf();
	private static final Vector3f UP = new Vector3f(), AHEAD = new Vector3f(), LEVEL = new Vector3f();

	/**
	 * Lying down, the blade points on along the body, level, and lies on its flat: straight out of the fist, it stood in the ground, a wide guard did
	 * even so, and a shaft that went on along an arm out to the side went through the trunk.
	 */
	private static void weaponFlat(AvatarRenderState state, net.minecraft.world.entity.HumanoidArm arm, @Nullable ModelPart drawn, PoseStack pose) {
		boolean right = arm == net.minecraft.world.entity.HumanoidArm.RIGHT;
		net.minecraft.world.item.ItemStack stack = right ? state.rightHandItemStack : state.leftHandItemStack;
		PoseBlend.Track track = BLEND.peek(state.id);
		if (track == null || state.isUsingItem || gunArm(state, right) || com.jaymospowers.fight.Style.of(stack) == null) {
			return;
		}
		State crawl = state.getData(KEY);
		boolean onTheWay = onTheWay(state);
		float w = (onTheWay ? track.amount() : Math.min(state.swimAmount, track.amount())) * (1.0F - com.jaymospowers.client.wounds.WallSit.taken(state));
		if (crawl != null) {
			w *= (1.0F - crawl.back()) * (1.0F - PoseBlend.seg(crawl.rise(), 0.0F, PUSH_SHARE * 0.6F));
		}
		if (w <= 0.0F) {
			return;
		}
		// (up as the arm sees it: down the arm is +y, out of the back of the hand +z)
		Vector3f up = pose.last().pose().getNormalizedRotation(ROUND).conjugate().transform(UP.set(0.0F, 1.0F, 0.0F));
		// (or out of its front, an arm turned over: {@link #turnOver}; then it's level from hanging straight down on)
		float back = onTheWay || over(state, crawl, right) ? -1.0F : Mth.clamp(up.z * 3.0F, -1.0F, 1.0F);
		float over = back * Mth.clamp((float) Math.atan2(-up.y, Math.max(back == -1.0F ? -up.z : Math.abs(up.z), 0.01F)) + FLAT_UP, 0.0F,
			back == -1.0F ? Mth.HALF_PI : FLAT_MOST);
		float side = (right ? -1.0F : 1.0F) / 16.0F, tip = (Mth.HALF_PI + over) * w;
		// (on the way there it's turned so as the arms go out, and not before)
		float flat = onTheWay ? w * PoseBlend.smooth(Math.min(1.0F, ProneTransition.lain(state) * 2.5F)) : w;
		pose.translate(side, FIST / 16.0F, -2.0F / 16.0F);
		if (drawn != null && flat > 0.0F) {
			// (ahead: the way the face looks for who stands, the way the head points for who lies, and both on the way from one to the other)
			ROUND.rotationZYX(drawn.zRot, drawn.yRot, drawn.xRot).conjugate().transform(AHEAD.set(right ? POINTS_IN : -POINTS_IN, -1.0F, -1.0F));
			LEVEL.set(0.0F, Mth.sin(tip), -Mth.cos(tip));
			AHEAD.fma(-AHEAD.dot(up), up);
			LEVEL.fma(-LEVEL.dot(up), up);
			if (AHEAD.lengthSquared() > 0.05F && LEVEL.lengthSquared() > 0.05F) {
				pose.rotate(ROUND.rotationAxis(Mth.clamp(LEVEL.angleSigned(AHEAD, up), -MOST_ROUND, MOST_ROUND) * flat, up));
			}
		}
		pose.rotate(ROUND.rotationX(tip));
		if (flat > 0.0F) {
			pose.translate(-side * LINE_IN, (LINE_UP + INTO_FIST * flat) / 16.0F, 0.0F);
			pose.rotate(ROUND.rotationZ((right ? 1.0F : -1.0F) * Mth.HALF_PI * flat));
			pose.translate(side * LINE_IN, -LINE_UP / 16.0F, 0.0F);
		}
		pose.translate(-side, -FIST / 16.0F, 2.0F / 16.0F);
	}

	/** Lying with a gun: how far its arm turns in; how far it follows the look (radians); over the raised knee; lost to a crawl. */
	private static final float GUN_IN = 0.06F, GUN_YAW = 0.9F, GUN_PITCH = 0.9F, GUN_OVER_KNEE = 0.15F, GUN_CRAWL = 0.25F;

	/** Whether the body drawn from {@code renderState} is more on its back than its belly. */
	static boolean onBack(Object renderState) {
		return renderState instanceof AvatarRenderState state && state.isVisuallySwimming && state.getData(KEY) instanceof State crawl && crawl.back() > 0.5F;
	}

	/** (0.18.85) An arm pose that points a weapon. */
	private static boolean aims(HumanoidModel.ArmPose pose) {
		return pose == HumanoidModel.ArmPose.BOW_AND_ARROW || pose == HumanoidModel.ArmPose.CROSSBOW_CHARGE
			|| pose == HumanoidModel.ArmPose.CROSSBOW_HOLD || pose == HumanoidModel.ArmPose.SPYGLASS;
	}

	/**
	 * The army crawl's limbs on a frame lying face down (the swimming tilt, or a downed mob's): {@code phase} through the
	 * stroke, {@code moving} how much of it shows (0 lying still), {@code broken} the limbs left to drag ({@link Dismember}
	 * bits), {@code downed} resting the head lower when still and (0.15.86) the legs and torso limp, dragged along by the
	 * arms. Shared with {@code DownedPose}'s crawlers (whose arms stay straight: nothing bends their elbows).
	 */
	public static void stroke(PoseBlend.Frame f, float phase, float moving, int broken, boolean downed) {
		stroke(f, phase, moving, broken, downed, false, false);
	}

	/**
	 * (0.19.30) As above; {@code rightElbow}/{@code leftElbow}: that arm's elbow is drawn bent ({@link #bendLimbs}), so its
	 * hand is placed with the bend, otherwise the straight arm goes out to its side ({@link #reach}).
	 */
	public static void stroke(PoseBlend.Frame f, float phase, float moving, int broken, boolean downed, boolean rightElbow,
		boolean leftElbow) {
		stroke(f, phase, moving, broken, downed, rightElbow, leftElbow, 1.0F);
	}

	/**
	 * (0.19.55) As above, {@code strength} left (0 spent to 1): the reach shortens, the hands slide back along the ground
	 * rather than lifting, and the head hangs and looks up less on each pull.
	 */
	public static void stroke(PoseBlend.Frame f, float phase, float moving, int broken, boolean downed, boolean rightElbow,
		boolean leftElbow, float strength) {
		boolean rightArm = (broken & Dismember.RIGHT_ARM) == 0, leftArm = (broken & Dismember.LEFT_ARM) == 0;
		boolean rightLeg = (broken & Dismember.RIGHT_LEG) == 0, leftLeg = (broken & Dismember.LEFT_LEG) == 0;
		float effort = rightArm && leftArm && rightLeg && leftLeg ? 1.0F : HURT_EFFORT;
		// (0.19.30) each hand reaches, plants and drags the body up past it; the left half a stroke behind the right. The
		// cycle is laid on past the springs (they'd lag behind the ground and the planted hand would slide); the springs
		// only ease the pose in and out.
		float rightU = cycle(phase), leftU = cycle(phase + Mth.PI);
		if (rightArm) {
			armOnto(f, PoseBlend.RIGHT_ARM, rightU, moving, rightElbow, 1.0F, strength);
		}
		if (leftArm) {
			armOnto(f, PoseBlend.LEFT_ARM, leftU, moving, leftElbow, -1.0F, strength);
		}
		if (downed) {
			// (0.15.86) limp: the legs trail apart, toes dragging, bounced a little by each pull; the waist doesn't twist
			float bounce = LIMP_BOUNCE * Math.abs(Mth.sin(phase)) * moving;
			if (rightLeg) {
				f.set(PoseBlend.RIGHT_LEG, LIMP_LEG_X + bounce, 0.0F, LIMP_LEG_OUT);
			}
			if (leftLeg) {
				f.set(PoseBlend.LEFT_LEG, LIMP_LEG_X + bounce * 0.8F, 0.0F, -LIMP_LEG_OUT * 0.8F);
			}
			f.set(PoseBlend.BODY + 1, 0.0F);
			f.set(PoseBlend.HIP_YAW, 0.0F);
			// (0.19.55) weakening, the head hangs lower and lifts less on each pull
			float look = Math.abs(Mth.sin(phase)) * moving * Mth.lerp(strength, SPENT_LOOK, 1.0F);
			float rest = Mth.lerp(moving * strength, Mth.lerp(strength, SPENT_HEAD, HEAD_DOWN_REST), HEAD_REST);
			f.set(PoseBlend.HEAD, Mth.lerp(look, rest, HEAD_LOOK), f.vanilla(PoseBlend.HEAD + 1) * 0.5F, 0.0F);
			return;
		}
		// (0.19.30) elbow and opposite knee together: the right knee draws up the side as the left hand comes forward, and
		// pushes back as it pulls (a good leg drives harder for a broken one)
		if (rightLeg) {
			float drive = knee(leftU, moving) * (leftLeg ? 1.0F : effort);
			f.set(PoseBlend.RIGHT_LEG, 0.05F, 0.0F, LEG_OUT);
			f.shake(PoseBlend.RIGHT_LEG, KNEE_LIFT * drive);
			f.shake(PoseBlend.RIGHT_LEG + 2, KNEE_DRIVE * drive);
		}
		if (leftLeg) {
			float drive = knee(rightU, moving) * (rightLeg ? 1.0F : effort);
			f.set(PoseBlend.LEFT_LEG, 0.05F, 0.0F, -LEG_OUT);
			f.shake(PoseBlend.LEFT_LEG, KNEE_LIFT * drive);
			f.shake(PoseBlend.LEFT_LEG + 2, -KNEE_DRIVE * drive);
		}
		// the shoulders twist against the hips
		f.set(PoseBlend.BODY + 1, 0.0F);
		f.set(PoseBlend.HIP_YAW, TWIST * Mth.sin(phase) * moving);
		// the head lifts to look ahead on each pull (each arm's, so twice a stroke), and rests when still
		float look = Math.abs(Mth.sin(phase)) * moving;
		float headRest = downed ? HEAD_DOWN_REST : HEAD_REST;
		f.set(PoseBlend.HEAD, Mth.lerp(look, Mth.lerp(moving, headRest, HEAD_REST), HEAD_LOOK), f.vanilla(PoseBlend.HEAD + 1) * 0.5F, 0.0F);
	}

	/** (0.19.30) Where in its own stroke a hand is (0 just planted ahead, {@link #PLANTED} pulled back, 1 planted again). */
	static float cycle(float phase) {
		float u = phase / Mth.TWO_PI;
		return u - Mth.floor(u);
	}

	/** (0.19.30) An arm's angles for this frame: the shoulder's sweep along the ground, the elbow's fold, the lift. */
	record Arm(float sweep, float elbow, float lift) {
	}

	/**
	 * (0.19.30) The arm {@code u} through its stroke: planted, the hand dragged straight back along the ground from the reach
	 * to beside the chest (at the pace the body moves past it); then lifted and swung out and forward to the reach again.
	 * Lying still it rests folded beside the face. Without an elbow the straight arm points where the hand would be.
	 */
	static Arm arm(float u, float moving, boolean elbow) {
		return arm(u, moving, elbow, 1.0F);
	}

	/** (0.19.55) As above, with {@code strength} left (0 to 1): a shorter reach, the hand sliding forward low along the ground. */
	static Arm arm(float u, float moving, boolean elbow, float strength) {
		float out, back, lift = ARM_DIP;
		float reachOut = Mth.lerp(strength, HAND_REACH_SPENT[0], HAND_REACH[0]), reachBack = Mth.lerp(strength, HAND_REACH_SPENT[1], HAND_REACH[1]);
		float raise = Mth.lerp(strength, SPENT_LIFT, 1.0F);
		if (u < PLANTED) {
			float t = u / PLANTED;
			out = Mth.lerp(t, reachOut, HAND_PULL[0]);
			back = Mth.lerp(t, reachBack, HAND_PULL[1]);
		} else {
			float t = PoseBlend.smooth((u - PLANTED) / (1.0F - PLANTED));
			float arc = Mth.sin(Mth.PI * t);
			out = Mth.lerp(t, HAND_PULL[0], reachOut) + RECOVER_OUT * raise * arc;
			back = Mth.lerp(t, HAND_PULL[1], reachBack);
			lift += RECOVER_LIFT * raise * arc;
		}
		out = Mth.lerp(moving, HAND_REST[0], out);
		back = Mth.lerp(moving, HAND_REST[1], back);
		lift = Mth.lerp(moving, ARM_DIP, lift);
		return reach(out, back, lift, elbow);
	}

	/**
	 * (0.19.30) The shoulder's sweep (zRot of a right arm: 0 down along the body toward the feet, PI ahead past the head) and
	 * the elbow's fold that put the fingertips {@code out} to the side and {@code back} toward the feet (pixels), the elbow
	 * out and behind; or, without an elbow, a straight arm with its fingertips as far ahead as that.
	 */
	static Arm reach(float out, float back, float lift, boolean elbow) {
		float aim = (float) Mth.atan2(out, back);
		if (aim < 0.0F) {
			aim += Mth.TWO_PI;
		}
		if (!elbow) {
			// (a straight arm gets its hand as far ahead as it should be out to its side, clear of the head)
			return new Arm(Mth.PI - Math.max(STRAIGHT_OUT, (float) Math.acos(Mth.clamp(-back / FIST, -1.0F, 1.0F))), 0.0F, lift);
		}
		float r = Mth.clamp(Mth.sqrt(out * out + back * back), FOREARM - UPPER_ARM + 0.05F, FOREARM + UPPER_ARM - 0.05F);
		float cos = (r * r - UPPER_ARM * UPPER_ARM - FOREARM * FOREARM) / (2.0F * UPPER_ARM * FOREARM);
		float fold = (float) Math.acos(Mth.clamp(cos, -1.0F, 1.0F));
		float offset = (float) Mth.atan2(FOREARM * Mth.sin(fold), UPPER_ARM + FOREARM * Mth.cos(fold));
		return new Arm(aim - offset, fold, lift);
	}

	/** (0.19.30) Lays the arm on: a steady target for the springs to ease in, the stroke on top past them. {@code side}: 1 right, -1 left. */
	private static void armOnto(PoseBlend.Frame f, int part, float u, float moving, boolean elbow, float side, float strength) {
		Arm rest = arm(0.0F, 0.0F, elbow);
		Arm now = arm(u, moving, elbow, strength);
		f.set(part, rest.lift(), 0.0F, side * rest.sweep());
		f.shake(part, now.lift() - rest.lift());
		f.shake(part + 2, side * (now.sweep() - rest.sweep()));
	}

	/**
	 * (0.19.30) How far a knee is drawn up the side (0 to 1) as the opposite hand is {@code u} through its stroke: drawn up
	 * as that hand swings forward, pushed back out straight as it pulls.
	 */
	static float knee(float u, float moving) {
		float k = u < PLANTED ? 1.0F - PoseBlend.smooth(u / PLANTED) : PoseBlend.smooth((u - PLANTED) / (1.0F - PLANTED));
		return k * moving;
	}

	/** (0.19.30) Where in the hip shuffle (0 heels just dug in, {@link #SCOOT} hips up to them, 1 legs slid out again). */
	static float backCycle(State crawl) {
		return cycle(crawl.stride() * BACK_STROKE * crawl.fwd());
	}

	/** (0.19.30) Hip to heel (pixels) through the shuffle: shrinking as the hips scoot up, growing as the legs slide out. */
	static float heel(float u) {
		return u < SCOOT ? Mth.lerp(PoseBlend.smooth(u / SCOOT), HEEL_FAR, HEEL_NEAR)
			: Mth.lerp(PoseBlend.smooth((u - SCOOT) / (1.0F - SCOOT)), HEEL_NEAR, HEEL_FAR);
	}

	/**
	 * (0.19.30) On the back, how far a thigh is raised (radians, toward the sky) so its heel sits on the ground where the
	 * shuffle has it (the shin folds back down to it, {@link #bendLimbs}); the right leads a little. Lying still, the right
	 * knee up and the left out straight.
	 */
	static float backThigh(State crawl, boolean right) {
		float u = backCycle(crawl);
		if (!right) {
			u = cycle((u - 0.08F) * Mth.TWO_PI);
		}
		float lifted = (float) Math.acos(Mth.clamp(heel(u) / 12.0F, -1.0F, 1.0F));
		return Mth.lerp(moving(crawl), right ? -BACK_KNEE_UP : 0.0F, lifted);
	}

	/**
	 * (0.19.30) On the back, the body drawn along its length (blocks, toward the feet; 1 = how far a shuffle goes) so the hips
	 * move only while the heels are dug in and rest while the legs slide out, though the player glides on all the while.
	 */
	static float surge(State crawl) {
		float u = backCycle(crawl);
		float d = Mth.TWO_PI / (4.0F * BACK_STROKE);
		float s = u < SCOOT ? d * (PoseBlend.smooth(u / SCOOT) - u) : d * (1.0F - u);
		return s * crawl.fwd() * moving(crawl);
	}

	/** (0.19.30) Whether this arm's elbow is bent in the crawl: an empty hand (one holding something keeps it straight, the item in it), no stiff armour round it. */
	private static boolean elbow(AvatarRenderState state, boolean right) {
		return (right ? state.rightArmPose : state.leftArmPose) == HumanoidModel.ArmPose.EMPTY && !gunArm(state, right)
			&& !com.jaymospowers.client.fight.PoseGuard.stiff(state)
			&& state.getData(LOADING_KEY) == null;
	}

	/**
	 * (0.19.30) Right before the model is drawn (after {@link #applyModel}): the crawl's elbows and knees bent for this one
	 * draw ({@link KneeBend#restore} once it's drawn). On the belly the forearms and shins fold flat along the ground; on the
	 * back the knees bend up so the heels sit on it.
	 */
	public static void bendLimbs(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || !state.isVisuallySwimming && !onTheWay(state)) {
			return;
		}
		State crawl = state.getData(KEY);
		if (onTheWay(state)) {
			// (the forearms fold in as the hands go out to where they'll lie)
			PoseBlend.Track down = BLEND.peek(state.id);
			float fold = down == null ? 0.0F : ProneTransition.lain(state) * down.amount(), moving = Math.min(1.0F, state.walkAnimationSpeed * MOVING_PER_SPEED);
			int limp = crawl == null ? 0 : crawl.broken();
			bendArms(h, state, elbow(state, true) && (limp & Dismember.RIGHT_ARM) == 0 ? arm(handAt(state, true), moving, true).elbow() * fold : 0.0F,
				elbow(state, false) && (limp & Dismember.LEFT_ARM) == 0 ? -arm(handAt(state, false), moving, true).elbow() * fold : 0.0F);
			KneeBend.bend(h.rightLeg, ProneTransition.knee(state, h.rightLeg, true));
			KneeBend.bend(h.leftLeg, ProneTransition.knee(state, h.leftLeg, false));
			return;
		}
		if (crawl != null && crawl.ground() != null && !crawl.out() && crawl.roll() == null) {
			GroundRise g = crawl.ground();
			if ((crawl.broken() & Dismember.RIGHT_LEG) == 0) {
				KneeBend.bend(h.rightLeg, g.right().fold());
			}
			if ((crawl.broken() & Dismember.LEFT_LEG) == 0) {
				KneeBend.bend(h.leftLeg, g.left().fold());
			}
			if ((crawl.broken() & Dismember.RIGHT_ARM) == 0) {
				KneeBend.bend(h.rightArm, g.rightArm().fold(), ELBOW, false);
			}
			if ((crawl.broken() & Dismember.LEFT_ARM) == 0) {
				KneeBend.bend(h.leftArm, g.leftArm().fold(), ELBOW, false);
			}
			return;
		}
		if (crawl == null || crawl.roll() != null || crawl.out() || crawl.rise() >= 0.0F
			|| state.getData(ProneTransition.KEY) != null && crawl.downed() < 0.0F) {
			bendArms(h, state, 0.0F, 0.0F);
			return;
		}
		PoseBlend.Track track = BLEND.peek(crawl.id());
		// (Andy, 2026-11-15) getting up against a wall, the crawl's bends give way to the sit's (WallSit)
		float w = (track == null ? 0.0F : track.amount()) * (1.0F - com.jaymospowers.client.wounds.WallSit.taken(state));
		if (w <= 0.0F) {
			bendArms(h, state, 0.0F, 0.0F);
			return;
		}
		int broken = crawl.broken();
		float back = crawl.back();
		LongGunHold hold = hold(renderState);
		if (hold != null) {
			KneeBend.bend(h.rightArm, -hold.rightElbow(), ELBOW, false);
			KneeBend.bend(h.leftArm, -hold.leftElbow(), ELBOW, false);
		}
		if (back >= 0.5F) {
			// on the back: each shin folded back down from its raised thigh to the heel on the ground
			if ((broken & Dismember.RIGHT_LEG) == 0) {
				KneeBend.bend(h.rightLeg, 2.0F * Math.max(0.0F, -h.rightLeg.xRot) * w, KneeBend.KNEE, false);
			}
			if ((broken & Dismember.LEFT_LEG) == 0) {
				KneeBend.bend(h.leftLeg, 2.0F * Math.max(0.0F, -h.leftLeg.xRot) * w, KneeBend.KNEE, false);
			}
			bendArms(h, state, 0.0F, 0.0F);
			return;
		}
		float flat = w * (1.0F - back);
		float phase = phase(crawl), moving = moving(crawl);
		float press = 1.0F - (crawl.downed() >= 0.0F ? attempt(crawl) : 0.0F);
		float right = 0.0F, left = 0.0F;
		if ((broken & Dismember.RIGHT_ARM) == 0 && elbow(state, true)) {
			right = arm(cycle(phase), moving, true, crawl.strength()).elbow() * flat * press;
		}
		if ((broken & Dismember.LEFT_ARM) == 0 && elbow(state, false)) {
			left = -arm(cycle(phase + Mth.PI), moving, true, crawl.strength()).elbow() * flat * press;
		}
		bendArms(h, state, right, left);
		if (crawl.downed() < 0.0F) {
			// the knee drawn up the side folds its shin back along the ground, the foot behind it
			if ((broken & Dismember.RIGHT_LEG) == 0) {
				KneeBend.bend(h.rightLeg, -KNEE_FOLD * KNEE_DRIVE * knee(cycle(phase + Mth.PI), moving) * flat, KneeBend.KNEE, true);
			}
			if ((broken & Dismember.LEFT_LEG) == 0) {
				KneeBend.bend(h.leftLeg, KNEE_FOLD * KNEE_DRIVE * knee(cycle(phase), moving) * flat, KneeBend.KNEE, true);
			}
		}
	}

	/** The elbows folded across for this draw: the crawl's ({@code right}, {@code left}) and the sit's getting up against a wall. */
	private static void bendArms(HumanoidModel<?> h, AvatarRenderState state, float right, float left) {
		KneeBend.bend(h.rightArm, right + com.jaymospowers.client.wounds.WallSit.elbow(state, true), ELBOW, true);
		KneeBend.bend(h.leftArm, left + com.jaymospowers.client.wounds.WallSit.elbow(state, false), ELBOW, true);
		// (rising up a wall: the knees, the feet kept on the floor)
		KneeBend.bend(h.rightLeg, com.jaymospowers.client.wounds.WallSit.kneeFold(state, true));
		KneeBend.bend(h.leftLeg, com.jaymospowers.client.wounds.WallSit.kneeFold(state, false));
	}

	/**
	 * (0.21.39) The rise as drawn: while rising, as it is (remembered); the rise gone short of standing, it drops from
	 * where it was back to the ground over {@link #SINK_TICKS}, quicker as it falls; then -1 (lying).
	 */
	private static float sink(int id, boolean downed, float rise, float now) {
		if (!downed) {
			SINKING.remove(id);
			return rise;
		}
		float[] sink = SINKING.get(id);
		if (rise >= 0.0F) {
			SINKING.put(id, new float[] {rise, -1.0F});
			return rise;
		}
		if (sink == null) {
			return rise;
		}
		if (sink[1] < 0.0F) {
			if (sink[0] >= 0.9F || sink[0] <= 0.0F) {
				SINKING.remove(id);
				return rise;
			}
			sink[1] = now;
		}
		float k = (now - sink[1]) / SINK_TICKS;
		if (k >= 1.0F) {
			SINKING.remove(id);
			return rise;
		}
		return sink[0] * (1.0F - k * k);
	}

	/** A support limb in the body's pitch plane. Positive fold brings the shin back. */
	public record Support(float pitch, float fold) {
		public static Support leg(float height, float ahead, float lean) {
			float reach = Math.min(1.0F, Mth.sqrt(height * height + ahead * ahead) / 12.0F);
			float half = (float) Math.acos(reach);
			return new Support(lean - (float) Math.atan2(ahead, height) - half, 2.0F * half);
		}
	}

	public record GroundRise(Matrix4f body, Support right, Support left, Support rightArm, Support leftArm) {}

	private static final float RISE_PIXEL = 0.9375F / 16.0F, RISE_HIP = 12.0F * RISE_PIXEL;

	// Model pixels. The chest can sag while the pelvis stays low, then the hips follow the lead foot.
	private static float hipHeight(float t) {
		float kneel = Mth.lerp(PoseBlend.seg(t, 0.34F, 0.56F), 0.3F / RISE_PIXEL, 6.32F);
		return Mth.lerp(PoseBlend.seg(t, 0.80F, 0.98F), kneel, 12.0F)
			- 0.55F * PoseBlend.bump(t, 0.69F, 0.79F, 0.80F, 0.91F);
	}

	private static float hipBack(float t) {
		return (1.0F - RISE_HIP) * (1.0F - PoseBlend.seg(t, 0.71F, 0.94F));
	}

	private static Matrix4f groundBody(float t, float degrees) {
		return new Matrix4f().translate(0.0F, 1.0F - hipBack(t), hipHeight(t) * RISE_PIXEL - 0.3F)
			.rotateX(degrees * Mth.DEG_TO_RAD).translate(0.0F, -RISE_HIP, 0.0F);
	}

	private static GroundRise groundRise(float t) {
		float degrees = riseDegrees(t), lean = (degrees - 90.0F) * Mth.DEG_TO_RAD;
		float h = hipHeight(t);
		// The trailing knee comes under first. The other foot sweeps through and stays under the standing centre.
		float down = h * PoseBlend.seg(t, 0.09F, 0.43F);
		float trailing = -Mth.sqrt(Math.max(0.0F, 144.0F - down * down));
		float rear = Mth.lerp(PoseBlend.seg(t, 0.31F, 0.53F), trailing, -6.0F)
			* (1.0F - PoseBlend.seg(t, 0.78F, 0.96F));
		float step = PoseBlend.seg(t, 0.46F, 0.66F);
		Support left = Support.leg(down, rear, lean);
		Support right = Support.leg(down, Mth.lerp(step, rear, hipBack(t) / RISE_PIXEL), lean);
		float shoulder = h + 10.0F * Mth.cos(lean);
		return new GroundRise(groundBody(t, degrees), right, left,
			pressArm(shoulder, lean, t, true), pressArm(shoulder, lean, t, false));
	}

	// The forearms unfold as the shoulders lift. Release one hand first to balance over the lead knee.
	private static Support pressArm(float shoulder, float lean, float t, boolean right) {
		float plant = 1.0F - PoseBlend.seg(t, right ? 0.36F : 0.42F, right ? 0.49F : 0.56F);
		float reach = (right ? 5.0F : 6.0F) * (1.0F - PoseBlend.seg(t, 0.01F, 0.18F));
		// Ease through full extension so the elbow does not snap straight as the hand leaves the floor.
		float length = FOREARM + UPPER_ARM;
		float d = Mth.sqrt(shoulder * shoulder + reach * reach);
		if (d > length - 1.0F) {
			float gap = Math.max(0.0F, length + 1.0F - d);
			d = length - 0.25F * gap * gap;
		}
		float upper = (float) Math.acos((d * d + UPPER_ARM * UPPER_ARM - FOREARM * FOREARM) / (2 * d * UPPER_ARM));
		float lower = (float) Math.acos((d * d + FOREARM * FOREARM - UPPER_ARM * UPPER_ARM) / (2 * d * FOREARM));
		float free = GETUP.partX(right ? "right_arm" : "left_arm", t);
		return new Support(Mth.lerp(plant, free, lean + upper - (float) Math.atan2(reach, shoulder)), -plant * (upper + lower));
	}

	/**
	 * Andy (2026-11-12): "can we also revisit the getup animation with gecko lib?" The rise is keyframed in
	 * {@code geckolib/animations/entity/player_getup.animation.json} (the {@code getup} animation; {@link KeyframeClip}):
	 * its {@code root} bone's x is how far the body is turned up off the ground (90 stands), and the head, free arms and limb splay
	 * come from their bones. Ground contacts determine the supporting limbs' pitch and fold. Without the file the hand-written curves below are used. Andy (2026-12-02): "these enemies
	 * have real weight to their animation": the clip was rekeyed to push up, sag under its own weight and heave again, drag
	 * the knees under, come up onto one knee and hang its head, lean over the knee and heave up, rocking back past upright.
	 */
	static final @Nullable KeyframeClip GETUP = KeyframeClip.load("jaymospowers", "player_getup", "getup");

	static float riseDegrees(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		if (GETUP != null && GETUP.has("root")) {
			return GETUP.degrees("root", 0, t);
		}
		if (t < PUSH_SHARE) {
			// (0.19.41) a slow start off the ground, then on at a steady pace (no ease-out: no pause before kneeling)
			float x = t / PUSH_SHARE;
			return PUSH_DEGREES * x * x * (2.0F - x);
		}
		if (t < KNEEL_SHARE) {
			return Mth.lerp((t - PUSH_SHARE) / (KNEEL_SHARE - PUSH_SHARE), PUSH_DEGREES, KNEEL_DEGREES);
		}
		// (0.19.41) straightening steadily to the very end: upright only as the rise finishes
		return Mth.lerp((t - KNEEL_SHARE) / (1.0F - KNEEL_SHARE), KNEEL_DEGREES, 90.0F);
	}

	/**
	 * (0.18.5) Rising's limbs: arms pressed straight down under the shoulders, shaking; then the knees drawn under, a
	 * hand on the knee; then straightening, arms down by the sides. The head looks ahead, coming upright with the body.
	 */
	private static void rise(PoseBlend.Frame f, State crawl, boolean rightArm, boolean leftArm) {
		float t = crawl.rise();
		if (GETUP != null && crawl.ground() != null) {
			GroundRise g = crawl.ground();
			// (the keyframed rise, with the strain's shake on the arms until they stand)
			float shake = Mth.sin(crawl.age() * 2.3F) * 0.018F * PoseBlend.bump(t, 0.08F, 0.2F, 0.42F, 0.65F);
			if (rightArm) {
				f.set(PoseBlend.RIGHT_ARM, g.rightArm().pitch(), GETUP.partY("right_arm", t), GETUP.partZ("right_arm", t));
				f.shake(PoseBlend.RIGHT_ARM, shake);
			}
			if (leftArm) {
				f.set(PoseBlend.LEFT_ARM, g.leftArm().pitch(), GETUP.partY("left_arm", t), GETUP.partZ("left_arm", t));
				f.shake(PoseBlend.LEFT_ARM, -shake);
			}
			f.set(PoseBlend.RIGHT_LEG, g.right().pitch(), GETUP.partY("right_leg", t), GETUP.partZ("right_leg", t));
			f.set(PoseBlend.LEFT_LEG, g.left().pitch(), GETUP.partY("left_leg", t), GETUP.partZ("left_leg", t));
			f.set(PoseBlend.BODY + 1, 0.0F);
			f.set(PoseBlend.HIP_YAW, 0.0F);
			f.set(PoseBlend.HEAD, GETUP.partX("head", t), GETUP.partY("head", t), GETUP.partZ("head", t));
			return;
		}
		float press = 1.0F - PoseBlend.seg(t, PUSH_SHARE * 0.7F, KNEEL_SHARE);
		// (0.19.41) the knees and arms straighten steadily through the standing, done only at the end
		float stand = Mth.clamp((t - KNEEL_SHARE) / (1.0F - KNEEL_SHARE), 0.0F, 1.0F);
		float kneel = PoseBlend.seg(t, PUSH_SHARE * 0.6F, PUSH_SHARE + 0.1F) * (1.0F - stand);
		float shake = Mth.sin(crawl.age() * 2.3F) * 0.05F * (1.0F - stand);
		if (rightArm) {
			f.set(PoseBlend.RIGHT_ARM, Mth.lerp(press, Mth.lerp(stand, KNEE_HAND_X, 0.0F), PRESS_X), 0.0F, Mth.lerp(press, 0.1F, PRESS_OUT));
			f.shake(PoseBlend.RIGHT_ARM, shake);
		}
		if (leftArm) {
			f.set(PoseBlend.LEFT_ARM, Mth.lerp(press, Mth.lerp(stand, -0.25F, 0.0F), PRESS_X), 0.0F, Mth.lerp(press, -0.1F, -PRESS_OUT));
			f.shake(PoseBlend.LEFT_ARM, -shake);
		}
		// the knees drawn under the body, the right more (the foot planted to stand on), straightening as they stand
		f.set(PoseBlend.RIGHT_LEG, KNEEL_LEGS * kneel * 1.1F, 0.0F, 0.05F);
		f.set(PoseBlend.LEFT_LEG, KNEEL_LEGS * kneel * 0.85F, 0.0F, -0.05F);
		f.set(PoseBlend.BODY + 1, 0.0F);
		f.set(PoseBlend.HIP_YAW, 0.0F);
		f.set(PoseBlend.HEAD, HEAD_LOOK * (1.0F - riseDegrees(t) / 90.0F), 0.0F, 0.0F);
	}

	/** How much of the stroke shows (0 lying still to 1 crawling); downed, the slow drag shows it all. */
	private static float moving(State crawl) {
		return Math.min(1.0F, crawl.speed() * (crawl.downed() >= 0.0F ? DRAG_MOVING_PER_SPEED : MOVING_PER_SPEED));
	}

	/** Where in the stroke: from the distance crawled; downed, slower and hitching (lingering on each pull). */
	private static float phase(State crawl) {
		// (0.19.30) backing up plays the stroke in reverse (the hands push)
		float phase = crawl.stride() * STROKE * crawl.fwd();
		if (crawl.downed() >= 0.0F) {
			phase *= DRAG_STROKE;
			// (0.19.55) lingering longer on each pull as they weaken, hardly at all on adrenaline
			float hitch = Mth.lerp(crawl.strength(), SPENT_HITCH, STRONG_HITCH) * Mth.lerp(crawl.rush(), 1.0F, ADRENALINE_HITCH);
			phase += hitch * Mth.sin(phase * 2.0F);
		}
		return phase;
	}

	/** How much more the body rocks for a broken limb (onto the good side's work). */
	private static float hurtRock(State crawl) {
		return crawl.broken() == 0 ? 1.0F : HURT_ROCK;
	}

	/**
	 * Downed and lying still: the try at pushing up (0-1), now and then (each player on their own beat). (0.15.86) Held
	 * all the while Sneak is (giving up: the struggle that fails).
	 */
	private static float attempt(State crawl) {
		if (crawl.out()) {
			return 0.0F;
		}
		if (crawl.sneak()) {
			return 1.0F;
		}
		if (crawl.downed() < ATTEMPT_TICKS) {
			return 0.0F;
		}
		float still = 1.0F - moving(crawl);
		float every = ATTEMPT_EVERY + (crawl.id() & 63);
		float t = (crawl.downed() + (crawl.id() & 0xFF) * 3.0F) % every;
		// up slowly, held shaking, then sinking back faster
		return still * PoseBlend.bump(t, 0.0F, ATTEMPT_TICKS * 0.5F, ATTEMPT_TICKS * 0.7F, ATTEMPT_TICKS);
	}
}
