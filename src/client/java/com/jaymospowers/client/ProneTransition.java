package com.jaymospowers.client;

import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Ledge;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.freerun.Slide;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * (0.19.9) Andy: "the character should also crouch down and into the prone smoother than it does now, the animations
 * kinda glide together". Going prone by your own crawl (the Crawl key, the stance wheel) is no longer vanilla's swimming
 * tilt, which pivots the body about the feet while it jumps a block back: you crouch, then go forward down onto your
 * hands as the legs slide out behind you, ending exactly where the crawl lies. Getting up plays it backwards: the hands
 * push you up, the feet come in under you, and you rise out of the crouch. In first person the view goes down (or up)
 * with the head instead of dropping in a few ticks.
 * <p>
 * (Andy, 2026-11-25, the dodge's long hold) Down from a crouch (the crouch a held roll comes up into, a held sneak, the
 * stance wheel's), the move starts as far into its own crouch as the body was drawn crouched ({@code CrouchPose#bendShown}),
 * rather than standing up straight for a moment and crouching again; the first-person view starts at the crouch's eye.
 * <p>
 * (Andy, 2026-11-28: "fix the easing from roll into prone", with MGSV's prone animations as the reference) Down out of a
 * dodge's roll (a long roll held to its end goes straight on into prone, {@code DodgeClient}) it's the slide
 * ({@link #SLIDE_TICKS}) rather than the crouch: the roll's way carries on, the body pitches forward over it in one go
 * with no stop in a crouch, the arms come forward first to catch it ({@link #ARMS_CATCH}) and only then plant under the
 * shoulders, and the legs trail a little lifted ({@link #LEGS_TRAIL}) and settle last. The first-person view follows the
 * head down the same way, from the roll's low eye.
 * <p>
 * Not for the downed (they fall, {@link CrawlPose}'s jolt), a slide ending prone (already low), a leap's dive (flat at once), a ledge climb, or water.
 */
public final class ProneTransition {
	/** Going down and getting up (ticks); both outlast vanilla's swim tilt easing (0.09 a tick), so it never shows. */
	static final float DOWN_TICKS = 13.0F, UP_TICKS = 12.0F;
	/** The share of the move spent crouching (the rest is the body going down onto the hands, or up off them). */
	static final float CROUCH_SHARE = 0.3F;
	/** The crouch: how far the body sinks (blocks), the lean forward at the hips and the step of the legs (radians). */
	static final float CROUCH_SINK = 0.18F, CROUCH_LEAN = 0.55F, CROUCH_STEP = 0.5F, CROUCH_KNEEL = 0.35F;
	/** The arms: reaching down ahead in the crouch, then planted under the shoulders lying flat (radians), and spread. */
	static final float ARMS_REACH = -0.6F, ARMS_PLANTED = -1.55F, ARMS_OUT = 0.2F;
	/** The head looking ahead as the body tips (share of the tip it pitches back against). */
	static final float HEAD_LEVEL = 0.6F;
	/** Vanilla's crawl, lying flat: the body raised (blocks) and moved back a block along it (swimming tilt and shift). */
	static final float FLAT_RAISE = 0.3F, FLAT_BACK = 1.0F;
	/** The eye up the body standing (blocks), for how far the view goes with the head. */
	static final float BODY_EYE = 1.62F;
	/**
	 * The slide out of a roll: how long it takes (ticks), the share of it spent dipping low before the body pitches
	 * forward, and the share by which it lies flat (the legs settle over the rest).
	 */
	static final float SLIDE_TICKS = 10.0F, SLIDE_DIP = 0.12F, SLIDE_FLAT = 0.7F;
	/** The slide: the arms thrown forward to catch the body (radians, past the crouch's reach), and the legs' trail up off the ground. */
	static final float ARMS_CATCH = -2.4F, LEGS_TRAIL = 0.4F;
	/** A roll this recent (ticks) when someone goes prone makes it the slide. */
	static final int ROLL_RECENT = 3;

	/**
	 * Going down ({@code down}) or getting up, started at {@code start} (game time), the eye height on the feet, and
	 * whether it's the slide out of a roll.
	 */
	private record Move(float start, boolean down, float footEye, boolean slide) {
		float ticks() {
			return slide ? SLIDE_TICKS : down ? DOWN_TICKS : UP_TICKS;
		}
	}

	/** How far down this player is drawn (0 on the feet, 1 lying flat), while they go down or get up. */
	public static final RenderStateDataKey<Float> KEY = RenderStateDataKey.create(() -> "jaymospowers:prone_move");
	/** Set (true) while the move drawn is the slide out of a roll. */
	public static final RenderStateDataKey<Boolean> SLIDE_KEY = RenderStateDataKey.create(() -> "jaymospowers:prone_slide");

	private static final Map<Integer, Move> MOVES = new HashMap<>();
	/** Players who lay prone by their own crawl last tick, and their eye height and whether they were on their feet. */
	private static final Set<Integer> LYING = new HashSet<>();
	private static final Map<Integer, Float> LAST_EYE = new HashMap<>();
	private static final Set<Integer> ON_FEET = new HashSet<>();
	/** The game time each player was last in a dodge's roll. */
	private static final Map<Integer, Float> ROLLED = new HashMap<>();

	private ProneTransition() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(ProneTransition::tick);
	}

	/** Prone by their own crawl, on dry land and not being held there by the downed state or a ledge climb. */
	private static boolean lying(Player player) {
		return Crawl.crawling(player) && !Downed.isDowned(player) && !player.isInWater() && !Ledge.proneClimbing(player);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			MOVES.clear();
			LYING.clear();
			LAST_EYE.clear();
			ON_FEET.clear();
			ROLLED.clear();
			return;
		}
		float now = level.getGameTime();
		Set<Integer> seen = new HashSet<>();
		for (Player player : level.players()) {
			int id = player.getId();
			seen.add(id);
			boolean lying = lying(player);
			boolean was = LYING.contains(id);
			Float progress = progress(id, now);
			Float rolled = ROLLED.get(id);
			if (lying && !was && ON_FEET.contains(id) && progress == null && rolled != null && now - rolled <= ROLL_RECENT
				&& !com.jaymospowers.freerun.moves.Leap.diving(player)) {
				// down out of a roll: the slide, from the roll's own (low) eye
				MOVES.put(id, new Move(now, true, LAST_EYE.getOrDefault(id, player.getEyeHeight(Pose.STANDING)), true));
			} else if (lying && !was && ON_FEET.contains(id) && !com.jaymospowers.freerun.moves.Leap.diving(player)) {
				// down from the feet: a crawl that cuts a getting-up short goes on from how far up it got, one from a crouch from
				// as far into the move's crouch as the body was drawn crouched
				float from = progress == null ? CROUCH_SHARE * CrouchPose.bendShown(id) : progress;
				float eye = LAST_EYE.getOrDefault(id, player.getEyeHeight(Pose.STANDING));
				if (progress == null && from > 0.0F) {
					// the view starts where the crouch had it: the feet's eye set so the move's own crouch gives that height
					float g = viewShare(from);
					float flatEye = player.getEyeHeight(Pose.SWIMMING);
					eye = g > 0.01F ? flatEye + (eye - flatEye) / g : eye;
				}
				MOVES.put(id, new Move(now - from * DOWN_TICKS, true, eye, false));
			} else if (!lying && was && Crawl.canCrawl(player) && !Downed.isDowned(player)) {
				float from = progress == null ? 1.0F : progress;
				Pose up = player.isShiftKeyDown() ? Pose.CROUCHING : Pose.STANDING;
				MOVES.put(id, new Move(now - (1.0F - from) * UP_TICKS, false, player.getEyeHeight(up), false));
			} else if (lying != was) {
				MOVES.remove(id);
			}
			Move move = MOVES.get(id);
			if (move != null && (now - move.start() > move.ticks() + 1.0F
				|| move.down() != lying || Downed.isDowned(player) || player.isInWater())) {
				MOVES.remove(id);
			}
			if (lying) {
				LYING.add(id);
			} else {
				LYING.remove(id);
			}
			// on the feet: standing or crouched on dry land, not sliding (a slide that ends prone is low already); a dodge's
			// roll counts, as it's drawn upright though its box is low, so a held roll going on into prone goes down gradually
			Pose pose = player.getPose();
			if ((pose == Pose.STANDING || pose == Pose.CROUCHING || com.jaymospowers.fight.Dodge.rollingLow(player)) && !player.hasAttached(Slide.SLIDING) && !player.isInWater()
				&& !com.jaymospowers.freerun.moves.Leap.diving(player)) {
				ON_FEET.add(id);
			} else {
				ON_FEET.remove(id);
			}
			LAST_EYE.put(id, player.getEyeHeight());
			if (com.jaymospowers.fight.Dodge.rollingLow(player)) {
				ROLLED.put(id, now);
			}
		}
		ROLLED.keySet().retainAll(seen);
		MOVES.keySet().retainAll(seen);
		LYING.retainAll(seen);
		LAST_EYE.keySet().retainAll(seen);
		ON_FEET.retainAll(seen);
	}

	/** How far down (0 on the feet, 1 flat) this player's move has them at {@code time}, or null with none under way. */
	private static @Nullable Float progress(int id, float time) {
		Move move = MOVES.get(id);
		if (move == null) {
			return null;
		}
		float t = (time - move.start()) / move.ticks();
		if (t < 0.0F || t >= 1.0F) {
			return null;
		}
		return move.down() ? t : 1.0F - t;
	}

	/** Whether this player's move under way is the slide out of a roll. */
	private static boolean sliding(int id) {
		Move move = MOVES.get(id);
		return move != null && move.slide();
	}

	/** How far down this player is drawn now (0 on the feet, 1 flat), or null with no move under way. */
	public static @Nullable Float progress(Player player, float partialTicks) {
		return progress(player.getId(), player.level().getGameTime() + partialTicks);
	}

	/** From {@link CrawlPose#extract}: the move's progress onto the render state. */
	static void extract(Player player, AvatarRenderState state, float partialTicks) {
		state.setData(KEY, player.isInWater() ? null : progress(player, partialTicks));
		state.setData(SLIDE_KEY, sliding(player.getId()) ? Boolean.TRUE : null);
	}

	private static float crouch(float down, boolean slide) {
		if (slide) {
			// a dip coming up out of the roll's tuck, gone again as the body pitches over
			return PoseBlend.smooth(Mth.clamp(down / SLIDE_DIP, 0.0F, 1.0F));
		}
		return PoseBlend.smooth(Mth.clamp(down / CROUCH_SHARE, 0.0F, 1.0F));
	}

	private static float tip(float down, boolean slide) {
		if (slide) {
			// pitched over in one go by SLIDE_FLAT, fastest at first (the roll's way still carrying it), easing in to land
			float x = Mth.clamp((down - SLIDE_DIP) / (SLIDE_FLAT - SLIDE_DIP), 0.0F, 1.0F);
			return 1.0F - (1.0F - x) * (1.0F - x);
		}
		return PoseBlend.smooth(Mth.clamp((down - CROUCH_SHARE) / (1.0F - CROUCH_SHARE), 0.0F, 1.0F));
	}

	/** The slide's legs coming down last: 0 while the body pitches over, 1 settled flat at the move's end. */
	private static float legsSettled(float down) {
		float from = SLIDE_FLAT * 0.6F;
		return PoseBlend.smooth(Mth.clamp((down - from) / (1.0F - from), 0.0F, 1.0F));
	}

	/**
	 * After vanilla's {@code setupRotations}: its swimming tilt (and shift) undone, then the body crouched and tipped
	 * forward about the feet as they slide back, ending (at {@code down} 1) exactly as vanilla lays the crawl.
	 */
	static void rotate(AvatarRenderState state, PoseStack poseStack, float down) {
		boolean slide = Boolean.TRUE.equals(state.getData(SLIDE_KEY));
		if (state.swimAmount > 0.0F) {
			if (state.isVisuallySwimming) {
				poseStack.translate(0.0F, 1.0F, -0.3F);
			}
			poseStack.rotateDegrees(Axis.XP, 90.0F * state.swimAmount);
		}
		float c = crouch(down, slide), u = tip(down, slide);
		poseStack.translate(0.0F, -CROUCH_SINK * c * (1.0F - u) + FLAT_RAISE * u * u, FLAT_BACK * u);
		poseStack.rotateDegrees(Axis.XP, -90.0F * u);
	}

	/** The share of the body's tip over which the arms go from planted under the shoulders out to where they lie in the crawl; of the slide, over which share of it. */
	private static final float[] OUT = {0.1F, 0.9F}, SLIDE_OUT = {0.0F, 0.5F};
	/** Half a leg, half its thickness, and how far a foot's edge may be under before its knee gives (model pixels); a player's model pixel (of a sixteenth of a block). */
	private static final float HALF_LEG = 6.0F, SOLE = 2.0F, UNDER = 0.6F, PIXEL = 15.0F / 16.0F;

	/**
	 * How far a knee gives on the way down (radians) for its foot to stay on the ground instead of going into it as the body sinks:
	 * {@code thigh} is the leg's own pitch.
	 */
	static float knee(AvatarRenderState state, float thigh) {
		Float down = state.getData(KEY);
		if (down == null) {
			return 0.0F;
		}
		boolean slide = Boolean.TRUE.equals(state.getData(SLIDE_KEY));
		float c = crouch(down, slide), u = tip(down, slide), pitch = u * Mth.HALF_PI;
		float hip = 2.0F * HALF_LEG * Mth.cos(pitch) + (-CROUCH_SINK * c * (1.0F - u) + FLAT_RAISE * u * u) * 16.0F / PIXEL;
		float above = thigh + pitch, room = hip - HALF_LEG * Mth.cos(above), from = Math.max(0.0F, above), to = Mth.HALF_PI;
		// (a straight leg folds far for the first bit it sinks: that comes in over the crouch)
		float share = Mth.sqrt(c);
		if (from >= to || under(from) <= room) {
			return under(above) <= room ? 0.0F : (from - above) * share;
		}
		for (int i = 0; i < 8; i++) {
			float half = (from + to) * 0.5F;
			if (under(half) > room) {
				from = half;
			} else {
				to = half;
			}
		}
		return (to - above) * share;
	}

	/** How far below its knee a shin reaches that leans back by {@code angle}. */
	private static float under(float angle) {
		return HALF_LEG * Mth.cos(angle) + Math.max(0.0F, SOLE * Mth.abs(Mth.sin(angle)) - UNDER);
	}

	/** How far {@code state}'s arms have gone over to the crawl's on the way down (0 to 1; 0 with no move under way). */
	static float lain(AvatarRenderState state) {
		Float down = state.getData(KEY);
		if (down == null) {
			return 0.0F;
		}
		return Boolean.TRUE.equals(state.getData(SLIDE_KEY)) ? PoseBlend.seg(down, SLIDE_OUT[0], SLIDE_OUT[1]) : PoseBlend.seg(tip(down, false), OUT[0], OUT[1]);
	}

	/** The limbs going down (or up): crouched with a leg stepped out, the arms reaching, then planted under the shoulders. */
	static void pose(PoseBlend.Frame f, float down, boolean slide) {
		float c = crouch(down, slide), u = tip(down, slide);
		float crouched = c * (1.0F - u);
		if (slide) {
			// (MGSV's dive into prone) the arms thrown forward over the head to catch the body as it pitches over, then
			// brought in to plant under the shoulders once it's down; the legs trail up behind and settle last
			float settled = legsSettled(down);
			float catchArms = Mth.lerp(PoseBlend.smooth(Mth.clamp(u * 1.6F, 0.0F, 1.0F)), ARMS_REACH * c, ARMS_CATCH);
			float arms = Mth.lerp(settled, catchArms, ARMS_PLANTED);
			float legs = LEGS_TRAIL * u * (1.0F - settled);
			f.set(PoseBlend.RIGHT_ARM, arms, 0.0F, ARMS_OUT);
			f.set(PoseBlend.LEFT_ARM, arms, 0.0F, -ARMS_OUT);
			f.set(PoseBlend.RIGHT_LEG, legs - CROUCH_STEP * crouched, 0.0F, 0.04F);
			f.set(PoseBlend.LEFT_LEG, legs * 0.8F + CROUCH_KNEEL * crouched, 0.0F, -0.04F);
			f.set(PoseBlend.HEAD, -HEAD_LEVEL * u * Mth.HALF_PI, f.vanilla(PoseBlend.HEAD + 1) * 0.5F, 0.0F);
			f.set(PoseBlend.HIP_PITCH, CROUCH_LEAN * crouched);
			f.set(PoseBlend.BODY + 1, 0.0F);
			return;
		}
		float arms = u > 0.0F ? Mth.lerp(u, ARMS_REACH, ARMS_PLANTED) : ARMS_REACH * c;
		f.set(PoseBlend.RIGHT_ARM, arms, 0.0F, ARMS_OUT);
		f.set(PoseBlend.LEFT_ARM, arms, 0.0F, -ARMS_OUT);
		f.set(PoseBlend.RIGHT_LEG, -CROUCH_STEP * crouched, 0.0F, 0.04F);
		f.set(PoseBlend.LEFT_LEG, CROUCH_KNEEL * crouched, 0.0F, -0.04F);
		f.set(PoseBlend.HEAD, -HEAD_LEVEL * u * Mth.HALF_PI, f.vanilla(PoseBlend.HEAD + 1) * 0.5F, 0.0F);
		f.set(PoseBlend.HIP_PITCH, CROUCH_LEAN * crouched);
		f.set(PoseBlend.BODY + 1, 0.0F);
	}

	/**
	 * First person: the eye height (blocks above the feet) the view should be at while the local player goes down or
	 * gets up, following the head down the move; or null with no move under way.
	 */
	public static @Nullable Float eyeHeight(Player player, float partialTicks) {
		Float down = progress(player, partialTicks);
		Move move = MOVES.get(player.getId());
		if (down == null || move == null) {
			return null;
		}
		return Mth.lerp(viewShare(down, move.slide()), player.getEyeHeight(Pose.SWIMMING), move.footEye());
	}

	/** How far up from lying to the feet's eye the head is at {@code down} of the move (1 standing, 0 flat). */
	private static float viewShare(float down) {
		return viewShare(down, false);
	}

	private static float viewShare(float down, boolean slide) {
		float c = crouch(down, slide), u = tip(down, slide);
		float a = u * Mth.HALF_PI;
		float head = -CROUCH_SINK * c * (1.0F - u) + FLAT_RAISE * u * u + BODY_EYE * Mth.cos(a);
		float flat = FLAT_RAISE;
		return Mth.clamp((head - flat) / (BODY_EYE - flat), 0.0F, 1.0F);
	}
}
