package com.jaymoskingdoms.client;

import com.jaymoskingdoms.GravitasPlayers;
import com.jaymoskingdoms.SolmeriFlight;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * How a Solmeri ({@code SolmeriFlight}) looks in flight: ported from baranhan's Viltrumite Flight (its HoverAnimator,
 * HoverIdleController, BankController and the flying parts of its model and renderer mixins, with its default settings; All
 * Rights Reserved, ported with the author's written leave, see licenses/viltrumite/PERMISSION.md).
 * <ul>
 * <li><b>Hovering</b>, the body drifts through its three idle loops ({@link SolmeriRig}), fading from one to the next every
 * loop or two; using a hand brings back the first. It leans a little into where you drift, and the arms and legs trail.</li>
 * <li><b>Cruising</b>, it eases into the flying loop and lies along where you look (as an elytra glider does), banking into
 * turns.</li>
 * <li><b>With the arms at something</b> (a charged punch drawn back, a boulder overhead, someone by the neck; Jaymo's Powers), a
 * cruising body comes up off its belly, so the arm goes back from the shoulder and not into the ground, and lies down again after.</li>
 * <li><b>Sonic</b> (from {@link SolmeriFlight#SONIC_AT}), both fists go out ahead; sinking slowly with Sneak in a hover, the
 * arms spread to slow the fall.</li>
 * </ul>
 * The renderer's extract step works out where each flier is in all this ({@link #extract}, once a frame); its setupRotations
 * tilts the whole body ({@link #rotate}) and the model's setupAnim poses the parts ({@link #pose}).
 */
public final class SolmeriPose {
	static final String[] IDLES = {"hover_idle", "hover_idle_2", "hover_idle_3"};
	static final String FLY = "fly";
	/** Seconds to fade between idle loops, and the quicker fade (with how long it's held) when a hand is used. */
	static final float FADE = 0.8F, HAND_FADE = 0.3F, HAND_HOLD = 3.0F;
	/** How far a hover leans into where you drift (degrees), and the throttle at which the cruise pose is all there is. */
	static final float HOVER_TILT = 11.5F, CRUISE_FULL = 0.35F;
	/** How far the body's turning point sits above the feet (blocks). */
	static final float PIVOT_Y = 1.05F;
	/** How much the arms and legs trail as you move. */
	static final float SWAY = 0.85F;
	/** Cruising with the arms at something: how far forward the body leans (degrees), how much of the look it follows, and how fast it comes up and goes down (a second). */
	static final float UP_LEAN = 30.0F, UP_LOOK = 0.45F, UP_IN = 7.0F, UP_OUT = 3.5F;
	/** Banking into turns: the most (degrees), how quick a turn counts, how much more it banks at sonic speed, and the seconds to
	 * lean in and to come back level. */
	static final float BANK_MAX = 100.0F, BANK_SENSE = 0.35F, BANK_BOOST = 0.3F, BANK_IN = 0.15F, BANK_OUT = 0.35F;

	static final RenderStateDataKey<Frame> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:solmeri_pose");
	private static final Map<Player, Flier> FLIERS = new WeakHashMap<>();
	private static final SolmeriRig.Bone[] BONES = new SolmeriRig.Bone[SolmeriRig.BONES];
	private static final SolmeriRig.Solver SOLVER = new SolmeriRig.Solver();

	static {
		for (int i = 0; i < BONES.length; i++) {
			BONES[i] = new SolmeriRig.Bone();
		}
	}

	private SolmeriPose() {
	}

	/** What the model and the renderer need of one flier this frame. */
	static final class Frame {
		final SolmeriRig.BonePose[] pose = SolmeriRig.newPose();
		/** How far into the flying pose (0 on the ground), how far into cruising, and the hover's share (1 - cruise). */
		float weight, cruise;
		/** The whole body's lean (degrees) and the bank about its own length. */
		float pitch, roll, axisRoll;
		/** The sonic fists, the slow-fall spread, the drift's sway (radians), and the turn's pull on the limbs. */
		float superman, descend, movePitch, moveRoll, curlPitch, curlRoll, armSway, bodyPitch, bodyRoll;
	}

	/** One flier's running state, from frame to frame. */
	private static final class Flier {
		final Frame frame = new Frame();
		final SolmeriRig.BonePose[] a = SolmeriRig.newPose(), b = SolmeriRig.newPose(), fly = SolmeriRig.newPose();
		final RandomSource random = RandomSource.create();
		float lastAge = -1.0F, clock, fade, dwell = -1.0F, fadeSeconds = FADE, handHold, throttle;
		int current, target = -1, pending = -1;
		boolean active, wasFlying;
		float pitch, roll, turnSpeed, lastYaw, hoverForward, hoverSideways;
		float movePitch, movePitchV, moveRoll, moveRollV;
		float superman, descend, upright;
		// the bank: the way you face last frame, and a spring toward how hard you're turning
		boolean bankHasPrev;
		double prevX, prevY, prevZ;
		float bank, bankV;
	}

	// ---- extract: once a frame for each player drawn ----------------------------------------------------------------

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		Frame frame = entity instanceof Player player ? step(player, partialTicks) : null;
		state.setData(KEY, frame != null && frame.weight > 0.0F ? frame : null);
	}

	/**
	 * Steps {@code player}'s flight pose to this frame and gives it (null when they aren't in it). Safe to call twice in a frame
	 * (the second does nothing new): the renderer calls it, and so does your own camera, which in first person draws no body.
	 */
	static @Nullable Frame step(Player player, float partialTicks) {
		boolean flying = GravitasPlayers.flying(player);
		Flier f = FLIERS.get(player);
		if (f == null) {
			if (!flying) {
				return null;
			}
			f = new Flier();
			FLIERS.put(player, f);
		}
		float age = player.tickCount + partialTicks;
		float dt;
		if (f.lastAge < 0.0F || age < f.lastAge || age > f.lastAge + 20.0F) {
			dt = 0.0F;
			f.bankHasPrev = false;
			f.bank = f.bankV = 0.0F;
			f.lastYaw = player.getViewYRot(partialTicks);
			f.turnSpeed = 0.0F;
		} else {
			dt = Math.min((age - f.lastAge) / 20.0F, 0.1F);
		}
		f.lastAge = age;
		Frame fr = f.frame;
		fr.weight = flying ? Math.min(1.0F, fr.weight + 2.0F * dt) : Math.max(0.0F, fr.weight - 2.0F * dt);
		if (fr.weight <= 0.0F && !flying) {
			FLIERS.remove(player);
			return null;
		}
		// the throttle, eased between its ticks (another player's comes to us a step at a time)
		float raw = player == Minecraft.getInstance().player ? SolmeriFlight.localThrottle : SolmeriFlight.throttle(player);
		f.throttle += (raw - f.throttle) * Math.min(1.0F, dt * 12.0F);
		if (!flying) {
			f.throttle = Math.max(0.0F, f.throttle - dt * 2.0F);
		}
		float throttle = f.throttle;
		float cruise = Mth.clamp(throttle / CRUISE_FULL, 0.0F, 1.0F);
		fr.cruise = cruise;
		drift(player, f, dt, partialTicks);
		if (fr.weight > 0.0F && (player.getSwingAnimation(partialTicks) > 0.0F || player.isUsingItem())) {
			goTo(f, 0, HAND_HOLD);
		}
		idles(f, dt, flying);
		bank(f, dt, player.getViewYRot(partialTicks), player.getViewXRot(partialTicks), throttle);
		// the whole body's lean: into the drift while hovering, along the look while cruising
		float yaw = player.getViewYRot(partialTicks);
		float yawDelta = Mth.wrapDegrees(yaw - f.lastYaw);
		f.lastYaw = yaw;
		float turn = dt > 0.0F ? yawDelta / dt : 0.0F;
		f.turnSpeed = Mth.lerp(Math.min(1.0F, 10.0F * dt), f.turnSpeed, turn);
		boolean busy = flying && com.jaymoskingdoms.PowersCompat.handsBusy(player);
		f.upright = busy ? Math.min(1.0F, f.upright + UP_IN * dt) : Math.max(0.0F, f.upright - UP_OUT * dt);
		float targetPitch = 0.0F, targetRoll = 0.0F;
		if (flying) {
			float hoverPitch = f.hoverForward * -HOVER_TILT, hoverRoll = f.hoverSideways * HOVER_TILT;
			float look = player.getViewXRot(partialTicks);
			float cruisePitch = Mth.lerp(smooth(f.upright), -look - 90.0F, -look * UP_LOOK - UP_LEAN);
			float cruiseRoll = Mth.clamp(f.turnSpeed * -0.3F, -120.0F, 120.0F);
			targetPitch = Mth.lerp(cruise, hoverPitch, cruisePitch);
			targetRoll = Mth.lerp(cruise, hoverRoll, cruiseRoll);
		}
		if (flying && !f.wasFlying) {
			f.pitch = f.roll = 0.0F;
		}
		f.wasFlying = flying;
		float ease = 1.0F - (float)Math.exp(-Mth.lerp(f.upright, 4.5F, 12.0F) * dt);
		f.pitch = Mth.lerp(ease, f.pitch, targetPitch);
		f.roll = Mth.lerp(ease, f.roll, targetRoll);
		// the bank the body leans by, cruising: the spring's, carried along the body's own length
		float newRoll = cruise > 0.0F ? f.roll + (f.bank - f.roll) * cruise : f.roll;
		fr.pitch = f.pitch;
		fr.axisRoll = newRoll * cruise;
		fr.roll = newRoll - fr.axisRoll;
		// the sonic fists and the slow-fall spread
		boolean hover = flying && throttle < 0.1F;
		boolean sinking = hover && player.isShiftKeyDown() && player.getY() - player.yo <= 0.0;
		f.descend = sinking ? Math.min(1.0F, f.descend + 3.0F * dt) : Math.max(0.0F, f.descend - 3.0F * dt);
		f.superman = throttle >= SolmeriFlight.SONIC_AT && !busy ? Math.min(1.0F, f.superman + 3.0F * dt) : Math.max(0.0F, f.superman - 3.0F * dt);
		fr.superman = f.superman;
		fr.descend = f.descend;
		// the limbs' trail: the drift's springs, the lean's drag and the turn's pull
		float hoverShare = 1.0F - cruise;
		float sway = SWAY * hoverShare;
		float deg = Mth.DEG_TO_RAD;
		fr.curlRoll = f.turnSpeed * -0.06F * deg * sway;
		fr.curlPitch = Math.abs(f.turnSpeed) * 0.035F * deg * sway;
		fr.movePitch = f.movePitch * sway;
		fr.moveRoll = f.moveRoll * sway;
		fr.bodyPitch = f.pitch * deg * sway;
		fr.bodyRoll = f.roll * deg * sway;
		fr.armSway = armSwayWeight(f);
		sample(f, cruise);
		return fr;
	}

	/** How you drift while hovering (forward and sideways against where you face, -1 to 1), and the limbs' springs on it. */
	private static void drift(Player player, Flier f, float dt, float partialTicks) {
		double dx = player.getX() - player.xo, dz = player.getZ() - player.zo;
		float yaw = player.getViewYRot(partialTicks) * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
		float forward = (float)Mth.clamp((dx * fx + dz * fz) / 0.5, -1.0, 1.0);
		float side = (float)Mth.clamp((dx * -fz + dz * fx) / 0.5, -1.0, 1.0);
		f.hoverForward = Mth.lerp(Math.min(1.0F, 10.0F * dt), f.hoverForward, forward);
		f.hoverSideways = Mth.lerp(Math.min(1.0F, 10.0F * dt), f.hoverSideways, side);
		float tension = 90.0F, damping = 10.0F;
		float pitchTo = forward * 15.0F * Mth.DEG_TO_RAD - f.movePitch;
		f.movePitchV += (tension * pitchTo - damping * f.movePitchV) * dt;
		f.movePitch += f.movePitchV * dt;
		float rollTo = side * 6.0F * Mth.DEG_TO_RAD - f.moveRoll;
		f.moveRollV += (tension * rollTo - damping * f.moveRollV) * dt;
		f.moveRoll += f.moveRollV * dt;
	}

	// ---- the idle loops ------------------------------------------------------------------------------------------------

	private static void idles(Flier f, float dt, boolean flying) {
		if (!flying) {
			f.active = false;
			return;
		}
		if (!f.active) {
			f.active = true;
			f.clock = 0.0F;
			f.current = 0;
			f.target = f.pending = -1;
			f.fade = 0.0F;
			f.dwell = -1.0F;
			f.fadeSeconds = FADE;
		}
		if (dt <= 0.0F) {
			return;
		}
		f.clock = (f.clock + dt) % 9600.0F;
		if (f.handHold > 0.0F) {
			f.handHold -= dt;
		}
		if (f.target < 0) {
			if (f.handHold > 0.0F) {
				f.dwell = -1.0F;
			} else {
				if (f.dwell < 0.0F) {
					f.dwell = dwell(f, f.current);
				}
				f.dwell -= dt;
				if (f.dwell <= 0.0F) {
					// on to another loop, always by way of the first
					int next = (f.current + 1 + f.random.nextInt(IDLES.length - 1)) % IDLES.length;
					if (f.current != 0 && next != 0) {
						f.target = 0;
						f.pending = next;
					} else {
						f.target = next;
					}
					f.fade = 0.0F;
					f.dwell = -1.0F;
					f.fadeSeconds = FADE;
				}
			}
		} else {
			f.fade += dt / f.fadeSeconds;
			if (f.fade >= 1.0F) {
				f.current = f.target;
				f.target = -1;
				f.fade = 0.0F;
				if (f.pending >= 0) {
					f.target = f.pending;
					f.pending = -1;
				} else {
					f.fadeSeconds = FADE;
					f.dwell = dwell(f, f.current);
				}
			}
		}
	}

	/** Back to loop {@code idle} quickly, and held there {@code hold} seconds (a hand used goes back to the first). */
	private static void goTo(Flier f, int idle, float hold) {
		f.handHold = Math.max(f.handHold, hold);
		if (f.target < 0) {
			if (f.current == idle) {
				return;
			}
			f.target = f.current != 0 && idle != 0 ? 0 : idle;
			f.pending = f.target == idle ? -1 : idle;
			f.fade = 0.0F;
			f.fadeSeconds = HAND_FADE;
		} else if (f.target == idle) {
			f.pending = -1;
			f.fadeSeconds = Math.min(f.fadeSeconds, HAND_FADE);
		} else if (f.current == idle) {
			int from = f.target;
			f.target = f.current;
			f.current = from;
			f.fade = 1.0F - f.fade;
			f.pending = -1;
			f.fadeSeconds = HAND_FADE;
		} else if (f.target == 0) {
			f.pending = idle;
			f.fadeSeconds = Math.min(f.fadeSeconds, HAND_FADE);
		} else {
			int from = f.target;
			f.target = f.current;
			f.current = from;
			f.fade = 1.0F - f.fade;
			f.pending = idle;
			f.fadeSeconds = HAND_FADE;
		}
	}

	private static float dwell(Flier f, int idle) {
		SolmeriRig.Animation a = SolmeriRig.get(IDLES[idle]);
		float length = a != null && a.length > 0.0F ? a.length : 6.4F;
		return length * (1 + f.random.nextInt(2));
	}

	/** The pose this frame, into the frame: the idle loops faded together, then toward the flying loop by {@code cruise}. */
	private static void sample(Flier f, float cruise) {
		SolmeriRig.BonePose[] out = f.frame.pose;
		SolmeriRig.Animation a = SolmeriRig.get(IDLES[f.current]);
		if (a == null) {
			f.frame.weight = 0.0F;
			return;
		}
		SolmeriRig.Animation fly = cruise > 0.0F ? SolmeriRig.get(FLY) : null;
		if (fly != null) {
			fly.sample(f.clock, f.fly);
		} else {
			cruise = 0.0F;
		}
		a.sample(f.clock, f.a);
		SolmeriRig.Animation b = f.target >= 0 ? SolmeriRig.get(IDLES[f.target]) : null;
		if (b != null) {
			b.sample(f.clock, f.b);
			float t = ease(f.fade);
			for (int i = 0; i < SolmeriRig.BONES; i++) {
				f.a[i].lerpTo(f.b[i], t);
			}
		}
		for (int i = 0; i < SolmeriRig.BONES; i++) {
			out[i].set(f.a[i]);
			if (cruise > 0.0F) {
				out[i].lerpTo(f.fly[i], cruise);
			}
		}
	}

	/** The arms trail the drift only in the first loop (the others hold them). */
	private static float armSwayWeight(Flier f) {
		float t = f.target >= 0 ? ease(f.fade) : 0.0F;
		float from = f.current == 0 ? 1.0F : 0.0F;
		float to = f.target < 0 ? from : f.target == 0 ? 1.0F : 0.0F;
		return from + (to - from) * t;
	}

	private static float ease(float t) {
		return t <= 0.0F ? 0.0F : t >= 1.0F ? 1.0F : (float)(0.5 - 0.5 * Math.cos(Math.PI * t));
	}

	/** The bank: how fast the way you face swings round, about your own up, eased by a spring. */
	private static void bank(Flier f, float dt, float yaw, float pitch, float throttle) {
		double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
		double sy = Math.sin(y), cy = Math.cos(y), sp = Math.sin(p), cp = Math.cos(p);
		double fx = -sy * cp, fy = -sp, fz = cy * cp;
		double ux = -sy * sp, uy = cp, uz = cy * sp;
		if (!f.bankHasPrev || dt <= 0.0F) {
			if (!f.bankHasPrev) {
				f.prevX = fx;
				f.prevY = fy;
				f.prevZ = fz;
				f.bankHasPrev = true;
			}
			return;
		}
		double cxv = f.prevY * fz - f.prevZ * fy, cyv = f.prevZ * fx - f.prevX * fz, czv = f.prevX * fy - f.prevY * fx;
		f.prevX = fx;
		f.prevY = fy;
		f.prevZ = fz;
		float turnRate = (float)Math.toDegrees((cxv * ux + cyv * uy + czv * uz) / dt);
		float sonic = Mth.clamp((throttle - 0.35F) / 0.65F, 0.0F, 1.0F);
		float input = turnRate * (1.0F + BANK_BOOST * sonic);
		float target = BANK_MAX * (float)Math.tanh(BANK_SENSE * input / BANK_MAX);
		boolean easing = target * f.bank >= 0.0F && Math.abs(target) < Math.abs(f.bank);
		float smooth = easing ? BANK_OUT : BANK_IN;
		float omega = 2.0F / smooth, x = omega * dt;
		float exp = 1.0F / (1.0F + x + 0.48F * x * x + 0.235F * x * x * x);
		float change = f.bank - target, temp = (f.bankV + omega * change) * dt;
		f.bankV = (f.bankV - omega * temp) * exp;
		f.bank = target + (change + temp) * exp;
	}

	// ---- the renderer's setupRotations ---------------------------------------------------------------------------------

	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		Frame fr = state.getData(KEY);
		if (fr == null) {
			return;
		}
		float pitch = fr.pitch * fr.weight, roll = fr.roll * fr.weight, axis = fr.axisRoll * fr.weight;
		if (Math.abs(pitch) < 0.1F && Math.abs(roll) < 0.1F && Math.abs(axis) < 0.1F) {
			return;
		}
		poseStack.translate(0.0F, PIVOT_Y, 0.0F);
		poseStack.rotateDegrees(Axis.ZP, roll);
		poseStack.rotateDegrees(Axis.XP, pitch);
		if (axis != 0.0F) {
			poseStack.rotateDegrees(Axis.YP, -axis);
		}
		poseStack.translate((roll + axis) * -0.002F, -PIVOT_Y, pitch * 0.002F);
	}

	// ---- the model's setupAnim ----------------------------------------------------------------------------------------

	public static void pose(PlayerModel model, AvatarRenderState state) {
		Frame fr = state.getData(KEY);
		if (fr == null || fr.weight <= 0.0F) {
			return;
		}
		float w = fr.weight, hover = 1.0F - fr.cruise;
		for (int i = 0; i < SolmeriRig.BONES; i++) {
			BONES[i].from(fr.pose[i]);
		}
		// the limbs trail the drift and the lean, and pull out on a turn
		if (hover > 0.0F) {
			float armPitch = (-0.8F * fr.bodyPitch + fr.movePitch + fr.curlPitch) * fr.armSway;
			float armRoll = (-0.5F * fr.bodyRoll - fr.moveRoll + fr.curlRoll) * fr.armSway;
			float legPitch = -0.4F * fr.bodyPitch + fr.movePitch + fr.curlPitch;
			float legRoll = -0.5F * fr.bodyRoll + fr.curlRoll - fr.moveRoll;
			BONES[SolmeriRig.RIGHT_ARM].xRot += armPitch;
			BONES[SolmeriRig.LEFT_ARM].xRot += armPitch;
			BONES[SolmeriRig.RIGHT_ARM].zRot += armRoll;
			BONES[SolmeriRig.LEFT_ARM].zRot += armRoll;
			BONES[SolmeriRig.RIGHT_LEG].xRot += legPitch;
			BONES[SolmeriRig.LEFT_LEG].xRot += legPitch;
			BONES[SolmeriRig.RIGHT_LEG].zRot += legRoll;
			BONES[SolmeriRig.LEFT_LEG].zRot += legRoll;
		}
		SOLVER.chains(BONES);
		model.head.yRot = Mth.wrapDegrees(model.head.yRot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
		solve(SolmeriRig.HEAD, model.head, w, Mth.wrapDegrees(state.yRot) * Mth.DEG_TO_RAD, state.xRot * Mth.DEG_TO_RAD * hover);
		solve(SolmeriRig.BODY, model.body, w, 0.0F, 0.0F);
		solve(SolmeriRig.RIGHT_ARM, model.rightArm, w, 0.0F, 0.0F);
		solve(SolmeriRig.LEFT_ARM, model.leftArm, w, 0.0F, 0.0F);
		solve(SolmeriRig.RIGHT_LEG, model.rightLeg, w, 0.0F, 0.0F);
		solve(SolmeriRig.LEFT_LEG, model.leftLeg, w, 0.0F, 0.0F);
		overlays(model, state, fr, w);
	}

	private static void solve(int bone, ModelPart part, float w, float extraYaw, float extraPitch) {
		SOLVER.part(bone, BONES[bone], extraYaw, extraPitch);
		float shift = bone == SolmeriRig.RIGHT_ARM || bone == SolmeriRig.LEFT_ARM ? part.getInitialPose().y() - 2.0F : 0.0F;
		SOLVER.blendInto(part, w, shift);
	}

	/** The slow-fall spread, the sonic fists, and a swing thrown in flight. */
	private static void overlays(PlayerModel model, AvatarRenderState state, Frame fr, float w) {
		if (fr.descend > 0.0F) {
			float d = smooth(fr.descend) * w;
			model.rightArm.zRot = Mth.lerp(d, model.rightArm.zRot, 0.4886922F);
			model.rightArm.xRot = Mth.lerp(d, model.rightArm.xRot, 0.08726646F);
			model.leftArm.zRot = Mth.lerp(d, model.leftArm.zRot, -0.4886922F);
			model.leftArm.xRot = Mth.lerp(d, model.leftArm.xRot, 0.08726646F);
		}
		if (fr.superman > 0.0F) {
			float s = smooth(fr.superman) * w;
			model.rightArm.xRot = Mth.lerp(s, model.rightArm.xRot, -Mth.PI);
			model.rightArm.zRot = Mth.lerp(s, model.rightArm.zRot, -0.15358898F);
			model.rightArm.yRot = Mth.lerp(s, model.rightArm.yRot, 0.0F);
			model.leftArm.xRot = Mth.lerp(s, model.leftArm.xRot, -Mth.PI);
			model.leftArm.zRot = Mth.lerp(s, model.leftArm.zRot, 0.15358898F);
			model.leftArm.yRot = Mth.lerp(s, model.leftArm.yRot, 0.0F);
		}
		float swing = state.swingAnimation;
		if (swing > 0.0F) {
			float intensity = Mth.sin(swing * Mth.PI) * w;
			float twist = Mth.sin(Mth.sqrt(swing) * Mth.TWO_PI) * w;
			if (state.mainArm == HumanoidArm.RIGHT) {
				model.rightArm.xRot -= intensity * 1.2F;
				model.rightArm.yRot += twist * 0.3F;
			} else {
				model.leftArm.xRot -= intensity * 1.2F;
				model.leftArm.yRot -= twist * 0.3F;
			}
			model.body.yRot += twist * 0.2F;
		}
	}

	private static float smooth(float t) {
		return t * t * (3.0F - 2.0F * t);
	}
}
