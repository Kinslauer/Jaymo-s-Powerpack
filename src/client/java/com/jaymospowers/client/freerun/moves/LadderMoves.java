package com.jaymospowers.client.freerun.moves;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Moving on ladders, vines, scaffolding and ropes ({@code LadderClimbMixin} on vanilla's own climbing, so Kitchen's rope
 * and Kingdoms' climbing rope get it too). Ideas from Better Climbing (CC0, by Artemis; the hooks are ported in shape,
 * the numbers are ours):
 * <ul>
 * <li><b>No slowdown:</b> moving sideways inside the climbable goes at walking pace, not vanilla's crawl.
 * Sneaking in the air still clamps it, so you can hold still on a rung.</li>
 * <li><b>Jump from the foot:</b> standing on the ground inside a ladder, Jump is a real jump, not the start of the climb.</li>
 * <li><b>No bump:</b> brushing a ladder's side while not moving doesn't lift you up it.</li>
 * </ul>
 * And the climb's speed (Andy 2026-12-09: "the ladder climbing speed should be normal unless modified with shift or
 * sprint respectively. the instant speed we get now is jarring"; Ladder Sense and the Better Climbing jar, which sped it up
 * by where you looked, are out of the pack): vanilla's pace up and down; Sneak climbs slower (and, let go, still holds you);
 * Sprint held climbs, or slides down, faster. Every change of pace eases in over a few ticks, never all at once, and a climb
 * always starts at vanilla's pace (Agility and an Acrobat's quicker climb, which Kingdoms sets on vanilla's climb speed, build
 * up from it too; a slower one, like a hollow body's wall climb, starts slow).
 * Local player only (their movement is theirs; the server follows it); mobs and other players climb as vanilla.
 */
public final class LadderMoves {
	// ===== the knobs ================================================================================================
	/** Vanilla's climb (the up speed set each tick on a climbable; nets about 2.35 blocks a second). */
	public static final double CLIMB = 0.2;
	/** Sneak held while climbing: about half vanilla's pace (1.2 blocks a second). */
	public static final double SNEAK_CLIMB = 0.14;
	/** Sprint held while climbing: about 1.7 times vanilla's pace (4 blocks a second). */
	public static final double SPRINT_CLIMB = 0.28;
	/** Vanilla's slide down (the fastest it lets you fall on a climbable, 3 blocks a second). */
	public static final double SLIDE = -0.15;
	/** Sprint held while sliding down (not pressing in, not sneaking): twice vanilla's slide. */
	public static final double SPRINT_SLIDE = -0.3;
	/** How fast the pace eases toward the one wanted (blocks/tick per tick): vanilla to sprint in about 10 ticks. */
	public static final double EASE = 0.008;
	// ================================================================================================================

	/** The pace the climb has reached (up), and the slide's (down, negative); reset when off a climbable. */
	private static double climbPace = CLIMB, slidePace = SLIDE;
	/** Whether the next climb tick is the first of a climb (it starts at vanilla's pace, or slower if that's what's wanted). */
	private static boolean fresh = true;

	private LadderMoves() {
	}

	/** Whether {@code player} is on a ladder, vine, rope or scaffolding off the ground (the climb's pose, and its move hint). */
	public static boolean climbing(LocalPlayer player) {
		return !player.onGround() && player.onClimbable() && !player.isPassenger() && !player.isSwimming() && !player.getAbilities().flying;
	}

	/** Whether sideways movement on a climbable goes unclamped for {@code player} (walking pace). */
	public static boolean walksFree(LocalPlayer player) {
		return player.onGround() || !player.isCrouching();
	}

	/** Whether {@code player} has a move key held (a walk into a ladder is meant; a brush of its side is not). */
	public static boolean moving(LocalPlayer player) {
		return player.input.getMoveVector().lengthSquared() > 0.0F;
	}

	/** Whether the Sprint key is held (sprinting itself stops when you walk into a wall, so the key is what counts). */
	private static boolean sprintHeld() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.gui.screen() == null && com.jaymospowers.client.Running.held(minecraft);
	}

	/**
	 * The up speed {@code player} climbs at this tick, given what vanilla (and Agility, an Acrobat's climb) would set,
	 * {@code climb}: Sneak slows it, Sprint quickens it, and it eases from the last tick's pace toward that.
	 */
	public static double climbSpeed(LocalPlayer player, double climb) {
		double scale = climb / CLIMB;
		double want = player.isCrouching() ? SNEAK_CLIMB : sprintHeld() ? SPRINT_CLIMB : CLIMB;
		want *= scale;
		climbPace = fresh ? Math.min(CLIMB, want) : ease(climbPace, want);
		fresh = false;
		slidePace = SLIDE;
		return climbPace;
	}

	/** The fastest {@code player} may slide down a climbable this tick (negative), given vanilla's own {@code vanilla}. */
	public static double slideSpeed(LocalPlayer player, double vanilla) {
		double want = !player.isCrouching() && sprintHeld() ? SPRINT_SLIDE * (vanilla / SLIDE) : vanilla;
		slidePace = ease(slidePace, want);
		return slidePace;
	}

	/** Called each tick {@code player} isn't climbing: the next climb starts at vanilla's pace. */
	public static void offClimbable() {
		fresh = true;
		climbPace = CLIMB;
		slidePace = SLIDE;
	}

	private static double ease(double from, double to) {
		return from < to ? Math.min(to, from + EASE) : Math.max(to, from - EASE);
	}
}
