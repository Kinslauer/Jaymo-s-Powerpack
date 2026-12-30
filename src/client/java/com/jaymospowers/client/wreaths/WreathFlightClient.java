package com.jaymospowers.client.wreaths;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.hud.HudBars;
import com.jaymospowers.client.power.smoke.SmokeFlightClient;
import com.jaymospowers.client.power.wind.WindPowerClient;
import com.jaymospowers.client.power.zfighter.ZFighterFlightClient;
import com.jaymospowers.client.rig.RigClient;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.xenoform.XenoformState;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.SigilWreaths;
import com.jaymospowers.wreaths.WreathFlight;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sigil wreath flight on the client:
 * <ul>
 * <li>Double-tap Jump in mid-air while wearing a working wreath to enter Hover (gear 0); double-tap again to stop.</li>
 * <li>Hover (gear 0): WASD moves horizontally, Jump rises, Sneak sinks (and lands cleanly on ground).</li>
 * <li>Press Sprint to enter Cruise (gear 1); hold Sprint and scroll to shift gears up or down (gears 1-3 in atmosphere,
 * gears 4-5 in deep space). Scrolling down from gear 1 returns to Hover; holding S brakes.</li>
 * <li>Crossing {@link WreathFlight#SONIC_SPEED} in atmosphere triggers Wind's sonic boom.</li>
 * <li>Diving into the ground at speed triggers a hero landing, or a crater at full speed.</li>
 * </ul>
 */
public final class WreathFlightClient {
	// ---- tuning ----
	/** Double-tap Jump window (ticks). */
	private static final int JUMP_TAP_TICKS = 7;
	/** Hover vertical speed, response, and gentle bob. */
	private static final double HOVER_VERTICAL = 0.38, HOVER_RESPONSE = 0.18, HOVER_BOB = 0.012;
	/** Cruise acceleration share per tick, brake decel, and exit threshold into hover. */
	private static final double CRUISE_ACCEL_SHARE = 0.08, CRUISE_BRAKE = 0.16, CRUISE_EXIT_SPEED = 0.35;
	/** Turning rate (degrees per tick), nimble at gear 1 and wider at top gears. */
	private static final double TURN_RATE_SLOW = 9.0, TURN_RATE_FAST = 1.8;
	/** Ticks before the server's absent state overrides our local flight. */
	private static final int SERVER_GRACE = 20;

	private static int gear = -1;
	private static Vec3 velocity = Vec3.ZERO;
	private static double speed;
	private static double recentImpactSpeed;
	/** Thrown aside ({@code WreathDuel}), on top of how you fly, and how much of it is left each tick. */
	private static Vec3 slip = Vec3.ZERO;
	private static final double SLIP_EASES = 0.82;
	private static boolean jumpWasDown;
	private static int sinceJump = Integer.MAX_VALUE;
	private static boolean sinkArmed;
	private static int sinceSent;
	private static boolean wasSonic;
	private static long lastBoomTick = -1000L;
	private static boolean toldSpaceOnly;
	private static long ticks;
	private static @Nullable LocalPlayer owner;

	private WreathFlightClient() {
	}

	/** Whether {@code player} is currently wreath-flying (local or remote). */
	public static boolean flying(Player player) {
		if (player == Minecraft.getInstance().player) {
			return gear >= 0;
		}
		return WreathFlight.flying(player);
	}

	/** Whether {@code player} is cruising fast on a wreath (local or remote, for {@code WindPose}). */
	public static boolean cruising(Player player) {
		if (player == Minecraft.getInstance().player) {
			return gear >= 1;
		}
		return WreathFlight.cruising(player);
	}

	/** Called from {@code ZFighterScrollMixin}: Sprint + scroll while wreath-flying shifts gears. */
	public static boolean scroll(double amount) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || gear < 0 || amount == 0.0 || mc.gui.screen() != null || !mc.options.keySprint.isDown()) {
			return false;
		}
		int max = WreathFlight.maxGear(player);
		int delta = amount > 0.0 ? 1 : -1;
		int next = gear + delta;
		if (next > max) {
			if (max < WreathFlight.SPACE_MAX_GEAR && !toldSpaceOnly) {
				toldSpaceOnly = true;
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.flight_space_only").withStyle(ChatFormatting.GRAY));
			}
			return true;
		}
		next = Mth.clamp(next, 0, max);
		if (next == gear) {
			return true;
		}
		setGear(player, next);
		player.level().playLocalSound(player, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.3F, 0.9F + 0.14F * next);
		return true;
	}

	/** Thrown aside by {@code way} while flying. */
	public static void slip(Vec3 way) {
		slip = gear < 0 ? Vec3.ZERO : way;
	}

	/** Every client tick, right before {@code FlightRolls.tick}. */
	public static void tick(Minecraft mc, LocalPlayer player) {
		ticks++;
		sinceSent++;
		if (sinceJump < Integer.MAX_VALUE) {
			sinceJump++;
		}
		boolean jumpDown = mc.options.keyJump.isDown();
		boolean jumpPressed = jumpDown && !jumpWasDown && mc.gui.screen() == null;
		jumpWasDown = jumpDown;

		if (player != owner) {
			owner = player;
			if (WreathFlight.flying(player)) {
				// seamless dimension crossing (e.g. into deep space): keep flying
				gear = Mth.clamp(WreathFlight.gear(player), 0, WreathFlight.maxGear(player));
				velocity = player.getDeltaMovement();
				speed = velocity.length();
				recentImpactSpeed = 0.0;
				wasSonic = false;
			} else {
				resetLocal();
			}
		}

		// yield to any other active flight (Wind, Z Fighter, Smoke, Xenoform, Rig, creative flight, elytra)
		if (otherFlightActive(player)) {
			if (gear >= 0) {
				stop(player, true);
			}
			sinceJump = Integer.MAX_VALUE;
			return;
		}

		if (jumpPressed) {
			if (gear >= 0) {
				if (sinceJump <= JUMP_TAP_TICKS) {
					stop(player, true);
					sinceJump = Integer.MAX_VALUE;
					return;
				}
				sinceJump = 0;
			} else if (!player.onGround() && WreathFlight.mayTakeOff(player)) {
				if (sinceJump <= JUMP_TAP_TICKS) {
					takeOff(player);
					sinceJump = Integer.MAX_VALUE;
				} else {
					sinceJump = 0;
				}
			} else {
				sinceJump = Integer.MAX_VALUE;
			}
		}

		if (gear < 0) {
			return;
		}

		if (!WreathFlight.eligible(player)) {
			stop(player, true);
			return;
		}
		if (!WreathFlight.flying(player) && sinceSent > SERVER_GRACE) {
			// server stopped flight (charge spent, etc.)
			resetLocal();
			return;
		}

		int max = WreathFlight.maxGear(player);
		if (gear > max) {
			setGear(player, max);
		}
		if (player.level().dimension() == SpaceFlight.DEEP_SPACE) {
			toldSpaceOnly = false;
		}

		// detect hard landing / crash while cruising
		if (gear >= 1 && (player.onGround() || player.verticalCollisionBelow) && recentImpactSpeed >= WreathFlight.LANDING_SPEED) {
			float impact = (float) recentImpactSpeed;
			Vec3 at = player.position();
			resetLocal();
			player.setDeltaMovement(Vec3.ZERO);
			ClientPlayNetworking.send(new WreathFlight.Impact(impact, at));
			return;
		}

		Input input = player.input.keyPresses;
		if (gear == 0) {
			hover(player, input);
		} else {
			cruise(player, input);
		}

		if (gear < 0) {
			return;
		}

		// track speed for hero landing / crater detection on impact
		double currentSpeed = velocity.length();
		if (gear >= 1 && (velocity.y < -0.35 || player.getLookAngle().y < -0.25)) {
			recentImpactSpeed = Math.max(currentSpeed, recentImpactSpeed * 0.85);
		} else {
			recentImpactSpeed *= 0.7;
		}

		// sonic boom on crossing upward past SONIC_SPEED in atmosphere
		boolean inSpace = player.level().dimension() == SpaceFlight.DEEP_SPACE;
		boolean sonic = !inSpace && gear >= WreathFlight.GROUND_MAX_GEAR && currentSpeed >= WreathFlight.SONIC_SPEED;
		if (sonic && !wasSonic && ticks - lastBoomTick >= 40L) {
			lastBoomTick = ticks;
			localBoom(player);
			ClientPlayNetworking.send(new WreathFlight.Boom());
		}
		wasSonic = sonic;

		player.setDeltaMovement(velocity.add(slip));
		slip = slip.lengthSqr() < 0.001 ? Vec3.ZERO : slip.scale(SLIP_EASES);
		trail(player, currentSpeed);
		hud(player, currentSpeed);
	}

	private static void takeOff(LocalPlayer player) {
		com.jaymospowers.core.WaterTakeOff.begin(player);
		owner = player;
		gear = 0;
		speed = 0.0;
		recentImpactSpeed = 0.0;
		sinkArmed = false;
		wasSonic = false;
		Vec3 dm = player.getDeltaMovement();
		velocity = new Vec3(dm.x * 0.4, Math.max(dm.y * 0.3, 0.2), dm.z * 0.4);
		send(0, false);
		player.level().playLocalSound(player, SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 0.45F, 1.25F);
	}

	private static void setGear(LocalPlayer player, int next) {
		int prev = gear;
		gear = next;
		if (next > 0 && prev == 0) {
			speed = Math.max(WreathFlight.GEAR_SPEEDS[1] * 0.65, velocity.length());
			velocity = player.getLookAngle().scale(speed);
			player.level().playLocalSound(player, SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 0.55F, 1.15F);
		} else if (next == 0) {
			wasSonic = false;
		}
		send(gear, gear > 0);
	}

	private static void stop(LocalPlayer player, boolean tell) {
		if (gear < 0) {
			return;
		}
		resetLocal();
		if (tell) {
			send(-1, false);
		}
	}

	private static void resetLocal() {
		gear = -1;
		speed = 0.0;
		recentImpactSpeed = 0.0;
		velocity = Vec3.ZERO;
		wasSonic = false;
		sinkArmed = false;
	}

	private static void send(int newGear, boolean isCruising) {
		sinceSent = 0;
		ClientPlayNetworking.send(new WreathFlight.Fly(newGear, isCruising));
	}

	private static void hover(LocalPlayer player, Input input) {
		if (!input.shift()) {
			sinkArmed = true;
		}
		Vec2 move = player.input.getMoveVector();
		float sin = Mth.sin(player.getYRot() * Mth.DEG_TO_RAD);
		float cos = Mth.cos(player.getYRot() * Mth.DEG_TO_RAD);
		double horizontal = WreathFlight.GEAR_SPEEDS[0];
		double wishX = (move.x * cos - move.y * sin) * horizontal;
		double wishZ = (move.y * cos + move.x * sin) * horizontal;
		double wishY = 0.0;
		if (input.jump()) {
			wishY += HOVER_VERTICAL;
		}
		boolean sinking = input.shift() && sinkArmed;
		if (sinking) {
			wishY -= HOVER_VERTICAL;
		}
		if (wishY == 0.0 && wishX * wishX + wishZ * wishZ < 1.0E-4) {
			wishY = Math.cos(ticks * 0.1) * HOVER_BOB;
		}
		velocity = velocity.add(new Vec3(wishX, wishY, wishZ).subtract(velocity).scale(HOVER_RESPONSE));
		if (input.sprint()) {
			setGear(player, 1);
		} else if (sinking && player.onGround()) {
			stop(player, true);
		}
	}

	private static void cruise(LocalPlayer player, Input input) {
		if (player.horizontalCollision) {
			// crashed into a wall at speed: drop back to hover
			setGear(player, 0);
			velocity = new Vec3(0.0, velocity.y * 0.25, 0.0);
			return;
		}
		double target = WreathFlight.GEAR_SPEEDS[Mth.clamp(gear, 1, WreathFlight.GEAR_SPEEDS.length - 1)];
		if (input.backward()) {
			speed = Math.max(0.0, speed - CRUISE_BRAKE * (gear >= 4 ? 3.0 : 1.0));
			if (speed < CRUISE_EXIT_SPEED) {
				setGear(player, 0);
				return;
			}
		} else {
			speed += (target - speed) * CRUISE_ACCEL_SHARE;
		}
		Vec3 heading = velocity.lengthSqr() < 1.0E-6 ? player.getLookAngle() : velocity.normalize();
		Vec3 look = player.getLookAngle();
		double angle = Math.acos(Mth.clamp(heading.dot(look), -1.0, 1.0));
		double share = Mth.clamp((double) (gear - 1) / (WreathFlight.SPACE_MAX_GEAR - 1), 0.0, 1.0);
		double rate = Mth.lerp(share, TURN_RATE_SLOW, TURN_RATE_FAST) * Mth.DEG_TO_RAD;
		velocity = rotateToward(heading, look, angle, rate).scale(speed);
	}

	private static Vec3 rotateToward(Vec3 from, Vec3 to, double angle, double by) {
		if (by >= angle) {
			return to;
		}
		double sin = Math.sin(angle);
		if (sin < 1.0E-4) {
			Vec3 axis = Math.abs(from.y) < 0.95 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
			Vec3 side = from.cross(axis).normalize();
			return from.scale(Math.cos(by)).add(side.scale(Math.sin(by))).normalize();
		}
		return from.scale(Math.sin(angle - by) / sin).add(to.scale(Math.sin(by) / sin)).normalize();
	}

	private static void localBoom(LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		player.level().addParticle(ParticleTypes.SONIC_BOOM, eye.x - look.x * 2.5, eye.y - look.y * 2.5, eye.z - look.z * 2.5, 0.0, 0.0, 0.0);
		Vec3 flash = eye.add(look.scale(6.0));
		player.level().addParticle(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), flash.x, flash.y, flash.z, 0.0, 0.0, 0.0);
		player.level().playLocalSound(player, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.8F, 0.7F);
		player.level().playLocalSound(player, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.45F, 0.55F);
	}

	private static void trail(LocalPlayer player, double currentSpeed) {
		if (gear < 1 || currentSpeed < 0.8) {
			return;
		}
		int every = LowEndMode.on() ? 5 : 2;
		if (ticks % every != 0L) {
			return;
		}
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == null) {
			return;
		}
		Vec3 dir = velocity.lengthSqr() > 1.0E-4 ? velocity.normalize() : player.getLookAngle();
		Vec3 behind = player.position().add(0.0, 0.8, 0.0).subtract(dir.scale(1.4));
		player.level().addParticle(MagicFx.wisp(wreath.color, gear >= 3 ? 1.1F : 0.75F), behind.x, behind.y, behind.z, 0.0, 0.0, 0.0);
	}

	private static void hud(LocalPlayer player, double currentSpeed) {
		SigilWreath wreath = SigilWreaths.working(player);
		int tint = tintFor(wreath);
		double top = WreathFlight.GEAR_SPEEDS[WreathFlight.maxGear(player)];
		float fill = gear == 0 ? 0.12F : (float) Mth.clamp(currentSpeed / top, 0.08, 1.0);
		Component label = Component.translatable("hud.jaymospowers.wreath_flight.gear." + gear);
		Component number = Component.literal(Math.round(currentSpeed * 20.0) + " b/s");
		HudBars.show("wreath_flight", HudBar.style(HudBar.GAUGE, tint, 0, false), fill, label, number);
	}

	private static int tintFor(@Nullable SigilWreath wreath) {
		if (wreath == null) {
			return HudBar.AQUA;
		}
		return switch (wreath) {
			case RESOLVE -> HudBar.GREEN;
			case HOPE -> HudBar.AQUA;
			case WRATH -> HudBar.RED;
			case DREAD -> HudBar.YELLOW;
			case AVARICE -> HudBar.GOLD;
			case MERCY, DEVOTION -> HudBar.PURPLE;
			case ECLIPSE -> HudBar.DARK_RED;
			case DAWN -> HudBar.GREY;
		};
	}

	private static boolean otherFlightActive(LocalPlayer player) {
		if (player.getAbilities().flying || player.isFallFlying()) {
			return true;
		}
		if (WindPowerClient.isActive(player) && WindPowerClient.INSTANCE.flight().state().flying()) {
			return true;
		}
		return ZFighterFlightClient.pose() > 0
			|| SmokeFlightClient.flying()
			|| XenoformState.flight(player) != XenoformState.FLY_NONE
			|| RigClient.flying(player);
	}
}
