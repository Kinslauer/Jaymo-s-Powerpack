package com.jaymospowers.client.freerun;

import com.jaymospowers.client.LedgeClient;
import com.jaymospowers.client.jump.BulletJumpClient;
import com.jaymospowers.combat.Bash;
import com.jaymospowers.core.Ledge;
import com.jaymospowers.freerun.FastRun;
import com.jaymospowers.freerun.Freerun;
import com.jaymospowers.freerun.FreerunWalls;
import com.jaymospowers.freerun.Slide;
import com.jaymospowers.freerun.moves.RunMoves;
import com.jaymospowers.freerun.moves.WallHang;
import com.jaymospowers.power.web.WebParkour;
import com.jaymospowers.power.web.WebWallRun;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.14.3) The local player's freerunning (see {@link Freerun} for the moves, the rules and the numbers), from the
 * ranks Kingdoms gives them ({@link Freerun#PERKS}). Ticks after the powers (so a web slinger's own parkour and wall run
 * go first and this stands aside while one is on) and after the ledge grab (a ledge in reach is the ledge's).
 * <ul>
 * <li>A sprinting jump at something waist-high: vault it (Freerunner 1).</li>
 * <li>In the air: Jump held under a bar catches it (Bar Swing); sprinting alongside a wall runs along it (Wall
 * Runner); Jump pressed or held, or right-click held, at a tall wall you face clings to it (Climber), and from the water
 * the same keys pull you up onto it first; a fresh Jump beside a wall, or facing it with Back or a side held, kicks off
 * it (Freerunner 2), each face once till you land.</li>
 * <li>Clinging: forward climbs, strafe shimmies, Sneak lets go, Jump kicks off (Freerunner 2); the grip gives out, then
 * you slip. Climbed to the top, the ledge grab takes you and pulls you up and over.</li>
 * <li>Hanging: the body is held under the bar (the vanilla travel skipped, {@code LedgePlayerMixin}); Jump swings off it
 * forward, Sneak drops.</li>
 * </ul>
 * A held move (cling, hang, wall run) the server doesn't confirm within {@link #CONFIRM_TICKS} drops.
 * <p>
 * Andy's movement picks (2026-12-14): a kick off a wall with another facing it a few blocks across carries you into a
 * run along that one (the wall-to-wall kick, {@link #SWITCH_REACH}); a bow drawn on a wall run or a cling, or just off
 * one, holds you on the wall to aim ({@link WallHang}); Sneak held as you come down lands you in a slide
 * ({@link Slide#LANDING_HOLD_TICKS}); and a slide's Jump winds up and launches a bullet jump ({@code BulletJumpClient}).
 */
public final class FreerunClient {
	/** How far from the body (blocks) a wall is felt for a cling or a kick; to step onto it for a run, and to stay on it. */
	private static final double REACH = 0.35, RUN_REACH_ENTRY = 0.35, RUN_REACH = 0.3;
	/** Pressed into the wall this hard each tick while clinging, and while running along it. */
	private static final double HUG = 0.02, RUN_HUG = 0.06;
	/** Ticks a refused (unconfirmed) held move lasts, ticks to settle under a bar, and before another move after letting go. */
	private static final int CONFIRM_TICKS = 20, BAR_SETTLE_TICKS = 4, LET_GO_COOLDOWN = 8;
	/**
	 * Out of the water this many ticks before a grab: the server only sees you clear of it a tick or two after you are,
	 * and refuses a cling it thinks starts in the water.
	 */
	private static final int DRY_TICKS = 3;
	/** (0.15.12) Going round a corner while clinging: how far (blocks) and over how many ticks. */
	private static final double CORNER_STEP = 0.5;
	private static final int CORNER_TICKS = 3;
	/** (0.15.12) A wall hop flies this many ticks' worth of air drag (the sum of 0.91^n): speed = distance / this. */
	private static final double HOP_DRAG_SUM = 6.9;
	/** (review) Ticks a slide waits for the server's go-ahead before giving up. */
	private static final int SLIDE_CONFIRM_TICKS = 10;
	/** (ParCool track A) Moving along a bar: the leading hand is this far ahead of the body's middle (blocks). */
	private static final double BAR_HAND_AHEAD = 0.25;
	/** The wall-to-wall kick: a facing wall within this far (blocks) of a kick; the run onto it must come within this long (ticks). */
	private static final double SWITCH_REACH = 4.0;
	private static final int SWITCH_TICKS = 14;
	/** The landing slide: off the ground at least this long (ticks) first. */
	private static final int LANDING_AIR_TICKS = 4;
	/** A wall hang holds you this close in to the wall (blocks a tick) and lets you sink this slowly. */
	private static final double HANG_HUG = 0.03, HANG_SINK = 0.004;

	private static int kind = Freerun.NONE;
	/** Ticks since the local player was last in the water ({@link #DRY_TICKS}). */
	private static int dry;
	/** The wall's side for a cling or a run (null otherwise). */
	private static @Nullable Direction wall;
	/** The bar hung from, where the hang began and where it settles. */
	private static @Nullable BlockPos bar;
	private static Vec3 caughtAt = Vec3.ZERO, hangAt = Vec3.ZERO;
	/** A wall run's heading along the wall, speed and rise. */
	private static Vec3 along = Vec3.ZERO;
	private static double speed, up;
	private static int ticks, maxTicks, cooldown, airTicks;
	private static boolean confirmed, jumpWasDown;
	/** Wall faces kicked off and run along since last on the ground (bits by 3D index). */
	private static int kicked, ran;
	/** (review) Ticks of grip spent clinging since last on the ground, and how many were spent when this cling began: letting go and catching the wall again doesn't renew the grip. */
	private static int gripped, clingBase;
	/** (0.15.12) Wall faces run up since last on the ground; the vertical run's length in ticks. */
	private static int upRan, upMax;
	/** (0.15.67) Forward let go mid-run: sliding back down the wall. */
	private static boolean upSliding;
	/** (0.15.12) Ticks Sneak has been held in a fast run (the slide), and pushed at an edge (the edge catch). */
	private static int sneakTicks, edgeTicks, slideWait;
	/** Skips off water this slide has made, and ticks it has been in water in a row ({@link Slide#MAX_SKIPS}, {@link Slide#WET_GRACE_TICKS}). */
	private static int slideSkips, slideWet;
	/** (0.15.12) The heading and speed of the last sprinting tick on the ground (a slide starts from them), and the slide's own. */
	private static Vec3 runDir = Vec3.ZERO, slideDir = Vec3.ZERO;
	private static double runSpeed, slideSpeed;
	/** (0.18.85) Ticks since the last sprinting tick on the ground (a plain sprint's slide), and the wheel turned down mid-slide. */
	private static int sinceSprint = Integer.MAX_VALUE;
	private static boolean keepProne;
	/** (0.15.12) A corner being turned while clinging: ticks left, the step per tick and the wall that follows. */
	private static int cornerLeft;
	private static Vec3 cornerStep = Vec3.ZERO;
	private static @Nullable Direction cornerFace;
	/** (0.15.12) A wall hop: ticks left and the wall it is flying at. */
	private static int hopLeft;
	/** A grip taken with Use ends when the button is released. */
	private static boolean grabbed;
	/** The last wall run or cling's wall, and the tick it was left: a bow drawn just after still hangs on it. */
	private static @Nullable Direction lastWall;
	private static int offWallTick = -100;
	/** A wall hang: ticks left (0: none), its wall, and the faces hung on since landing (bits by 2D index). */
	private static int hangLeft, hung;
	private static @Nullable Direction hangFace;
	/** A kick toward a facing wall: ticks left to catch it, the wall and the way along it to run. */
	private static int switchLeft;
	private static @Nullable Direction switchTo;
	private static Vec3 switchAlong = Vec3.ZERO;
	/** Ticks Sneak has been held in this run of air, the last air tick's flat speed and heading, and a landing just now. */
	private static int airSneak;
	private static Vec3 airDir = Vec3.ZERO;
	private static double airSpeed;
	private static boolean landed;
	private static @Nullable Direction hopFace;

	private FreerunClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(FreerunClient::tick);
		WallSlideClient.init();
		WeaponStabClient.init();
	}

	/**
	 * In a held move: clinging, hanging from a bar, running along a wall or up one, climbing a pole, or sliding. (A fast
	 * run on its own is not: dodging out of a run is fine.)
	 */
	public static boolean active() {
		return kind == Freerun.CLING || kind == Freerun.BAR || kind == Freerun.WALL_RUN || kind == Freerun.UP_RUN || kind == Freerun.POLE
			|| kind == Freerun.SLIDE;
	}

	private static boolean useClimb(LocalPlayer player) {
		return Freerun.perk(player, Freerun.Perk.CLIMBER) >= 1 && useGrip(player);
	}

	private static boolean useGrip(LocalPlayer player) {
		Minecraft minecraft = Minecraft.getInstance();
		// (both hands empty and nothing in use: a shield raised or food eaten from the off hand isn't a climb)
		return minecraft.options.keyUse.isDown() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()
			&& !player.isUsingItem() && minecraft.gui.screen() == null && !LedgeClient.clickTaken(minecraft, player);
	}

	/** Clinging to a wall, hanging from a bar or from a pole (Sneak lets go: no zoom from it, see SneakZoom). */
	public static boolean holding() {
		return kind == Freerun.CLING || kind == Freerun.BAR || kind == Freerun.POLE;
	}

	/** Clinging to a wall (climbing it, shimmying along it or slipping down it): its hands are drawn in first person ({@code ClimbFirstPerson}). */
	public static boolean clinging() {
		return kind == Freerun.CLING;
	}

	/** The held or running move the local player is in ({@link Freerun#CLING}, {@link Freerun#SLIDE} and the rest; {@link Freerun#NONE} if none): the move hints read it. */
	public static int move() {
		return kind;
	}

	/** Hanging from a bar: {@link #travel} moves the body instead of the vanilla travel. */
	public static boolean hanging() {
		return kind == Freerun.BAR;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			reset();
			return;
		}
		AirFlipClient.tick(minecraft, player);
		Freerun.balanceSlow(player);
		com.jaymospowers.body.Wading.slow(player);
		Input input = player.input.keyPresses;
		boolean jumpPressed = input.jump() && !jumpWasDown;
		jumpWasDown = input.jump();
		if (cooldown > 0) {
			cooldown--;
		}
		dry = player.isInWater() ? 0 : Math.min(dry + 1, DRY_TICKS);
		boolean sneakDown = Minecraft.getInstance().options.keyShift.isDown() && Minecraft.getInstance().gui.screen() == null;
		landed = false;
		if (player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable()) {
			landed = player.onGround() && airTicks >= LANDING_AIR_TICKS && airSneak >= Slide.LANDING_HOLD_TICKS;
			kicked = 0;
			ran = 0;
			upRan = 0;
			gripped = 0;
			airTicks = 0;
			hung = 0;
			hangLeft = 0;
			switchLeft = 0;
			airSneak = 0;
			} else {
			airTicks++;
			airSneak = sneakDown ? airSneak + 1 : 0;
			Vec3 flat = player.getDeltaMovement().horizontal();
			airSpeed = flat.length();
			if (airSpeed > 1.0E-3) {
				airDir = flat.normalize();
			}
		}
		if (sinceSprint < Integer.MAX_VALUE) {
			sinceSprint++;
		}
		if (player.isSprinting() && player.onGround()) {
			sinceSprint = 0;
			Vec3 step = new Vec3(player.getX() - player.xo, 0.0, player.getZ() - player.zo);
			if (step.lengthSqr() > 0.0025) {
				runDir = step.normalize();
				runSpeed = step.length();
			}
		}
		if (kind == Freerun.NONE && waterClimb(player, input)) {
			return;
		}
		// (0.14.5) a broken arm or a sprained foot mid-climb or mid-hang lets go (Wounds)
		// a slide reaching water skips off it: the water doesn't end it for the skip's own few ticks (canMove rules water out)
		slideWet = kind == Freerun.SLIDE && player.isInWater() && !player.isInLava() ? slideWet + 1 : 0;
		boolean free = !player.isSpectator() && (Freerun.canMove(player, kind) || slideWet > 0 && slideWet <= Slide.WET_GRACE_TICKS) && !LedgeClient.active()
			&& !com.jaymospowers.client.power.web.WebPowerClient.parkourBusy();
		if (!free) {
			if (active()) {
				end(player);
			}
			kind = Freerun.NONE;
			return;
		}
		if (BulletJumpClient.launchedNow(player) && kind != Freerun.SLIDE) {
			// (Andy's movement picks) this press was a bullet jump's, off the ground or off the wall: not a kick, a grab or a run too
			if (active()) {
				end(player);
			}
			hangLeft = 0;
			switchLeft = 0;
			return;
		}
		if (tickHang(player, input, jumpPressed)) {
			return;
		}
		switch (kind) {
			case Freerun.CLING -> tickCling(player, input, jumpPressed);
			case Freerun.WALL_RUN -> tickRun(player, input, jumpPressed);
			case Freerun.UP_RUN -> tickUp(player, input, jumpPressed);
			case Freerun.POLE -> tickPole(player, input, jumpPressed);
			case Freerun.SLIDE -> tickSlide(player, jumpPressed);
			case Freerun.HOP -> tickHop(player);
			case Freerun.BAR -> tickBar(player, input, jumpPressed);
			case Freerun.VAULT, Freerun.WALL_JUMP -> {
				// the pose plays out on the server's clock; here the move is done once it has its push
				if (++ticks > 2) {
					kind = Freerun.NONE;
				}
			}
			default -> tryStart(player, input, jumpPressed);
		}
	}

	private static void tryStart(LocalPlayer player, Input input, boolean jumpPressed) {
		if (tryLandingSlide(player)) {
			return;
		}
		if (cooldown > 0) {
			return;
		}
		// Catch before a sprint can turn into a wall run, even with Sneak still down from launch.
		if (!player.onGround() && dry >= DRY_TICKS && useGrip(player)
			&& (player.getDirection() != lastWall || player.tickCount - offWallTick >= LET_GO_COOLDOWN)
			&& Freerun.canMove(player, Freerun.CLING) && tryCling(player)) {
			grabbed = true;
			return;
		}
		if (trySlide(player, input) || tryEdge(player, input)) {
			return;
		}
		if (!player.onGround() && tryRunAcross(player, input)) {
			return;
		}
		// (the jump off the ground has already happened this tick: airborne one tick)
		if (jumpPressed && airTicks <= 1 && player.isSprinting() && input.forward() && Freerun.canVault(player)
			&& tryVault(player)) {
			return;
		}
		if (player.onGround()) {
			// right-click held at a wall to climb: the jump up onto it that Jump would make
			if (useClimb(player) && !input.shift() && Freerun.canMove(player, Freerun.CLING)
				&& Freerun.climbable(player.level(), player, player.getDirection(), REACH)) {
				player.jumpFromGround();
			}
			return;
		}
		double vy = player.getDeltaMovement().y;
		if (input.jump() && vy > -0.4 && Freerun.perk(player, Freerun.Perk.BAR_SWING) >= 1 && Freerun.canMove(player, Freerun.BAR) && tryBar(player)) {
			return;
		}
		// (Andy's skill-tree locks) running up a wall is learned: Wall Runner (refused only when a wall was there to run up)
		if (jumpPressed && airTicks <= 1 && input.forward() && !input.shift() && player.isSprinting()
			&& (FastRun.active(player) || Freerun.perk(player, Freerun.Perk.WALL_RUNNER) >= 1) && Freerun.canMove(player, Freerun.UP_RUN)
			&& tryUpRun(player)) {
			return;
		}
		if (tryPole(player, input)) {
			return;
		}
		if (input.forward() && !input.shift() && player.isSprinting() && Freerun.perk(player, Freerun.Perk.WALL_RUNNER) >= 1 && tryRun(player)) {
			return;
		}
		// Andy's picks (2026-12-12, "i cant get onto the boat reliably after falling or jumping off"): Space pressed or held
		// at the wall you face grabs it, forward or not, unless Back or a side is held without forward (that Jump is the
		// kick off it, below).
		boolean kickKeys = !input.forward() && (input.backward() || input.left() || input.right());
		if (input.jump() && !kickKeys && !input.shift() && dry >= DRY_TICKS
			&& Freerun.canMove(player, Freerun.CLING) && tryCling(player)) {
			return;
		}
		if (jumpPressed && airTicks > 2 && Freerun.perk(player, Freerun.Perk.FREERUNNER) >= 2) {
			tryKick(player, null);
		}
	}

	/**
	 * Andy's picks ("From the water"): treading water at the foot of a wall or hull you can climb, one that rises over
	 * your head, Space or right-click held pulls you up out of the water against it; clear of the water, the same keys
	 * grab it ({@link #tryStart}) and you climb on as usual. A lower edge is the ledge grab's ({@code LedgeClient}).
	 */
	private static boolean waterClimb(LocalPlayer player, Input input) {
		if (!player.isInWater() || player.isUnderWater() || cooldown > 0 || input.shift() || player.isSpectator() || LedgeClient.active()
			|| !(input.jump() || useClimb(player)) || !Freerun.canClimbFromWater(player)) {
			return false;
		}
		Direction face = player.getDirection();
		if (!Freerun.climbable(player.level(), player, face, REACH)) {
			return false;
		}
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(face.getStepX() * HUG * 2.0, Math.max(v.y, Freerun.WATER_PULL), face.getStepZ() * HUG * 2.0);
		player.resetFallDistance();
		return true;
	}

	// ---- vault --------------------------------------------------------------------------------------------------------

	/** A sprinting jump at something waist-high: up and over it, keeping every bit of the run's speed. */
	private static boolean tryVault(LocalPlayer player) {
		Vec3 dir = Vec3.directionFromRotation(0.0F, player.getYRot());
		double height = Freerun.vaultHeight(player.level(), player, dir, Freerun.VAULT_REACH);
		if (height <= 0.0) {
			return false;
		}
		double forward = Math.max(Freerun.VAULT_FORWARD, player.getDeltaMovement().horizontal().length())
			* com.jaymospowers.core.ArmourEase.plateEase(player, com.jaymospowers.core.ArmourEase.PLATE_VAULT);
		player.setDeltaMovement(dir.scale(forward).add(0.0, height > 1.0 ? Freerun.VAULT_UP_HIGH : Freerun.VAULT_UP_LOW, 0.0));
		start(player, Freerun.VAULT, null, BlockPos.ZERO);
		cooldown = Freerun.VAULT_COOLDOWN;
		return true;
	}

	// ---- cling, climb, kick -------------------------------------------------------------------------------------------

	private static boolean tryCling(LocalPlayer player) {
		return tryCling(player, player.getDirection(), false);
	}

	/** Cling to the wall on side {@code facing} ({@code turn}: from a run or a hop, so turn the body to it). */
	private static boolean tryCling(LocalPlayer player, Direction facing, boolean turn) {
		int grip = Freerun.grip(player);
		if (gripped >= grip || player.getDeltaMovement().y < -Freerun.CLING_CATCH_FALL || !Freerun.climbable(player.level(), player, facing, REACH)) {
			return false;
		}
		if (turn) {
			snapYaw(player, facing);
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		start(player, Freerun.CLING, facing, BlockPos.ZERO);
		grabbed = false;
		clingBase = gripped;
		return true;
	}

	private static void tickCling(LocalPlayer player, Input input, boolean jumpPressed) {
		Direction face = wall;
		ticks++;
		gripped = clingBase + ticks;
		Integer move = player.getAttached(Freerun.MOVE);
		if (face == null || !confirm(move != null && WebParkour.kind(move) == Freerun.CLING) || player.onGround()
			|| (grabbed ? !jumpPressed && !Minecraft.getInstance().options.keyUse.isDown() : input.shift())) {
			letGo(player);
			return;
		}
		if (cornerLeft > 0) {
			// going round a corner: carried a step along, then the wall that follows is the new one
			cornerLeft--;
			player.setDeltaMovement(cornerStep);
			player.resetFallDistance();
			if (cornerLeft == 0) {
				wall = cornerFace;
			}
			return;
		}
		if (jumpPressed) {
			if (!input.forward() && (input.backward() || input.left() || input.right()) && tryHop(player, face, input)) {
				return;
			}
			if (grabbed || Freerun.perk(player, Freerun.Perk.FREERUNNER) >= 2) {
				tryKick(player, face);
				return;
			}
		}
		int grip = Freerun.grip(player);
		if (gripped > grip + Freerun.SLIP_TICKS) {
			letGo(player);
			return;
		}
		// right-click held climbs as forward does
		boolean upHeld = input.forward() || useClimb(player);
		if (upHeld) {
			// at the top: the ledge grab takes over and pulls you up and over
			Ledge.Spot spot = Ledge.find(player);
			if (spot != null) {
				end(player);
				LedgeClient.catchFromClimb(player, spot);
				return;
			}
		}
		double strafeIn = (input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0);
		if (strafeIn != 0.0) {
			Direction toward = strafeIn > 0.0 ? face.getCounterClockWise() : face.getClockWise();
			if (WebWallRun.wallAt(player.level(), player, toward, 0.2) && Freerun.climbable(player.level(), player, toward, REACH)) {
				// (0.15.12) an inside corner: the wall you shimmy into takes over
				wall = toward;
				snapYaw(player, toward);
				player.setDeltaMovement(Vec3.ZERO);
				return;
			}
			if (!WebWallRun.wallAt(player.level(), player, face, REACH)) {
				// (0.15.12) an outside corner: round it, onto the wall's end face
				Direction round = toward.getOpposite();
				AABB moved = player.getBoundingBox().move(face.getStepX() * CORNER_STEP, 0.0, face.getStepZ() * CORNER_STEP);
				if (player.level().noCollision(player, moved) && FreerunWalls.wallAtBox(player.level(), player, moved, round, REACH)) {
					cornerLeft = CORNER_TICKS;
					cornerFace = round;
					cornerStep = new Vec3(face.getStepX(), 0.0, face.getStepZ()).scale(CORNER_STEP / CORNER_TICKS);
					snapYaw(player, round);
					return;
				}
			}
		}
		if (!WebWallRun.wallAt(player.level(), player, face, REACH)) {
			if (upHeld && FreerunWalls.free(player.level(), player, player.getBoundingBox().move(0.0, 0.6, 0.0))) {
				// the wall ran out under the hands with no ledge to catch: a scramble up and over it
				scramble(player, face);
				return;
			}
			letGo(player);
			return;
		}
		boolean slipping = gripped > grip;
		// (Parkour animations, track 2) Back climbs down hand under hand, as fast as you climb up
		double vertical = slipping ? -Freerun.SLIP_SPEED : upHeld ? Freerun.climbSpeed(player)
			: input.backward() ? -Freerun.climbSpeed(player) : 0.0;
		Direction left = face.getCounterClockWise();
		double strafe = (input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0);
		Vec3 into = new Vec3(face.getStepX(), 0.0, face.getStepZ()).scale(HUG);
		Vec3 side = new Vec3(left.getStepX(), 0.0, left.getStepZ()).scale(strafe * Freerun.SHIMMY_SPEED * com.jaymospowers.core.Agility.factor(player));
		player.setDeltaMovement(side.add(into).add(0.0, vertical, 0.0));
		player.resetFallDistance();
		if (slipping && ticks % 4 == 0) {
			Vec3 at = player.position().add(face.getStepX() * 0.35, 1.2, face.getStepZ() * 0.35);
			player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, 0.0, 0.02, 0.0);
		}
	}

	/**
	 * (Parkour animations, track 2: "climb down", docs/CombatAnimations-Plan.md) From a ledge hang, Back held past the
	 * castaway's moment ({@code LedgeClient}): down onto the wall under the edge, clinging, to climb on down it hand under
	 * hand. False if there's no wall to cling to there (then the hang lets go as before). Sent while the hang still holds,
	 * so the server takes the cling from it ({@link Freerun#climbsDownFrom}).
	 */
	public static boolean climbDownFrom(LocalPlayer player, Direction face) {
		if (kind != Freerun.NONE || cooldown > 0 || gripped >= Freerun.grip(player) || !Freerun.climbsDownFrom(player.level(), player, face, REACH)) {
			return false;
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		start(player, Freerun.CLING, face, BlockPos.ZERO);
		grabbed = false;
		clingBase = gripped;
		return true;
	}

	/** The wall ran out (or a pole's top): up and over it, a scramble. */
	private static void scramble(LocalPlayer player, Direction face) {
		player.setDeltaMovement(new Vec3(face.getStepX(), 0.0, face.getStepZ()).scale(WebParkour.MANTLE_IN).add(0.0, WebParkour.MANTLE_UP, 0.0));
		player.resetFallDistance();
		end(player);
	}

	/** Turn the body to face a wall at once. */
	private static void snapYaw(LocalPlayer player, Direction face) {
		player.setYRot(face.toYRot());
		player.yRotO = player.getYRot();
		player.setYHeadRot(player.getYRot());
		player.yHeadRotO = player.getYRot();
	}

	/** The way the movement keys point in the world (x, z), with or without forward. */
	private static Vec3 keysDirection(LocalPlayer player, Input input, boolean withForward) {
		Vec3 f = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 l = new Vec3(f.z, 0.0, -f.x);
		Vec3 mv = l.scale((input.left() ? 1.0 : 0.0) - (input.right() ? 1.0 : 0.0))
			.add(f.scale((withForward && input.forward() ? 1.0 : 0.0) - (input.backward() ? 1.0 : 0.0)));
		return mv.lengthSqr() < 1.0E-4 ? Vec3.ZERO : mv.normalize();
	}

	/** Let go of the wall: a little push off it, the fall from here on yours. */
	private static void letGo(LocalPlayer player) {
		Direction face = wall;
		end(player);
		cooldown = LET_GO_COOLDOWN;
		if (face != null) {
			player.setDeltaMovement(-face.getStepX() * Freerun.LET_GO_PUSH, Math.min(0.0, player.getDeltaMovement().y), -face.getStepZ() * Freerun.LET_GO_PUSH);
		}
	}

	/** Kick off a wall: the one held ({@code from}), else one in front or beside you not kicked off since you landed. */
	private static void tryKick(LocalPlayer player, @Nullable Direction from) {
		Direction face = from;
		if (face == null) {
			Direction facing = player.getDirection();
			if ((kicked & 1 << facing.get3DDataValue()) == 0 && WebWallRun.wallAt(player.level(), player, facing, REACH)) {
				face = facing;
			} else {
				for (Direction side : Direction.Plane.HORIZONTAL) {
					if ((kicked & 1 << side.get3DDataValue()) == 0 && WebWallRun.wallAt(player.level(), player, side, REACH)) {
						face = side;
						break;
					}
				}
			}
		}
		if (face == null) {
			return;
		}
		Vec3 normal = new Vec3(face.getStepX(), 0.0, face.getStepZ());
		Vec3 out = normal.scale(-Freerun.KICK_OUT);
		Vec3 flat = kind == Freerun.WALL_RUN ? along.scale(speed) : player.getDeltaMovement().horizontal();
		Vec3 keep = flat.subtract(normal.scale(flat.dot(normal))).scale(Freerun.KICK_KEEP);
		player.setDeltaMovement(keep.add(out).add(0.0, Freerun.KICK_UP, 0.0));
		kicked |= 1 << face.get3DDataValue();
		lastWall = face;
		offWallTick = player.tickCount;
		hangLeft = 0;
		aimAcross(player, face, keep);
		// (from a cling or a run the server swaps that move for the kick)
		kind = Freerun.NONE;
		wall = null;
		start(player, Freerun.WALL_JUMP, face, BlockPos.ZERO);
		Vec3 at = player.position().add(face.getStepX() * 0.4, 0.6, face.getStepZ() * 0.4);
		for (int i = 0; i < 5; i++) {
			player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, out.x * 0.1, 0.02, out.z * 0.1);
		}
	}

	/**
	 * The wall-to-wall kick (Andy's movement picks): kicking off {@code face} with a wall facing it within
	 * {@link #SWITCH_REACH}, and Wall Runner learnt, the next {@link #SWITCH_TICKS} watch for that wall to run along it,
	 * the way you were heading along the first ({@code keep}), else the way you look.
	 */
	private static void aimAcross(LocalPlayer player, Direction face, Vec3 keep) {
		switchLeft = 0;
		if (Freerun.perk(player, Freerun.Perk.WALL_RUNNER) < 1) {
			return;
		}
		Direction across = face.getOpposite();
		boolean found = false;
		for (double reach = 1.0; reach <= SWITCH_REACH; reach += 0.5) {
			if (WebWallRun.wallAt(player.level(), player, across, reach)) {
				found = true;
				break;
			}
		}
		if (!found) {
			return;
		}
		Vec3 tangent = new Vec3(-across.getStepZ(), 0.0, across.getStepX());
		Vec3 heading = keep.lengthSqr() > 0.004 ? keep : Vec3.directionFromRotation(0.0F, player.getYRot());
		switchAlong = heading.dot(tangent) >= 0.0 ? tangent : tangent.scale(-1.0);
		switchTo = across;
		switchLeft = SWITCH_TICKS;
	}

	/** Flying across from a kick: reached the facing wall, forward held, a run along it, rising (the server lets a wall run before be run again). */
	private static boolean tryRunAcross(LocalPlayer player, Input input) {
		if (switchLeft <= 0 || switchTo == null) {
			return false;
		}
		switchLeft--;
		Direction face = switchTo;
		if (!input.forward() || input.shift() || !Freerun.canMove(player, Freerun.WALL_RUN) || !WebWallRun.wallAt(player.level(), player, face, RUN_REACH_ENTRY)) {
			return false;
		}
		switchLeft = 0;
		along = switchAlong;
		maxTicks = Freerun.RUN_TICKS[Mth.clamp(Freerun.perk(player, Freerun.Perk.WALL_RUNNER), 1, Freerun.RUN_TICKS.length) - 1];
		speed = Math.min(WebWallRun.RUN_SPEED_MAX, Math.max(WebWallRun.RUN_SPEED_MIN, player.getDeltaMovement().horizontal().dot(along)));
		up = WebWallRun.RUN_LIFT_MAX;
		ran |= 1 << face.get3DDataValue();
		player.setDeltaMovement(along.scale(speed).add(0.0, up, 0.0));
		player.resetFallDistance();
		start(player, Freerun.WALL_RUN, face, BlockPos.ZERO);
		return true;
	}

	/**
	 * The wall hang (Andy's movement picks, {@link WallHang}): a bow drawn (or a spear or trident readied) on a wall run
	 * or a cling, or within {@link WallHang#AFTER_TICKS} of leaving one, holds you on that wall for {@link WallHang#TICKS}.
	 * Letting go of the draw, Sneak, the ground or the wall gone ends it; Jump ends it and goes on to kick off. True while
	 * it holds the body (nothing else this tick).
	 */
	private static boolean tickHang(LocalPlayer player, Input input, boolean jumpPressed) {
		if (hangLeft <= 0) {
			if (player.onGround() || !Bash.drawing(player) || !Freerun.canMove(player) || !ClientPlayNetworking.canSend(RunMoves.Ask.TYPE)) {
				return false;
			}
			Direction face = kind == Freerun.WALL_RUN || kind == Freerun.CLING ? wall
				: kind == Freerun.NONE && player.tickCount - offWallTick <= WallHang.AFTER_TICKS ? lastWall : null;
			if (face == null || (hung & 1 << face.get2DDataValue()) != 0 || !com.jaymospowers.stamina.Feathers.canSpend(player, WallHang.COST)
				|| !WebWallRun.wallAt(player.level(), player, face, RUN_REACH_ENTRY + 0.3)) {
				return false;
			}
			if (active()) {
				end(player);
			}
			hangLeft = WallHang.TICKS;
			hangFace = face;
			hung |= 1 << face.get2DDataValue();
			switchLeft = 0;
			ClientPlayNetworking.send(new RunMoves.Ask(RunMoves.WALL_HANG, face.get2DDataValue()));
		}
		Direction face = hangFace;
		if (face == null || --hangLeft <= 0 || jumpPressed || input.shift() || player.onGround() || !Bash.drawing(player)
			|| !WebWallRun.wallAt(player.level(), player, face, RUN_REACH_ENTRY + 0.3)) {
			hangLeft = 0;
			if (face != null) {
				lastWall = face;
				offWallTick = player.tickCount;
			}
			// (Jump goes on to the kick off it, below)
			return false;
		}
		player.setDeltaMovement(face.getStepX() * HANG_HUG, -HANG_SINK, face.getStepZ() * HANG_HUG);
		player.resetFallDistance();
		return true;
	}

	/** A wall hang holds the local player (the aimed glide stands aside). */
	public static boolean wallHanging() {
		return hangLeft > 0;
	}

	/** Keep the aimed height and sideways motion, bouncing any push into the gripped wall back out. */
	public static Vec3 launchLook(LocalPlayer player) {
		Vec3 look = player.getLookAngle();
		if (!clinging() || wall == null) {
			return look;
		}
		Vec3 normal = new Vec3(wall.getStepX(), 0.0, wall.getStepZ());
		return look.subtract(normal.scale(2.0 * Math.max(0.0, look.dot(normal))));
	}

	public static boolean onLaunchWall() {
		return kind == Freerun.WALL_RUN || kind == Freerun.CLING || hangLeft > 0 || WallSlideClient.sliding();
	}

	/**
	 * The landing slide (Andy's movement picks): just down from {@link #LANDING_AIR_TICKS} or more in the air, with Sneak
	 * held through the last {@link Slide#LANDING_HOLD_TICKS} of it and moving at {@link Slide#LANDING_MIN_SPEED} or more,
	 * a slide at that speed the way you were going.
	 */
	private static boolean tryLandingSlide(LocalPlayer player) {
		if (!landed) {
			return false;
		}
		landed = false;
		return airSpeed >= Slide.LANDING_MIN_SPEED && Minecraft.getInstance().options.keyShift.isDown() && slideOutOf(player, airDir, airSpeed);
	}

	// ---- wall run -----------------------------------------------------------------------------------------------------

	/** Step onto a wall at your side, if you're moving along it fast enough (as {@code WebWallRunClient} does). */
	private static boolean tryRun(LocalPlayer player) {
		Vec3 v = player.getDeltaMovement();
		Vec3 flat = v.horizontal();
		if (flat.length() < WebWallRun.ENTRY_SPEED || v.y < -WebWallRun.ENTRY_FALL_MAX) {
			return false;
		}
		Vec3 heading = flat.normalize();
		Direction best = null;
		double bestInto = WebWallRun.ENTRY_INTO;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if ((ran & 1 << side.get3DDataValue()) != 0) {
				continue;
			}
			double into = heading.dot(new Vec3(side.getStepX(), 0.0, side.getStepZ()));
			if (Math.abs(into) <= bestInto && into > -0.3 && WebWallRun.wallAt(player.level(), player, side, RUN_REACH_ENTRY)) {
				best = side;
				bestInto = Math.abs(into);
			}
		}
		if (best == null) {
			return false;
		}
		Vec3 tangent = new Vec3(-best.getStepZ(), 0.0, best.getStepX());
		along = heading.dot(tangent) >= 0.0 ? tangent : tangent.scale(-1.0);
		maxTicks = Freerun.RUN_TICKS[Mth.clamp(Freerun.perk(player, Freerun.Perk.WALL_RUNNER), 1, Freerun.RUN_TICKS.length) - 1];
		speed = Math.min(WebWallRun.RUN_SPEED_MAX, Math.max(WebWallRun.RUN_SPEED_MIN, flat.length()));
		up = Math.min(WebWallRun.RUN_LIFT_MAX, Math.max(v.y, WebWallRun.RUN_LIFT));
		ran |= 1 << best.get3DDataValue();
		player.setDeltaMovement(along.scale(speed).add(0.0, up, 0.0));
		player.resetFallDistance();
		start(player, Freerun.WALL_RUN, best, BlockPos.ZERO);
		return true;
	}

	private static void tickRun(LocalPlayer player, Input input, boolean jumpPressed) {
		Direction face = wall;
		ticks++;
		if (face == null || !confirm(player.getAttached(Freerun.WALL) != null) || !input.forward() || input.shift() || ticks > maxTicks
			|| player.onGround() || !WebWallRun.wallAt(player.level(), player, face, RUN_REACH)) {
				// (0.15.12) pressing toward the wall as the run ends: take hold of it (anyone since 0.17.76)
				if (face != null && !input.shift() && !player.onGround()
					&& keysDirection(player, input, false).dot(new Vec3(face.getStepX(), 0.0, face.getStepZ())) > 0.5
					&& Freerun.canMove(player, Freerun.CLING) && tryCling(player, face, false)) {
					return;
				}
				// off the wall: the run's speed carries on into the air
				end(player);
				return;
			}
		if (jumpPressed) {
			if (Freerun.perk(player, Freerun.Perk.FREERUNNER) >= 2) {
				tryKick(player, face);
			}
			return;
		}
		Vec3 moved = new Vec3(player.getX() - player.xo, 0.0, player.getZ() - player.zo);
		if (ticks > 1 && moved.dot(along) < speed * 0.3) {
			// ran into something ahead
			end(player);
			return;
		}
		up = Math.max(-WebWallRun.RUN_FALL_MAX, up - WebWallRun.RUN_GRAVITY);
		Vec3 into = new Vec3(face.getStepX(), 0.0, face.getStepZ()).scale(RUN_HUG);
		player.setDeltaMovement(along.scale(speed).add(into).add(0.0, up, 0.0));
		player.resetFallDistance();
		if (ticks % 3 == 0) {
			Vec3 at = player.position().add(face.getStepX() * 0.35, 0.2, face.getStepZ() * 0.35);
			player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, -along.x * 0.05, 0.01, -along.z * 0.05);
		}
	}

	// ---- fast run slide -----------------------------------------------------------------------------------------------

	/**
	 * (0.15.12) In a fast run (or, 0.18.85, a plain sprint), Sneak held {@link Slide#HOLD_TICKS} ticks: drop into
	 * a slide. Out of a fast run it's a head-first dive onto the belly, out of a plain sprint feet first on the back.
	 */
	private static boolean trySlide(LocalPlayer player, Input input) {
		boolean sneak = Minecraft.getInstance().options.keyShift.isDown();
		if (!Freerun.canSlide(player)) {
			// (Andy's skill-tree locks) learned: Slide. Without it Sneak in a run is a plain sneak; held as long as a slide
			// wants, you're told so, once a hold
			if (running(player) && sneak && !input.jump() && player.onGround() && Freerun.canMove(player, Freerun.SLIDE)) {
				if (++sneakTicks == Slide.HOLD_TICKS) {
					com.jaymospowers.core.TreeLocks.refuse(player, com.jaymospowers.core.TreeLocks.SLIDE);
				}
			} else {
				sneakTicks = 0;
			}
			return false;
		}
		// (0.21.36) the Sneak key itself: while the hold builds, the movement doesn't see it (slideWindup)
		if (!slideHoldable(player, sneak, input.jump())) {
			sneakTicks = 0;
			return false;
		}
		if (++sneakTicks < Slide.HOLD_TICKS) {
			return false;
		}
		sneakTicks = 0;
		slideDir = runDir.lengthSqr() > 0.5 ? runDir : Vec3.directionFromRotation(0.0F, player.getYRot());
		slideSpeed = Mth.clamp(runSpeed * Slide.BOOST, Slide.MIN_SPEED, Slide.MAX_SPEED);
		slideWait = 0;
		slideSkips = 0;
		keepProne = false;
		player.setDeltaMovement(slideDir.x * slideSpeed, player.getDeltaMovement().y, slideDir.z * slideSpeed);
		start(player, Freerun.SLIDE, null, BlockPos.ZERO);
		return true;
	}

	/**
	 * A slide out of something else's landing (the breach leap out of the water, {@code RunMovesClient}): along {@code dir} at
	 * {@code speed} (blocks a tick), as if the Sneak hold had run its course. False if the body isn't free for one.
	 */
	public static boolean slideOutOf(LocalPlayer player, Vec3 dir, double speed) {
		if (kind != Freerun.NONE || cooldown > 0 || !player.onGround() || player.isSpectator() || !Freerun.canMove(player, Freerun.SLIDE)
			|| !Freerun.canSlide(player) || LedgeClient.active() || com.jaymospowers.client.power.web.WebPowerClient.parkourBusy() || dir.lengthSqr() < 1.0E-4) {
			return false;
		}
		sneakTicks = 0;
		slideDir = dir.normalize();
		slideSpeed = Mth.clamp(speed * Slide.BOOST, Slide.MIN_SPEED, Slide.MAX_SPEED);
		slideWait = 0;
		keepProne = false;
		player.setDeltaMovement(slideDir.x * slideSpeed, player.getDeltaMovement().y, slideDir.z * slideSpeed);
		start(player, Freerun.SLIDE, null, BlockPos.ZERO);
		return true;
	}

	/** (0.21.36) Whether Sneak held now counts toward a slide: running on the ground, no move under way, free to slide. */
	private static boolean slideHoldable(LocalPlayer player, boolean sneak, boolean jump) {
		return sneak && !jump && player.onGround() && running(player) && Freerun.canMove(player, Freerun.SLIDE)
			&& Freerun.canSlide(player);
	}

	/** Running enough to slide: a fast run, a sprint, or a sprint just let go. */
	private static boolean running(LocalPlayer player) {
		return FastRun.active(player) || player.isSprinting() || sinceSprint <= Slide.SPRINT_GRACE_TICKS;
	}

	/**
	 * (0.21.36) Andy: "sprint slide should be activated after 1.5s of holding, it still activates too easy". While Sneak is
	 * held in a run, short of {@link Slide#HOLD_TICKS}, the Sneak bit is kept off the movement ({@code StanceInputMixin}),
	 * so you keep running (no slowing to a sneak, the sprint and the fast run kept) and a short hold does nothing;
	 * held the full 1.5 s, you slide. Let go early and you just run on.
	 */
	public static boolean slideWindup() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || kind != Freerun.NONE || cooldown > 0 || player.isSpectator() || LedgeClient.active()
			|| com.jaymospowers.client.power.web.WebPowerClient.parkourBusy()) {
			return false;
		}
		return sneakTicks < Slide.HOLD_TICKS && slideHoldable(player, minecraft.options.keyShift.isDown(), minecraft.options.keyJump.isDown());
	}

	private static void tickSlide(LocalPlayer player, boolean jumpPressed) {
		if (!player.hasAttached(Slide.SLIDING)) {
			// (review) the body only changes once the server says so, so both sides always agree on the hitbox
			if (++slideWait > SLIDE_CONFIRM_TICKS) {
				end(player);
				cooldown = Slide.COOLDOWN;
			}
			return;
		}
		ticks++;
		slideSpeed *= Slide.FRICTION;
		if (player.isInWater() && !player.isInLava() && (slideSkips == 0 || ticks > Slide.SKIP_GAP_TICKS)) {
			// reached water (and not still rising off the last skip): skip off the surface and slide on, twice at most (the timer restarts); then the water has you
			if (slideSkips >= Slide.MAX_SKIPS || slideSpeed < Slide.SKIP_MIN_SPEED) {
				endSlide(player);
				return;
			}
			slideSkips++;
			slideSpeed *= Slide.SKIP_KEEP;
			slideWet = 0;
			ticks = 0;
			player.setDeltaMovement(slideDir.x * slideSpeed, Slide.SKIP_UP, slideDir.z * slideSpeed);
			if (ClientPlayNetworking.canSend(com.jaymospowers.freerun.moves.RunMoves.Ask.TYPE)) {
				ClientPlayNetworking.send(new com.jaymospowers.freerun.moves.RunMoves.Ask(com.jaymospowers.freerun.moves.RunMoves.WATER_SKIP, 0L));
			}
			return;
		}
		boolean aloft = !player.onGround() && airTicks > 0 && slideNear(player);
		if (aloft) {
			// left the ground over ground (or water) close below: a slope. The timer restarts, and a downhill ride gains a little speed
			ticks = 0;
			if (!player.level().containsAnyLiquid(player.getBoundingBox().expandTowards(0.0, -Slide.SLOPE_DROP, 0.0))) {
				slideSpeed = Math.min(Slide.MAX_SPEED, slideSpeed + Slide.SLOPE_GAIN);
			}
		}
		if (BulletJumpClient.charging()) {
			// (Andy's movement picks) the charged launch: Jump held winds it up, let go (or the slide running out) launches.
			// Winding up, the slide's clock stands still and it slows less
			ticks--;
			slideSpeed = slideSpeed / Slide.FRICTION * com.jaymospowers.freerun.moves.BulletJump.CHARGE_FRICTION;
			boolean ending = BulletJumpClient.overheld() || ticks > Slide.TICKS || !player.onGround() && airTicks > 2 && !aloft || slideSpeed < Slide.STOP_SPEED
				|| ticks > 2 && player.horizontalCollision;
			if (!player.input.keyPresses.jump() || ending) {
				BulletJumpClient.release(player);
				endSlide(player);
				return;
			}
			BulletJumpClient.charge(player);
		} else if (jumpPressed) {
			// with an air jump to spend (or the Agility for it), a bullet jump the way you look, wound up while Jump is held (BulletJumpClient)
			if (BulletJumpClient.startCharge(player)) {
				player.setDeltaMovement(slideDir.x * slideSpeed, player.getDeltaMovement().y, slideDir.z * slideSpeed);
				return;
			}
			// a jump out of it keeps the speed
			double out = Math.min(Slide.MAX_SPEED + 0.2, slideSpeed * Slide.JUMP_KEEP + 0.1);
			player.setDeltaMovement(slideDir.x * out, Slide.JUMP_UP, slideDir.z * out);
			endSlide(player);
			return;
		}
		if (ticks > Slide.TICKS || !player.onGround() && airTicks > 2 && !aloft || slideSpeed < Slide.STOP_SPEED || ticks > 2 && player.horizontalCollision) {
			if (player.onGround() && (player.input.keyPresses.shift() || keepProne)) {
				// (0.15.108) Sneak still held: stay down, prone, till it's let go (no running on out of it). (0.18.85) Or the
				// wheel turned down mid-slide: prone till you get up. Lying the way you slid: a dive on the belly, else the back.
				boolean back = !Slide.belly(player);
				end(player);
				cooldown = Slide.COOLDOWN;
				player.setSprinting(false);
				com.jaymospowers.client.CrawlTaps.goProne(player, !keepProne);
				if (back) {
					com.jaymospowers.client.CrawlTaps.turnOver(player, true);
				}
				if (keepProne) {
					com.jaymospowers.client.StanceScroll.holdProne();
				}
				keepProne = false;
			} else {
				endSlide(player);
			}
			return;
		}
		player.setDeltaMovement(slideDir.x * slideSpeed, player.getDeltaMovement().y, slideDir.z * slideSpeed);
		if (ticks % 2 == 0) {
			player.level().addParticle(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 0.0, 0.01, 0.0);
		}
	}

	/** Whether ground or water lies within {@link Slide#SLOPE_DROP} blocks under the sliding body (a slope's next step rather than a drop). */
	private static boolean slideNear(LocalPlayer player) {
		AABB below = player.getBoundingBox().expandTowards(0.0, -Slide.SLOPE_DROP, 0.0);
		return !player.level().noCollision(player, below) || player.level().containsAnyLiquid(below);
	}

	/**
	 * (0.18.85) From {@code StanceScroll}: Sneak + the wheel mid-slide. Down: the slide ends in prone, held there; up: it
	 * doesn't. True if a slide took the wheel.
	 */
	public static boolean slideScroll(double amount) {
		if (kind != Freerun.SLIDE) {
			return false;
		}
		keepProne = amount < 0.0;
		return true;
	}

	private static void endSlide(LocalPlayer player) {
		end(player);
		cooldown = Slide.COOLDOWN;
		// (Sneak broke the sprint: with the sprint key still down, the run goes on)
		if (com.jaymospowers.client.Running.held(Minecraft.getInstance()) && player.input.keyPresses.forward()) {
			player.setSprinting(true);
		}
	}

	// ---- vertical wall run ----------------------------------------------------------------------------------------------

	/** A sprinting jump at a wall: up it, 2.5 blocks (Wall Runner 1: 3, rank 2: 4), then the ledge, a cling or a drop. */
	private static boolean tryUpRun(LocalPlayer player) {
		Direction face = Direction.fromYRot(player.getYRot());
		if (Math.abs(Mth.wrapDegrees(player.getYRot() - face.toYRot())) > Freerun.UP_FACING_DEGREES || (upRan & 1 << face.get3DDataValue()) != 0
			|| !FreerunWalls.runnableNear(player.level(), player, face)) {
			return false;
		}
		if (!com.jaymospowers.core.TreeLocks.check(player, com.jaymospowers.core.TreeLocks.UP_RUN)) {
			upRan |= 1 << face.get3DDataValue();
			return false;
		}
		int rank = Mth.clamp(Freerun.perk(player, Freerun.Perk.WALL_RUNNER), 0, Freerun.UP_HEIGHT.length - 1);
		upMax = (int)Math.round(Freerun.UP_HEIGHT[rank] / ((Freerun.UP_START + Freerun.UP_END) * 0.5));
		upRan |= 1 << face.get3DDataValue();
		upSliding = false;
		player.setDeltaMovement(face.getStepX() * 0.25, Freerun.UP_START, face.getStepZ() * 0.25);
		player.resetFallDistance();
		start(player, Freerun.UP_RUN, face, BlockPos.ZERO);
		return true;
	}

	private static void tickUp(LocalPlayer player, Input input, boolean jumpPressed) {
		Direction face = wall;
		ticks++;
		if (face == null || !confirm(player.getAttached(Freerun.MOVE) != null) || input.shift() || player.onGround() && ticks > 2) {
			finishUp(player, face, input);
			return;
		}
		if (jumpPressed && ticks > 1) {
			eject(player, face);
			return;
		}
		// (0.15.67) let go of forward and you slide back down the wall
		if (!upSliding && ticks > 2 && !input.forward()) {
			upSliding = true;
		}
		if (upSliding ? ticks > upMax + Freerun.UP_SLIDE_TICKS : ticks > upMax) {
			finishUp(player, face, input);
			return;
		}
		if (ticks >= 2 && !upSliding) {
			// the top of the wall is a ledge: the grab and mantle take over
			Ledge.Spot spot = Ledge.find(player);
			if (spot != null) {
				end(player);
				LedgeClient.catchFromClimb(player, spot);
				return;
			}
		}
		boolean touching = WebWallRun.wallAt(player.level(), player, face, 0.12);
		if (!touching && !FreerunWalls.wallNear(player.level(), player, face)) {
			if (!upSliding && FreerunWalls.free(player.level(), player, player.getBoundingBox().move(0.0, 0.6, 0.0))) {
				scramble(player, face);
			} else {
				letGo(player);
			}
			return;
		}
		double push = touching ? RUN_HUG : 0.25;
		if (upSliding) {
			player.setDeltaMovement(face.getStepX() * push, -Freerun.UP_SLIDE, face.getStepZ() * push);
			player.resetFallDistance();
			Vec3 at = player.position().add(face.getStepX() * 0.35, 1.2, face.getStepZ() * 0.35);
			player.level().addParticle(ParticleTypes.POOF, at.x, at.y, at.z, 0.0, 0.0, 0.0);
			return;
		}
		double vy = Mth.lerp((double)ticks / upMax, Freerun.UP_START, Freerun.UP_END);
		player.setDeltaMovement(face.getStepX() * push, vy, face.getStepZ() * push);
		player.resetFallDistance();
		if (ticks % 2 == 0) {
			Vec3 at = player.position().add(face.getStepX() * 0.35, 0.1, face.getStepZ() * 0.35);
			player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, 0.0, 0.02, 0.0);
		}
	}

	/** (0.15.67) Jump on the wall run (up or sliding): thrown backwards off the wall, out and up. */
	private static void eject(LocalPlayer player, Direction face) {
		end(player);
		cooldown = LET_GO_COOLDOWN;
		player.setDeltaMovement(-face.getStepX() * Freerun.EJECT_OUT, Freerun.EJECT_UP, -face.getStepZ() * Freerun.EJECT_OUT);
		player.resetFallDistance();
		Vec3 at = player.position().add(face.getStepX() * 0.4, 0.4, face.getStepZ() * 0.4);
		for (int i = 0; i < 6; i++) {
			player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, -face.getStepX() * 0.08, 0.03, -face.getStepZ() * 0.08);
		}
	}

	/** The run's height is spent: cling where you are (anyone since 0.17.76), or let go (drop) while sneaking. */
	private static void finishUp(LocalPlayer player, @Nullable Direction face, Input input) {
		if (face != null && !input.shift() && !player.onGround()
			&& Freerun.canMove(player, Freerun.CLING) && tryCling(player, face, false)) {
			return;
		}
		letGo(player);
	}

	// ---- wall hop (cling to cling) -------------------------------------------------------------------------------------

	/** Clinging, Jump while holding Back or a side: fly to the wall behind or beside you, within {@link Freerun#HOP_RANGE} blocks. */
	private static boolean tryHop(LocalPlayer player, Direction face, Input input) {
		Direction dir = input.backward() ? face.getOpposite() : input.left() ? face.getCounterClockWise() : face.getClockWise();
		double dist = -1.0;
		for (double d = 0.3; d <= Freerun.HOP_RANGE + 0.3; d += 0.2) {
			BlockPos pos = BlockPos.containing(player.getX() + dir.getStepX() * d, player.getY() + 1.0, player.getZ() + dir.getStepZ() * d);
			net.minecraft.world.level.block.state.BlockState state = player.level().getBlockState(pos);
			if (!state.getCollisionShape(player.level(), pos).isEmpty()) {
				dist = FreerunWalls.slippery(state) ? -1.0 : d;
				break;
			}
		}
		if (dist < 0.0) {
			return false;
		}
		double speed = Mth.clamp((dist - 0.3 + 0.05) / HOP_DRAG_SUM, 0.15, 0.7);
		player.setDeltaMovement(dir.getStepX() * speed, Freerun.HOP_UP, dir.getStepZ() * speed);
		start(player, Freerun.HOP, face, BlockPos.ZERO);
		hopFace = dir;
		hopLeft = Freerun.HOP_TICKS;
		return true;
	}

	private static void tickHop(LocalPlayer player) {
		ticks++;
		Direction dir = hopFace;
		if (dir == null || --hopLeft < 0 || player.onGround()) {
			kind = Freerun.NONE;
			wall = null;
			return;
		}
		// arrived: whatever is pressed, the hands take the wall
		if (ticks >= 3 && WebWallRun.wallAt(player.level(), player, dir, REACH) && Freerun.climbable(player.level(), player, dir, REACH)
			&& Freerun.canMove(player, Freerun.CLING)) {
			tryCling(player, dir, true);
		}
	}

	// ---- pole climb ---------------------------------------------------------------------------------------------------

	/** In the air, forward into a pole (a vertical run of fences, walls, chains, rods, bamboo): grab it. */
	private static boolean tryPole(LocalPlayer player, Input input) {
		if (player.onGround() || !input.forward() || input.shift() || player.getDeltaMovement().y < -Freerun.CLING_CATCH_FALL
			|| !Freerun.canMove(player, Freerun.POLE)) {
			return false;
		}
		Direction best = null;
		float bestAngle = 60.0F;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			float angle = Math.abs(Mth.wrapDegrees(player.getYRot() - d.toYRot()));
			if (angle < bestAngle && FreerunWalls.poleAt(player.level(), player, d, REACH)) {
				best = d;
				bestAngle = angle;
			}
		}
		if (best == null) {
			return false;
		}
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		start(player, Freerun.POLE, best, BlockPos.ZERO);
		return true;
	}

	private static void tickPole(LocalPlayer player, Input input, boolean jumpPressed) {
		Direction face = wall;
		ticks++;
		Integer move = player.getAttached(Freerun.MOVE);
		if (face == null || !confirm(move != null && WebParkour.kind(move) == Freerun.CLING) || player.onGround() && ticks > 3 || ticks > Freerun.POLE_MAX_TICKS) {
			letGo(player);
			return;
		}
		if (jumpPressed) {
			Vec3 away = keysDirection(player, input, false);
			if (away.lengthSqr() > 0.0) {
				// jump + a direction (not forward): leap off it
				player.setDeltaMovement(away.x * Freerun.POLE_LEAP_OUT, Freerun.POLE_LEAP_UP, away.z * Freerun.POLE_LEAP_OUT);
				end(player);
				cooldown = LET_GO_COOLDOWN;
				return;
			}
		}
		boolean up = input.forward() || input.jump();
		if (!FreerunWalls.poleAt(player.level(), player, face, REACH)) {
			if (up && player.level().noCollision(player, player.getBoundingBox().move(0.0, 0.6, 0.0))) {
				// the top of the pole: up and onto it
				scramble(player, face);
			} else {
				letGo(player);
			}
			return;
		}
		int rank = Mth.clamp(Freerun.perk(player, Freerun.Perk.CLIMBER), 0, Freerun.POLE_CLIMB.length - 1);
		double vy = input.shift() ? -Freerun.POLE_SLIDE : up ? Freerun.POLE_CLIMB[rank] : 0.0;
		player.setDeltaMovement(face.getStepX() * HUG, vy, face.getStepZ() * HUG);
		player.resetFallDistance();
		if (input.shift() && ticks % 3 == 0) {
			Vec3 at = player.position().add(face.getStepX() * 0.3, 0.9, face.getStepZ() * 0.3);
			player.level().addParticle(ParticleTypes.CLOUD, at.x, at.y, at.z, 0.0, 0.03, 0.0);
		}
	}

	// ---- edge catch -----------------------------------------------------------------------------------------------------

	/** (anyone since 0.17.76) Sneak + forward at an edge (pushing to walk off) for {@link Freerun#EDGE_HOLD_TICKS} ticks: hang from the edge, below it. */
	private static boolean tryEdge(LocalPlayer player, Input input) {
		if (!player.onGround() || !input.shift() || !input.forward() || input.backward()) {
			edgeTicks = 0;
			return false;
		}
		Direction walk = Direction.fromYRot(player.getYRot());
		AABB box = player.getBoundingBox();
		if (Math.abs(Mth.wrapDegrees(player.getYRot() - walk.toYRot())) > 35.0F
			|| !player.level().noCollision(player, box.move(walk.getStepX() * 0.1, -0.6, walk.getStepZ() * 0.1))) {
			edgeTicks = 0;
			return false;
		}
		if (++edgeTicks < Freerun.EDGE_HOLD_TICKS) {
			return false;
		}
		edgeTicks = 0;
		BlockPos support = BlockPos.containing(player.getX() - walk.getStepX() * 0.45, player.getY() - 0.05, player.getZ() - walk.getStepZ() * 0.45);
		Ledge.Spot spot = Ledge.edgeSpot(player, support, walk);
		if (spot == null || !Freerun.canMove(player)) {
			return false;
		}
		LedgeClient.catchEdge(player, spot);
		return true;
	}

	// ---- bar swing ----------------------------------------------------------------------------------------------------

	private static boolean tryBar(LocalPlayer player) {
		BlockPos pos = Freerun.barAbove(player.level(), player);
		if (pos == null) {
			return false;
		}
		bar = pos;
		caughtAt = player.position();
		hangAt = Freerun.hangSpot(pos, Freerun.barBottom(player.level(), pos));
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		start(player, Freerun.BAR, null, pos);
		return true;
	}

	private static void tickBar(LocalPlayer player, Input input, boolean jumpPressed) {
		ticks++;
		BlockPos at = bar;
		if (at == null || !confirm(player.getAttached(Freerun.HANG) != null) || Double.isNaN(Freerun.barBottom(player.level(), at)) || input.shift()
			|| ticks > Freerun.BAR_MAX_TICKS) {
			end(player);
			cooldown = LET_GO_COOLDOWN;
			return;
		}
		if (jumpPressed && ticks >= BAR_SETTLE_TICKS) {
			// swing off it, forward the way you look
			Vec3 dir = Vec3.directionFromRotation(0.0F, player.getYRot());
			kind = Freerun.NONE;
			bar = null;
			cooldown = LET_GO_COOLDOWN;
			player.setDeltaMovement(dir.scale(Freerun.RELEASE_FORWARD).add(0.0, Freerun.RELEASE_UP, 0.0));
			ClientPlayNetworking.send(new Freerun.Move(Freerun.RELEASE, -1, BlockPos.ZERO));
			return;
		}
		if (confirmed && ticks >= BAR_SETTLE_TICKS) {
			moveAlongBar(player, input);
		}
	}

	/**
	 * (ParCool track A) Andy's pick: "moving along chains and bars". Hanging from a bar, the movement keys (W/S, or A/D
	 * across) move you hand over hand along the run of bars, chains or fences ({@link Freerun#BAR_MOVE_SPEED}): the way
	 * the keys point most, else the other way they point, as far as the run goes on at the same height with room for
	 * the body under it. The server hears each new bar taken hold of ({@link Freerun#BAR_MOVE}).
	 */
	private static void moveAlongBar(LocalPlayer player, Input input) {
		Vec3 keys = keysDirection(player, input, true);
		if (keys == Vec3.ZERO) {
			return;
		}
		Direction alongX = keys.x > 0.0 ? Direction.EAST : Direction.WEST, alongZ = keys.z > 0.0 ? Direction.SOUTH : Direction.NORTH;
		boolean xFirst = Math.abs(keys.x) >= Math.abs(keys.z);
		double second = xFirst ? Math.abs(keys.z) : Math.abs(keys.x);
		if (!stepAlongBar(player, xFirst ? alongX : alongZ) && second > 0.3) {
			stepAlongBar(player, xFirst ? alongZ : alongX);
		}
	}

	/** (ParCool track A) One step of {@link #moveAlongBar} toward {@code way}, or false where the run doesn't go on. */
	private static boolean stepAlongBar(LocalPlayer player, Direction way) {
		BlockPos at = bar;
		if (at == null) {
			return false;
		}
		net.minecraft.world.level.Level level = player.level();
		double bottom = Freerun.barBottom(level, at);
		double speed = Freerun.BAR_MOVE_SPEED;
		// along the run, the hands drawn in to the middle of the bar across it (after turning a corner of the run)
		double x = way.getAxis() == Direction.Axis.X ? hangAt.x + way.getStepX() * speed : approach(hangAt.x, at.getX() + 0.5, speed);
		double z = way.getAxis() == Direction.Axis.Z ? hangAt.z + way.getStepZ() * speed : approach(hangAt.z, at.getZ() + 0.5, speed);
		Vec3 next = new Vec3(x, hangAt.y, z);
		// the leading hand must still be on the run, and the body must fit under it
		BlockPos ahead = BlockPos.containing(x + way.getStepX() * BAR_HAND_AHEAD, at.getY(), z + way.getStepZ() * BAR_HAND_AHEAD);
		BlockPos under = BlockPos.containing(x, at.getY(), z);
		for (BlockPos pos : new BlockPos[] {ahead, under}) {
			if (!pos.equals(at) && !(Math.abs(Freerun.barBottom(level, pos) - bottom) <= Freerun.BAR_RUN_SLACK)) {
				return false;
			}
		}
		AABB body = player.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(next).deflate(1.0E-7);
		if (!level.noCollision(player, body)) {
			return false;
		}
		hangAt = next;
		if (!under.equals(at)) {
			bar = under.immutable();
			ClientPlayNetworking.send(new Freerun.Move(Freerun.BAR_MOVE, -1, bar));
		}
		return true;
	}

	private static double approach(double from, double to, double step) {
		return from + Mth.clamp(to - from, -step, step);
	}

	/** In place of the player's travel while hanging from a bar: settle under it and stay there. */
	public static void travel(LocalPlayer player) {
		if (bar == null) {
			return;
		}
		float t = Math.min(1.0F, (ticks + 1.0F) / BAR_SETTLE_TICKS);
		float s = t * t * (3.0F - 2.0F * t);
		Vec3 target = caughtAt.lerp(hangAt, s);
		player.setDeltaMovement(Vec3.ZERO);
		player.move(MoverType.SELF, target.subtract(player.position()));
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
	}

	// ------------------------------------------------------------------------------------------------------------------

	/** Whether a held move goes on: once the server's copy has come it must stay; until then, for {@link #CONFIRM_TICKS}. */
	private static boolean confirm(boolean present) {
		confirmed |= present;
		return confirmed ? present : ticks <= CONFIRM_TICKS;
	}

	private static void start(LocalPlayer player, int move, @Nullable Direction face, BlockPos pos) {
		kind = move;
		wall = face;
		ticks = 0;
		confirmed = false;
		ClientPlayNetworking.send(new Freerun.Move(move, face == null ? -1 : face.get3DDataValue(), pos));
	}

	/** Ends a held move here and on the server. */
	private static void end(LocalPlayer player) {
		boolean held = active();
		if ((kind == Freerun.WALL_RUN || kind == Freerun.CLING) && wall != null) {
			lastWall = wall;
			offWallTick = player.tickCount;
		}
cornerLeft = 0;
		kind = Freerun.NONE;
		wall = null;
		bar = null;
		if (held && ClientPlayNetworking.canSend(Freerun.Move.TYPE)) {
			ClientPlayNetworking.send(new Freerun.Move(Freerun.NONE, -1, BlockPos.ZERO));
		}
	}

	private static void reset() {
		kind = Freerun.NONE;
		hangLeft = 0;
		hung = 0;
		switchLeft = 0;
		airSneak = 0;
		landed = false;
		grabbed = false;
		offWallTick = -100;
		wall = null;
		bar = null;
		kicked = 0;
		ran = 0;
		upRan = 0;
		gripped = 0;
		cornerLeft = 0;
		hopLeft = 0;
		sneakTicks = 0;
		edgeTicks = 0;
		cooldown = 0;
		airTicks = 0;
		jumpWasDown = false;
	}
}
