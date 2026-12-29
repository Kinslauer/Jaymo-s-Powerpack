package com.jaymoskingdoms.client;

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
 * author's leave). Jump double-tapped in the air starts or stops it. On the ground it's Powers' charge jump, let go in the
 * orange of its bar, that takes off ({@link #takeOff}). At no throttle you hover: WASD where you look, Jump climbs, Sneak
 * sinks. Sprint opens the throttle and you cruise where you look, faster and faster to sonic speed; let go and it eases off
 * back to a hover. With no key held you stay where you are, and talking to someone stops you in a hover too. Sneak while cruising holds the speed. The ground, or a wall too hard to break, drops you to a hover. The
 * server says whether you fly, and for how long ({@link GravitasPlayers}).
 */
public final class GravitasClient {
	private static boolean jumpWas, sneakWas;
	private static int lastTap = -100;
	/** The throttle this client flies by (0..1), whether Sneak holds it, and the ticks of take-off left. */
	private static float throttle;
	private static boolean locked;
	private static int lift;
	/** What was last sent, packed as {@link SolmeriFlight#STATE}. */
	private static int sent;
	private static final SolmeriSteering STEERING = new SolmeriSteering();

	private GravitasClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(GravitasClient::tick);
	}

	/** Whether a charge jump let go in the orange now would launch {@code player} into flight. Called by Powers (reflection). */
	public static boolean canTakeOff(Player player) {
		Valor.Data valor = Valor.of(player);
		return GravitasPlayers.mayTakeOff(player) && !GravitasPlayers.flying(player) && !(valor != null && ValorWings.canFly(valor))
			&& ClientPlayNetworking.canSend(SolmeriFlight.Takeoff.TYPE);
	}

	/**
	 * A charge jump let go in the orange: up hard, and the ground torn up (the server's part). False if {@code player} can't take
	 * off now, and it stays a leap. Called by Powers (reflection).
	 */
	public static boolean takeOff(Player player) {
		if (!canTakeOff(player)) {
			return false;
		}
		ClientPlayNetworking.send(new SolmeriFlight.Takeoff());
		WaterTakeOff.begin(player);
		lift = SolmeriFlight.TAKEOFF_TICKS;
		lastTap = -100;
		SolmeriView.kick(0.8F);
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
		if (jump && !jumpWas && minecraft.gui.screen() == null && !(valor != null && ValorWings.canFly(valor))) {
			if (!player.getAbilities().mayfly && !player.isPassenger() && player.tickCount - lastTap <= ValorClient.DOUBLE_TAP) {
				if ((flying || !player.onGround()) && ClientPlayNetworking.canSend(GravitasPlayers.Fly.TYPE)) {
					ClientPlayNetworking.send(new GravitasPlayers.Fly());
					if (!flying) {
						WaterTakeOff.begin(player);
					}
				}
				lastTap = -100;
			} else {
				lastTap = player.tickCount;
			}
		}
		jumpWas = jump;
		boolean rising = WaterTakeOff.rising(player);
		boolean sneakPressed = sneak && !sneakWas;
		sneakWas = sneak;
		if (lift > 0) {
			lift--;
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x, SolmeriFlight.TAKEOFF_LIFT, v.z);
			player.resetFallDistance();
		}
		if (!flying || player.isPassenger()) {
			stop();
			return;
		}
		player.resetFallDistance();
		if (DialogueCinematic.on() || StorySceneClient.running()) {
			// (talking to someone in the air: you stop and hover, whatever speed was held)
			throttle = 0.0F;
			locked = false;
			sneakPressed = false;
		}
		// the throttle: Sprint opens it, letting go eases it off; Sneak above a crawl holds it
		if (sneakPressed && throttle > SolmeriFlight.LOCK_FROM) {
			locked = !locked;
		}
		if (!locked) {
			boolean opening = minecraft.options.keySprint.isDown() && !player.horizontalCollision;
			float was = throttle;
			throttle = opening ? Math.min(SolmeriFlight.most(player), throttle + SolmeriFlight.THROTTLE_UP) : Math.max(0.0F, throttle - SolmeriFlight.THROTTLE_DOWN);
			if (was < SolmeriFlight.BOOM_AT && throttle >= SolmeriFlight.BOOM_AT) {
				player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SolmeriFlight.BOOM, SoundSource.PLAYERS, 1.0F, 1.0F, false);
				SolmeriView.kick(1.0F);
			}
		}
		// the ground, or a wall that didn't give: back to a hover
		if (throttle > 0.0F && (player.onGround() || player.horizontalCollision) && !SolmeriFlight.ghosts(player, throttle)) {
			throttle = 0.0F;
			locked = false;
		}
		SolmeriFlight.localThrottle = throttle;
		send();
		WorldLoop.keep("solmeri_wind", SolmeriFlight.WIND, SoundSource.PLAYERS,
			() -> throttle > SolmeriFlight.LOCK_FROM ? (throttle - SolmeriFlight.LOCK_FROM) * 1.25 : 0.0, () -> 1.1 + throttle * 0.7);
		if (throttle > 0.0F) {
			Vec3 v = STEERING.velocity(player.getLookAngle(), throttle * SolmeriFlight.top(player), throttle, player.tickCount);
			player.setDeltaMovement(lift > 0 ? new Vec3(v.x, SolmeriFlight.TAKEOFF_LIFT, v.z) : v);
			return;
		}
		if (lift > 0 || player.onGround() && !jump) {
			return;
		}
		// hovering (or taking off from the water: up out of it by themselves)
		Vec2 move = player.input.getMoveVector();
		float speed = GravitasPlayers.SPEED[Mth.clamp(Gravitas.steady(player), 0, GravitasPlayers.SPEED.length - 1)] * HeritagePaths.sails(player);
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 want = player.getLookAngle().scale(move.y).add(new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw)).scale(move.x));
		if (want.lengthSqr() > 1.0) {
			want = want.normalize();
		}
		want = want.scale(speed).add(0.0, jump || rising && !sneak ? GravitasPlayers.CLIMB : sneak ? -GravitasPlayers.CLIMB : 0.0, 0.0);
		Vec3 now = player.getDeltaMovement();
		player.setDeltaMovement(new Vec3(now.x, SolmeriFlight.unweighed(now.y, player.getGravity()), now.z).lerp(want, ValorClient.FLY_EASE));
	}

	/** Out of the air: the throttle shut, the lock off. */
	private static void stop() {
		throttle = 0.0F;
		locked = false;
		SolmeriFlight.localThrottle = 0.0F;
		if (sent != 0) {
			send();
		}
	}

	/** Tells the server the throttle and the lock when they change. */
	private static void send() {
		int packed = Mth.clamp(Math.round(throttle * 255.0F), 0, 255) | (locked ? SolmeriFlight.LOCKED : 0);
		if (packed != sent && ClientPlayNetworking.canSend(SolmeriFlight.Throttle.TYPE)) {
			ClientPlayNetworking.send(new SolmeriFlight.Throttle(packed));
			sent = packed;
		}
	}
}
