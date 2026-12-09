package com.jaymoskingdoms.client.mythos;

import com.jaymoskingdoms.creatures.BronzeOwls;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * The owner's half of seeing through a bronze owl ({@link BronzeOwls.Sight}): the camera is the owl's eyes while the server
 * says so; the mouse turns its view (the ride mixins of {@code ThrallRideClient}, which ask {@link #turn}, {@link #yaw} and
 * {@link #pitch} here too); the body's keys are held still ({@code LockedInputMixin}); and each tick the movement keys go to
 * the server as the owl's ({@link BronzeOwls.Pilot}): forward flies where you look, jump climbs, sneak sinks. Attack sends it
 * diving at what you look at, use makes it screech (with the horn fitted), and drop (Q) comes home.
 */
public final class OwlSightClient {
	private static final int PATIENCE = 40;
	private static final double MOUSE = 0.15;
	private static int seeing = -1, missing, act;
	private static float yaw, pitch;
	private static boolean started;

	private OwlSightClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BronzeOwls.Sight.TYPE, (payload, context) -> context.client().execute(() -> {
			seeing = payload.entity();
			missing = 0;
			started = false;
			act = 0;
			if (seeing < 0) {
				home(context.client());
			}
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			seeing = -1;
			started = false;
		});
		ClientTickEvents.START_CLIENT_TICK.register(OwlSightClient::takeClicks);
		ClientTickEvents.END_CLIENT_TICK.register(OwlSightClient::tick);
	}

	/** Whether the player is looking out through their owl. */
	public static boolean seeing() {
		return seeing >= 0;
	}

	/** Whether the camera is on {@code e}, the owl being flown. */
	public static boolean looksThrough(Entity e) {
		return seeing >= 0 && e.getId() == seeing;
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}

	public static void turn(double dx, double dy) {
		yaw = Mth.wrapDegrees(yaw + (float)(dx * MOUSE));
		pitch = Mth.clamp((float)(pitch + dy * MOUSE), -90.0F, 90.0F);
	}

	private static void home(Minecraft mc) {
		if (mc.player != null && mc.getCameraEntity() != mc.player) {
			mc.setCameraEntity(mc.player);
		}
	}

	/** Before the game reads the mouse buttons: they are the owl's, not the body's. */
	private static void takeClicks(Minecraft mc) {
		if (seeing < 0 || mc.player == null) {
			return;
		}
		while (mc.options.keyAttack.consumeClick()) {
			act |= BronzeOwls.Pilot.STRIKE;
		}
		while (mc.options.keyUse.consumeClick()) {
			act |= BronzeOwls.Pilot.SCREECH;
		}
		while (mc.options.keyDrop.consumeClick()) {
			act |= BronzeOwls.Pilot.END;
		}
		mc.options.keyAttack.setDown(false);
		mc.options.keyUse.setDown(false);
	}

	private static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			seeing = -1;
			return;
		}
		if (seeing < 0) {
			return;
		}
		Entity e = mc.level.getEntity(seeing);
		if (e == null || !e.isAlive()) {
			if (++missing > PATIENCE) {
				seeing = -1;
				home(mc);
			}
			return;
		}
		missing = 0;
		if (!started) {
			started = true;
			yaw = mc.player.getYRot();
			pitch = mc.player.getXRot();
		}
		if (mc.getCameraEntity() != e) {
			mc.setCameraEntity(e);
		}
		int keys = 0;
		if (mc.gui.screen() == null) {
			keys |= mc.options.keyUp.isDown() ? BronzeOwls.Pilot.FORWARD : 0;
			keys |= mc.options.keyDown.isDown() ? BronzeOwls.Pilot.BACK : 0;
			keys |= mc.options.keyLeft.isDown() ? BronzeOwls.Pilot.LEFT : 0;
			keys |= mc.options.keyRight.isDown() ? BronzeOwls.Pilot.RIGHT : 0;
			keys |= mc.options.keyJump.isDown() ? BronzeOwls.Pilot.UP : 0;
			keys |= mc.options.keyShift.isDown() ? BronzeOwls.Pilot.DOWN : 0;
		}
		if (ClientPlayNetworking.canSend(BronzeOwls.Pilot.TYPE)) {
			ClientPlayNetworking.send(new BronzeOwls.Pilot(yaw, pitch, keys, act));
		}
		act = 0;
	}
}
