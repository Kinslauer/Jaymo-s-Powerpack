package com.jaymospowers.client.rig;

import com.jaymospowers.client.power.web.WebSwing;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigOcto;
import com.jaymospowers.rig.RigOctoCable;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core's cables on the wearer's own client ({@link RigOctoCable}): the swing from one cable, and the slingshot
 * from two. The swing is the web line's (client WebSwing, its own numbers): a true rope that does nothing slack and,
 * taut, keeps you on its sphere and takes away only the speed outward along it; while it's taut the swing keeps its
 * energy, fast through the bottom and stalling at the top. Jump reels in, Sneak pays out, forward on the downswing pumps.
 */
public final class RigOctoCableClient {
	/** Ticks the Rig key must be held, with Arm Anchor its active, before it's a swing rather than a zip. */
	static final int HOLD_TICKS = 6;
	/** The slingshot: how far either side of your look its claws aim (degrees), and how high they may look (degrees up or down). */
	static final float SLING_SPREAD = 40.0F, SLING_PITCH_MIN = -35.0F, SLING_PITCH_MAX = 20.0F;
	/** Ticks after the claws bite for Sneak to be held, or it fires at the least draw; the least draw; how far back a full draw hauls you (blocks a tick). */
	static final int SLING_BRACE_WAIT = 10;
	static final float SLING_MIN_DRAW = 0.12F;
	static final double SLING_HAUL = 0.03, SLING_LIFT = 0.25;

	/** Each upper arm's cable as this client has it: where it bit (null: none), and its length. */
	private static final @Nullable Vec3[] ANCHOR = new Vec3[2];
	private static final double[] ROPE = new double[2];
	/** The swing's energy per unit mass ({@code WebSwing.PENDULUM_DRAG}); NaN until measured. */
	private static double energy = Double.NaN;
	private static boolean wasTaut;
	/** The slingshot: braced (both claws in), ticks braced, ticks drawn. */
	private static boolean slinging;
	private static int braced, drawn;
	private static boolean swinging;

