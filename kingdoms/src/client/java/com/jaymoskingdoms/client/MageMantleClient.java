package com.jaymoskingdoms.client;

import com.jaymoskingdoms.MageMantle;
import com.jaymoskingdoms.WaterTakeOff;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.Spirits;
import com.jaymoskingdoms.spirits.ThessalyWings;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The hanging mantle's hover, on the client ({@link MageMantle} has the rules). A Mage wearing it double-taps Jump to rise into
 * a hover and double-taps again to come down; landing or the mana running out ({@link MageMantle.Fade}) ends it too. Aloft it
 * moves them the way Thessaly's wings do (WASD drifts, Jump rises, Sneak sinks, a gentle bob when still), held to
 * {@link MageMantle#HEIGHT} above the ground under them. A Mage whose wings are spread hovers on those, not this.
 */
public final class MageMantleClient {
	/** How fast velocity follows input, the bob when still, the sink when above the height, and the lift off the ground. */
	static final double RESPONSE = 0.16, BOB = 0.012, OVER_SINK = 0.08, LIFT = 0.42;

	private static boolean hovering, wasJump;
	private static long lastPress = Long.MIN_VALUE / 2;
	private static int ticks;
	private static Vec3 velocity = Vec3.ZERO;

	private MageMantleClient() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(MageMantleClient::tick);
		ClientPlayNetworking.registerGlobalReceiver(MageMantle.Fade.TYPE, (payload, context) -> hovering = false);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			hovering = false;
			wasJump = false;
		});
	}

	/** Whether the local player is held up by the mantle now. */
	public static boolean hovering() {
		return hovering;
	}

	/** Whether {@code player} wears the mantle as a Mage (so a double tap of Jump is the mantle's, not a second jump's). */
	static boolean takesJump(Player player) {
		return MageMantle.holds(player);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused()) {
			return;
		}
		ticks++;
		boolean jump = minecraft.options.keyJump.isDown() && minecraft.gui.screen() == null;
		boolean pressed = jump && !wasJump;
		wasJump = jump;
		if (!can(player) || hovering && WaterTakeOff.ends(player)) {
			stop(player);
			return;
		}
		if (pressed) {
			if (ticks - lastPress <= MageMantle.DOUBLE_TAP) {
				lastPress = Long.MIN_VALUE / 2;
				if (hovering) {
					stop(player);
					return;
				}
				start(player);
			} else {
				lastPress = ticks;
			}
		}
		if (hovering && player.onGround() && velocity.y <= 0.0 && player.getDeltaMovement().y <= 0.0) {
			// settled back down onto something
			stop(player);
		}
		if (hovering) {
			fly(player);
		}
	}

	private static boolean can(LocalPlayer player) {
		SpiritState state = Spirits.state(player);
		return MageMantle.holds(player) && !(state != null && ThessalyWings.spread(state)) && !player.getAbilities().flying && !player.isFallFlying()
			&& !player.isPassenger() && !player.isInLava() && ClientPlayNetworking.canSend(MageMantle.Aloft.TYPE);
	}

	private static void start(LocalPlayer player) {
		hovering = true;
		Vec3 v = player.getDeltaMovement();
		WaterTakeOff.begin(player);
		velocity = player.onGround() || player.isInWater() ? new Vec3(v.x, LIFT, v.z) : v;
		player.setDeltaMovement(velocity);
		ClientPlayNetworking.send(new MageMantle.Aloft(true));
	}

	private static void stop(LocalPlayer player) {
		if (!hovering) {
			return;
		}
		hovering = false;
		if (ClientPlayNetworking.canSend(MageMantle.Aloft.TYPE)) {
			ClientPlayNetworking.send(new MageMantle.Aloft(false));
		}
	}

	/** The hover: the wind's own controls, held to the mantle's height and speed. */
	private static void fly(LocalPlayer player) {
		Input input = player.input.keyPresses;
		Vec2 move = player.input.getMoveVector();
		float sin = Mth.sin(player.getYRot() * Mth.DEG_TO_RAD);
		float cos = Mth.cos(player.getYRot() * Mth.DEG_TO_RAD);
		double wishX = (move.x * cos - move.y * sin) * MageMantle.SPEED;
		double wishZ = (move.y * cos + move.x * sin) * MageMantle.SPEED;
		double wishY = 0.0;
		if (input.jump()) {
			wishY += MageMantle.RISE;
		}
		if (input.shift()) {
			wishY -= MageMantle.RISE;
		}
		if (wishY == 0.0 && wishX * wishX + wishZ * wishZ < 1.0E-4) {
			wishY = Math.cos(ticks * 0.1) * BOB;
		}
		if (player.isInWater() && !input.shift()) {
			// taking off from the water: up out of it
			wishY = MageMantle.RISE;
		}
		// no higher than the mantle holds above the ground (over a drop, it settles down to it)
		double above = above(player, MageMantle.HEIGHT + 2.0);
		if (above >= MageMantle.HEIGHT) {
			wishY = Math.min(wishY, above > MageMantle.HEIGHT + 0.5 ? -OVER_SINK : 0.0);
		}
		Vec3 wish = new Vec3(wishX, wishY, wishZ);
		velocity = velocity.add(wish.subtract(velocity).scale(RESPONSE));
		if (player.horizontalCollision) {
			velocity = new Vec3(velocity.x * 0.5, velocity.y, velocity.z * 0.5);
		}
		if (player.verticalCollision && velocity.y > 0.0) {
			velocity = new Vec3(velocity.x, 0.0, velocity.z);
		}
		player.setDeltaMovement(velocity);
		player.resetFallDistance();
	}

	/** Blocks from {@code player}'s feet down to the ground or water below, or {@code most} when there's none that near. */
	private static double above(Player player, double most) {
		Vec3 feet = player.position();
		HitResult hit = player.level().clip(new ClipContext(feet, feet.subtract(0.0, most, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
		return hit.getType() == HitResult.Type.MISS ? most : feet.y - hit.getLocation().y;
	}
}
