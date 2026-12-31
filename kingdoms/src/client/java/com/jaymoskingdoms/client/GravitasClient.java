package com.jaymoskingdoms.client;

import com.jaymoskingdoms.OpalineFlight;
import com.jaymoskingdoms.Gravitas;
import com.jaymoskingdoms.GravitasPlayers;
import com.jaymoskingdoms.HeritagePaths;
import com.jaymoskingdoms.SolmeriFlight;
import com.jaymoskingdoms.Valor;
import com.jaymoskingdoms.ValorWings;
import com.jaymoskingdoms.WaterTakeOff;
import com.jaymoskingdoms.client.scenes.StorySceneClient;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Flying by {@link Gravitas}, on your own client, the way Viltrumite Flight flies ({@link SolmeriFlight}, ported with its
 * author's leave). Jump double-tapped in the air starts or stops it ({@link #DOUBLE_TAP}), from a run straight into a cruise
 * ({@link #running}); held in a fall it catches you ({@link #FALLING}). Off the ground Powers' {@code SuperJump} launches
 * you ({@link #launch}), and one tap of Jump on the way is enough. At no throttle you hover: WASD where you look, Jump climbs, Sneak
 * sinks. Sprint opens the throttle and you cruise where you look, faster and faster to sonic speed; let go and it eases off
 * back to a hover. With no key held you stay where you are, and talking to someone stops you in a hover too. Sneak while cruising holds the speed,
 * and in a fast dive makes it a hard landing ({@link SolmeriFlight#slam}). Sprint let go near the ground on the way down flares. The ground, or a wall too hard to break, drops you to a hover. The
 * server says whether you fly, and for how long ({@link GravitasPlayers}).
 */
public final class GravitasClient {
	private static boolean jumpWas, sneakWas;
	private static int lastTap = -100;
	/** The throttle this client flies by (0..1), and whether Sneak holds it. */
	private static float throttle;
	private static boolean locked;
	/** In the air from a launch, when Jump tapped once is enough to fly; and the tick it left the ground. */
	private static boolean launched;
	private static int launchedAt;
	/** What was last sent, packed as {@link SolmeriFlight#STATE}. */
	private static int sent;
	/** A launch is off the ground by now (ticks). */
	private static final int LAUNCH_LEAVES = 5;
	/** Two presses of Jump this close (ticks) are a double tap: slower than the game's own (Andy, 2026-12-29: "should be easier"). */
	private static final int DOUBLE_TAP = 11;
	/** Falling this far (blocks) and this fast (blocks a tick), Jump held this long (ticks) flies: more than any jump of their own comes down. */
	private static final double FALLING = 4.0, FALLING_AT = 0.5;
	private static final int CATCHES = 5;
	/** From a run the throttle opens this far at once and goes on to {@link #RUN_MOST} (Sprint takes it further), and for this long (ticks) they rise at least this much (blocks a tick), clear of the ground. */
	private static final float FROM_A_RUN = 0.3F, RUN_MOST = 0.5F;
	private static final int RUN_RISES = 12;
	private static final double RUN_RISE = 0.18;
	/** Jump held (ticks); it has asked for a flight and has to be let go before a fall is caught again. */
	private static int jumpHeld;
	private static boolean asked;
	/** Took off from a run: Forward keeps the throttle open as Sprint does, until it's let go. Since when (tick), and it waits for the server's word. */
	private static boolean running, runs;
	private static int ranAt = -100;
	/** Coming down onto their feet by themselves; coming down for a hard landing. */
	private static boolean flaring, hero;
	private static final SolmeriSteering STEERING = new SolmeriSteering();

	private GravitasClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(GravitasClient::tick);
	}

	/** Whether {@code player} can launch off the ground now, and fly from it. Called by Powers (reflection). */
	public static boolean canTakeOff(Player player) {
		Valor.Data valor = Valor.of(player);
		return GravitasPlayers.mayTakeOff(player) && !GravitasPlayers.flying(player) && !OpalineFlight.mature(player) && !(valor != null && ValorWings.canFly(valor))
			&& ClientPlayNetworking.canSend(SolmeriFlight.Takeoff.TYPE);
	}

	/**
	 * {@code player} launches, held {@code share} (0 to 1) of the way: Powers moves them, the ground is torn up (the server's part), and
	 * until they come down one tap of Jump flies. False if they can't now, and it stays a leap. Called by Powers (reflection).
	 */
	public static boolean launch(Player player, float share) {
		if (!canTakeOff(player)) {
			return false;
		}
		ClientPlayNetworking.send(new SolmeriFlight.Takeoff(share));
		launched = true;
		launchedAt = player.tickCount;
		lastTap = -100;
		SolmeriView.kick(0.3F + 0.5F * share);
		return true;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused() || Gravitas.of(player) == null) {
			return;
		}
		Valor.Data valor = Valor.of(player);
		boolean flying = GravitasPlayers.flying(player), jump = player.input.keyPresses.jump(), sneak = player.input.keyPresses.shift();
		if (lastTap > player.tickCount) {
			lastTap = -100;
		}
		int since = player.tickCount - launchedAt;
		if (launched && (since < 0 || flying || player.isPassenger() || since > LAUNCH_LEAVES && (player.onGround() || player.isInWater()))) {
			launched = false;
		}
		if (jump && !jumpWas && minecraft.gui.screen() == null && !OpalineFlight.mature(player) && !(valor != null && ValorWings.canFly(valor))) {
			if (!player.getAbilities().mayfly && !player.isPassenger() && (launched || player.tickCount - lastTap <= DOUBLE_TAP)) {
				if ((flying || !player.onGround()) && ClientPlayNetworking.canSend(GravitasPlayers.Fly.TYPE)) {
					fly(player, flying);
				}
				lastTap = -100;
			} else {
				lastTap = player.tickCount;
			}
		}
		jumpWas = jump;
		jumpHeld = jump ? jumpHeld + 1 : 0;
		asked &= jump;
		if (!flying && !asked && jumpHeld >= CATCHES && player.fallDistance >= FALLING && player.getDeltaMovement().y <= -FALLING_AT && !player.onGround()
			&& !player.isInWater() && !player.isPassenger() && !player.isFallFlying() && !player.getAbilities().mayfly && minecraft.gui.screen() == null
			&& !OpalineFlight.mature(player) && !(valor != null && ValorWings.canFly(valor)) && ClientPlayNetworking.canSend(GravitasPlayers.Fly.TYPE)) {
			fly(player, false);
		}
		boolean rising = WaterTakeOff.rising(player);
		boolean sneakPressed = sneak && !sneakWas;
		sneakWas = sneak;
		if (!flying || player.isPassenger()) {
			stop();
			return;
		}
		player.resetFallDistance();
		if (runs) {
			// (the server has them flying: on into the cruise)
			runs = false;
			running = true;
			ranAt = player.tickCount;
			throttle = Math.max(throttle, Math.min(SolmeriFlight.most(player), FROM_A_RUN));
		}
		running &= player.input.keyPresses.forward() && !sneak && !minecraft.options.keySprint.isDown();
		if (DialogueCinematic.on() || StorySceneClient.running()) {
			// (talking to someone in the air: you stop and hover, whatever speed was held)
			throttle = 0.0F;
			locked = false;
			running = flaring = hero = false;
			sneakPressed = false;
		}
		Vec3 look = player.getLookAngle();
		if (hero) {
			if (land(player, look, jump || sneakPressed)) {
				return;
			}
			sneakPressed = false;
		}
		boolean opens = minecraft.options.keySprint.isDown() || running;
		if (flare(player, look, opens || locked || jump || hero)) {
			return;
		}
		// the throttle: Sprint opens it, letting go eases it off; Sneak above a crawl holds it, and in a fast dive it's a hard landing
		if (sneakPressed && !hero && SolmeriFlight.diving(throttle, look) && SolmeriFlight.along(player, look, SolmeriFlight.DIVE_SEES) < SolmeriFlight.DIVE_SEES) {
			hero = true;
			locked = false;
		} else if (sneakPressed && throttle > SolmeriFlight.LOCK_FROM) {
			locked = !locked;
		}
		if (!locked && !hero) {
			boolean opening = opens && !player.horizontalCollision;
			float was = throttle, most = running ? Math.min(SolmeriFlight.most(player), Math.max(throttle, RUN_MOST)) : SolmeriFlight.most(player);
			throttle = opening ? Math.min(most, throttle + SolmeriFlight.THROTTLE_UP) : Math.max(0.0F, throttle - SolmeriFlight.THROTTLE_DOWN);
			if (was < SolmeriFlight.BOOM_AT && throttle >= SolmeriFlight.BOOM_AT) {
				player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SolmeriFlight.BOOM, SoundSource.PLAYERS, 1.0F, 1.0F, false);
				SolmeriView.kick(1.0F);
			}
		}
		// the ground, or a wall that didn't give: back to a hover
		if (throttle > 0.0F && (player.onGround() || player.horizontalCollision) && !SolmeriFlight.ghosts(player, throttle)) {
			throttle = 0.0F;
			locked = running = hero = false;
		}
		SolmeriFlight.localThrottle = throttle;
		SolmeriFlight.localHero = hero;
		send();
		WorldLoop.keep("solmeri_wind", SolmeriFlight.WIND, SoundSource.PLAYERS,
			() -> throttle > SolmeriFlight.LOCK_FROM ? (throttle - SolmeriFlight.LOCK_FROM) * 1.25 : 0.0, () -> 1.1 + throttle * 0.7);
		if (throttle > 0.0F) {
			Vec3 v = STEERING.velocity(look, throttle * SolmeriFlight.top(player), throttle, player.tickCount);
			since = player.tickCount - ranAt;
			player.setDeltaMovement(since >= 0 && since < RUN_RISES && v.y < RUN_RISE ? new Vec3(v.x, RUN_RISE, v.z) : v);
			return;
		}
		if (player.onGround() && !jump) {
			return;
		}
		// hovering (or taking off from the water: up out of it by themselves)
		Vec2 move = player.input.getMoveVector();
		float speed = GravitasPlayers.SPEED[Mth.clamp(Gravitas.steady(player), 0, GravitasPlayers.SPEED.length - 1)] * HeritagePaths.sails(player);
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 want = look.scale(move.y).add(new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw)).scale(move.x));
		if (want.lengthSqr() > 1.0) {
			want = want.normalize();
		}
		want = want.scale(speed).add(0.0, jump || rising && !sneak ? GravitasPlayers.CLIMB : sneak ? -SolmeriFlight.sink(SolmeriFlight.ground(player, SolmeriFlight.FLARE_FROM)) : 0.0, 0.0);
		Vec3 now = player.getDeltaMovement();
		player.setDeltaMovement(new Vec3(now.x, SolmeriFlight.unweighed(now.y, player.getGravity()), now.z).lerp(want, ValorClient.FLY_EASE));
	}

	/** On the way down to a hard landing: true once they're down. {@code out}, or looking away from the ground, and it's off. */
	private static boolean land(LocalPlayer player, Vec3 look, boolean out) {
		if (player.onGround()) {
			float speed = throttle * SolmeriFlight.top(player);
			hero = locked = running = false;
			if (ClientPlayNetworking.canSend(SolmeriFlight.Hero.TYPE)) {
				ClientPlayNetworking.send(new SolmeriFlight.Hero(speed));
			}
			throttle = 0.0F;
			SolmeriFlight.localThrottle = 0.0F;
			SolmeriFlight.localHero = false;
			send();
			player.setDeltaMovement(Vec3.ZERO);
			SolmeriView.kick(0.9F);
			return true;
		}
		hero = !out && !player.horizontalCollision && look.y <= -SolmeriFlight.DIVE_DOWN * 0.5;
		return false;
	}

	/** Coming down with Sprint let go ({@code held}: something still flies them): near the ground they slow by themselves, onto their feet. True while they do. */
	private static boolean flare(LocalPlayer player, Vec3 look, boolean held) {
		double left = held || player.onGround() ? SolmeriFlight.FLARE_FROM : SolmeriFlight.ground(player, SolmeriFlight.FLARE_FROM + 1.0);
		if (!flaring) {
			flaring = left < SolmeriFlight.FLARE_FROM && throttle > 0.0F && look.y <= -SolmeriFlight.FLARE_DOWN;
		} else if (left >= SolmeriFlight.FLARE_FROM || player.isInWater()) {
			flaring = false;
		}
		if (!flaring) {
			return false;
		}
		throttle = 0.0F;
		SolmeriFlight.localThrottle = 0.0F;
		SolmeriFlight.localHero = false;
		send();
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.6, -Math.min(SolmeriFlight.flare(left), Math.max(left, SolmeriFlight.FLARE_LEAST)), v.z * 0.6);
		return true;
	}

	/** Asks the server to fly, or to stop; {@code flying}: as they are now. */
	private static void fly(LocalPlayer player, boolean flying) {
		ClientPlayNetworking.send(new GravitasPlayers.Fly());
		asked = true;
		runs = false;
		if (!flying) {
			WaterTakeOff.begin(player);
			runs = player.isSprinting() && player.input.keyPresses.forward() && !player.isInWater();
		}
	}

	/** Out of the air: the throttle shut, the lock off. */
	private static void stop() {
		throttle = 0.0F;
		locked = running = flaring = hero = false;
		SolmeriFlight.localThrottle = 0.0F;
		SolmeriFlight.localHero = false;
		if (sent != 0) {
			send();
		}
	}

	/** Tells the server the throttle and the lock when they change. */
	private static void send() {
		int packed = Mth.clamp(Math.round(throttle * 255.0F), 0, 255) | (locked ? SolmeriFlight.LOCKED : 0) | (hero ? SolmeriFlight.HERO : 0);
		if (packed != sent && ClientPlayNetworking.canSend(SolmeriFlight.Throttle.TYPE)) {
			ClientPlayNetworking.send(new SolmeriFlight.Throttle(packed));
			sent = packed;
		}
	}
}