	private RigOctoCableClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(RigOctoCable.Refused.TYPE, (payload, context) -> {
			int arm = payload.arm();
			if (arm >= 0 && arm < 2) {
				ANCHOR[arm] = null;
			}
			if (ANCHOR[0] == null && ANCHOR[1] == null) {
				reset();
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(RigOctoCableClient::tick);
	}

	/** Whether a cable holds the local player (the arm walk stands aside meanwhile). */
	static boolean active() {
		return ANCHOR[0] != null || ANCHOR[1] != null;
	}

	/** The Rig key held past {@link #HOLD_TICKS} with Arm Anchor its active: the upper right claw bites where you look, and you swing while the key is down. */
	static void startSwing(LocalPlayer player) {
		if (!RigOcto.out(player) || RigOcto.busyUpper(player) || active()) {
			return;
		}
		Vec3 at = bite(player, player.getViewVector(1.0F), RigOctoCable.CABLE_RANGE);
		if (at == null) {
			player.sendOverlayMessage(RigOctoCable.nothing("cable_nothing"));
			return;
		}
		attach(player, 0, at);
		swinging = true;
	}

	/** The Arm Slingshot: both upper claws bite out to either side ahead; Sneak held draws, letting it go flings you. */
	static void sling(LocalPlayer player) {
		if (!RigOcto.out(player) || RigOcto.busyUpper(player) || active()) {
			return;
		}
		float pitch = Mth.clamp(player.getXRot(), SLING_PITCH_MIN, SLING_PITCH_MAX);
		Vec3 right = bite(player, Vec3.directionFromRotation(pitch, player.getYRot() + SLING_SPREAD), RigOctoCable.SLING_RANGE);
		Vec3 left = bite(player, Vec3.directionFromRotation(pitch, player.getYRot() - SLING_SPREAD), RigOctoCable.SLING_RANGE);
		if (right == null || left == null) {
			player.sendOverlayMessage(RigOctoCable.nothing("sling_nothing"));
			return;
		}
		attach(player, 0, right);
		attach(player, 1, left);
		slinging = true;
		braced = 0;
		drawn = 0;
	}

	/** Where a claw shot from the eyes along {@code way} bites within {@code range}, or null. */
	private static @Nullable Vec3 bite(LocalPlayer player, Vec3 way, double range) {
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(way.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
	}

	private static void attach(LocalPlayer player, int arm, Vec3 at) {
		ANCHOR[arm] = at;
		ROPE[arm] = Math.max(WebSwing.ROPE_MIN, at.distanceTo(body(player)));
		energy = Double.NaN;
		ClientPlayNetworking.send(new RigOctoCable.Cable(arm, true, at));
	}

	private static void letGo(int arm) {
		if (ANCHOR[arm] != null) {
			ANCHOR[arm] = null;
			ClientPlayNetworking.send(new RigOctoCable.Cable(arm, false, Vec3.ZERO));
		}
	}

	private static void letGoAll() {
		letGo(0);
		letGo(1);
		reset();
	}

	private static void reset() {
		ANCHOR[0] = ANCHOR[1] = null;
		slinging = false;
		swinging = false;
		energy = Double.NaN;
		wasTaut = false;
	}

	private static Vec3 body(LocalPlayer player) {
		return player.position().add(0.0, WebSwing.ROPE_HEIGHT, 0.0);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (!active()) {
			return;
		}
		if (player == null || !player.isAlive() || !RigOcto.out(player) || RigOcto.busyUpper(player) || player.isPassenger() || player.isInWater()
			|| player.isInLava()) {
			if (player == null) {
				reset();
			} else {
				letGoAll();
			}
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		Input input = player.input.keyPresses;
		if (slinging) {
			tickSling(player, input);
			return;
		}
		if (swinging && !RigClient.rigKey().isDown()) {
			// let go of the key: the claw lets go, and you fly on as you were going
			letGoAll();
			return;
		}
		swing(player, input);
	}

	/** One tick on the cable: the web line's rope and pendulum. */
	private static void swing(LocalPlayer player, Input input) {
		boolean air = !player.onGround();
		Vec3 v = player.getDeltaMovement();
		if (air && !player.isFallFlying()) {
			// vanilla's air drag undone, the swing's own gravity added
			v = new Vec3(v.x / WebSwing.VANILLA_AIR_DRAG, v.y / WebSwing.VANILLA_AIR_DRAG_Y, v.z / WebSwing.VANILLA_AIR_DRAG).add(0.0, -WebSwing.SWING_GRAVITY, 0.0);
		}
		Vec3 body = body(player);
		double gravity = player.getGravity() + WebSwing.SWING_GRAVITY;
		if (Double.isNaN(energy)) {
			energy = 0.5 * v.lengthSqr() + gravity * body.y;
		}
		double before = v.lengthSqr();
		Vec3 pull = Vec3.ZERO;
		boolean reeling = false;
		for (int arm = 0; arm < 2; arm++) {
			if (ANCHOR[arm] == null) {
				continue;
			}
			if (input.jump()) {
				ROPE[arm] = Math.max(WebSwing.ROPE_MIN, ROPE[arm] - WebSwing.REEL_IN);
				reeling = true;
			} else if (input.shift()) {
				ROPE[arm] = Math.min(RigOctoCable.CABLE_RANGE, ROPE[arm] + WebSwing.LET_OUT);
			}
			Vec3 to = ANCHOR[arm].subtract(body);
			if (to.lengthSqr() > 1.0E-8) {
				pull = pull.add(to.normalize());
			}
		}
		// forward on the downswing pumps the swing along its arc
		if (air && input.forward() && v.y < 0.0 && pull.lengthSqr() > 1.0E-6) {
			Vec3 in = pull.normalize();
			Vec3 tangent = v.subtract(in.scale(v.dot(in)));
			if (tangent.lengthSqr() > 1.0E-4) {
				v = v.add(tangent.normalize().scale(WebSwing.PUMP));
			}
		}
		energy += 0.5 * (v.lengthSqr() - before);
		// the rope: slack does nothing; taut puts you back on its sphere and takes away only the speed outward along it
		Vec3 onRope = body;
		boolean taut = false;
		for (int pass = 0; pass < WebSwing.ROPE_PASSES; pass++) {
			for (int arm = 0; arm < 2; arm++) {
				if (ANCHOR[arm] == null) {
					continue;
				}
				Vec3 from = onRope.subtract(ANCHOR[arm]);
				double distance = from.length();
				if (distance < 1.0E-4 || distance < ROPE[arm]) {
					continue;
				}
				taut = true;
				Vec3 out = from.scale(1.0 / distance);
				onRope = ANCHOR[arm].add(out.scale(ROPE[arm]));
				double outward = v.dot(out);
				if (outward > 0.0) {
					v = v.subtract(out.scale(outward));
				}
			}
		}
		Vec3 catchUp = onRope.subtract(body);
		if (catchUp.lengthSqr() > 1.0E-8) {
			if (catchUp.length() > WebSwing.ROPE_MAX_CATCH) {
				catchUp = catchUp.normalize().scale(WebSwing.ROPE_MAX_CATCH);
			}
			double y = player.getY();
			// moved, not set, so a wall in the way stops it
			player.move(MoverType.SELF, catchUp);
			if (reeling) {
				energy += gravity * (player.getY() - y);
			}
			body = body(player);
		}
		if (taut && !wasTaut) {
			energy = 0.5 * v.lengthSqr() + gravity * body.y;
		}
		wasTaut = taut;
		v = pendulum(v, body, gravity, air);
		double speed = v.length();
		if (speed > WebSwing.MAX_SPEED) {
			v = v.scale(WebSwing.MAX_SPEED / speed);
		}
		player.setDeltaMovement(v);
		player.resetFallDistance();
	}

	/** On a taut cable the speed along the arc is whatever the swing's energy leaves after its height. */
	private static Vec3 pendulum(Vec3 v, Vec3 body, double gravity, boolean air) {
		Vec3 radial = Vec3.ZERO;
		boolean taut = false;
		for (int arm = 0; arm < 2; arm++) {
			if (ANCHOR[arm] == null) {
				continue;
			}
			Vec3 to = ANCHOR[arm].subtract(body);
			double distance = to.length();
			if (distance > 1.0E-4 && distance >= ROPE[arm] - WebSwing.TAUT_SLACK) {
				taut = true;
				radial = radial.add(to.scale(1.0 / distance));
			}
		}
		if (!air || !taut || radial.lengthSqr() < 1.0E-6) {
			energy = 0.5 * v.lengthSqr() + gravity * body.y;
			return v;
		}
		radial = radial.normalize();
		Vec3 along = radial.scale(v.dot(radial));
		Vec3 tangent = v.subtract(along);
		double moving = Math.max(0.0, energy - gravity * body.y);
		energy = Math.min(gravity * body.y + moving * WebSwing.PENDULUM_DRAG, gravity * body.y + 0.5 * WebSwing.MAX_SPEED * WebSwing.MAX_SPEED);
		double speed = Math.sqrt(2.0 * Math.max(0.0, energy - gravity * body.y));
		if (tangent.lengthSqr() < 1.0E-6) {
			return v;
		}
		return along.add(tangent.normalize().scale(speed));
	}

	/** One tick braced in the slingshot: Sneak held draws you back on the cables; let go, and you're flung. */
	private static void tickSling(LocalPlayer player, Input input) {
		braced++;
		if (input.shift()) {
			drawn++;
			// hauled back against the cables a little as they draw taut, held there
			Vec3 middle = ANCHOR[0].add(ANCHOR[1]).scale(0.5);
			Vec3 back = player.position().subtract(middle).horizontal();
			back = back.lengthSqr() < 1.0E-4 ? Vec3.ZERO : back.normalize().scale(drawn < WebSwing.SLING_DRAW_TICKS ? SLING_HAUL : 0.0);
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(back.x, Math.min(v.y, 0.0), back.z);
			if (drawn % 6 == 1) {
				float k = draw();
				player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS,
					0.5F, 0.6F + 0.5F * k, false);
			}
			return;
		}
		if (drawn == 0 && braced < SLING_BRACE_WAIT) {
			// waiting for Sneak
			return;
		}
		fire(player, Math.max(SLING_MIN_DRAW, draw()));
	}

	private static float draw() {
		return Mth.clamp(drawn / (float)WebSwing.SLING_DRAW_TICKS, 0.0F, 1.0F);
	}

	/** The slingshot lets go: flung down your look (a touch up), harder the further it was drawn. */
	private static void fire(LocalPlayer player, float draw) {
		ClientPlayNetworking.send(new RigOctoCable.Sling(draw));
		letGoAll();
		double cap = Rig.charge(player) <= 0 && !player.isCreative() ? 0.5 : 1.0;
		double speed = Mth.lerp(draw, WebSwing.SLING_MIN_SPEED, WebSwing.SLING_MAX_SPEED) * cap;
		Vec3 look = player.getViewVector(1.0F);
		player.setDeltaMovement(look.scale(speed).add(0.0, SLING_LIFT * draw, 0.0));
		player.resetFallDistance();
	}
}
