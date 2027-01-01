package com.jaymospowers.client.armory;

import com.jaymospowers.armory.FlintlockString;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.client.LockOnClient;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The four-pistol string on this side ({@link FlintlockString}, only in combat mode with a lock-on): when the next pistol
 * comes out, the lock moves onto the foe the server picked and the lock's camera turns you (should the lock be the social
 * one, the view eases there over {@link #AIM_TICKS} ticks instead), and while the
 * fire button is held (or was pressed while the pistol was still coming up) the pistol fires as soon as TaCZ lets it,
 * so holding the button empties all four. TaCZ's shoot key and its client gun operator are reached by reflection.
 */
public final class FlintlockStringClient {
	/** Ticks the view takes to settle on the foe. */
	static final int AIM_TICKS = 4;
	/** Ticks after the draw that a held or pressed button still fires the new pistol (the draw takes about five). */
	static final int FIRE_WINDOW_TICKS = 20;

	private static int target = -1;
	private static int aimLeft;
	private static int fireLeft;
	private static boolean wanted;

	private static boolean looked;
	private static KeyMapping shootKey;
	private static Method fromLocalPlayer;
	private static Method shoot;

	private FlintlockStringClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(FlintlockString.Drawn.TYPE, (payload, context) -> {
			target = payload.target();
			aimLeft = target >= 0 ? AIM_TICKS : 0;
			// (a pistol in each hand: each has its own button, TwinGunsClient)
			boolean brace = com.jaymospowers.armory.TwinGuns.brace(context.player());
			fireLeft = brace ? 0 : FIRE_WINDOW_TICKS;
			if (brace) {
				TwinGunsClient.drawn();
			}
			wanted = false;
		});
		ClientTickEvents.END_CLIENT_TICK.register(FlintlockStringClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			aimLeft = fireLeft = 0;
			return;
		}
		if (aimLeft > 0) {
			Entity foe = minecraft.level.getEntity(target);
			if (foe == null || !foe.isAlive()) {
				aimLeft = 0;
			} else if (foe instanceof LivingEntity living && !LockOnClient.soft()) {
				// the string only runs locked on: the lock moves to the next foe and its own camera does the turning
				LockOnClient.lockOnto(living);
				aimLeft = 0;
			} else {
				ease(player, foe, 1.0F / aimLeft);
				aimLeft--;
			}
		}
		if (fireLeft > 0) {
			fireLeft--;
			if (minecraft.gui.screen() != null || !FlintlockString.isPistol(player.getMainHandItem()) || TaczGuns.ammo(player.getMainHandItem()) <= 0) {
				return;
			}
			KeyMapping key = shootKey();
			wanted |= key != null ? key.isDown() : minecraft.options.keyAttack.isDown();
			if (wanted && shoot(player)) {
				fireLeft = 0;
				wanted = false;
			}
		}
	}

	/** Turns the view {@code f} of the way onto {@code foe}'s chest. */
	private static void ease(LocalPlayer player, Entity foe, float f) {
		Vec3 eye = player.getEyePosition();
		Vec3 aim = foe.position().add(0.0, foe.getBbHeight() * 0.65, 0.0);
		Vec3 to = aim.subtract(eye);
		double flat = Math.sqrt(to.x * to.x + to.z * to.z);
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)(-(Mth.atan2(to.y, flat) * Mth.RAD_TO_DEG));
		float y = player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()) * f;
		float x = Mth.clamp(player.getXRot() + (pitch - player.getXRot()) * f, -90.0F, 90.0F);
		player.setYRot(y);
		player.setXRot(x);
		player.setYHeadRot(y);
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Field field = Class.forName("com.tacz.guns.client.input.ShootKey").getField("SHOOT_KEY");
			shootKey = (KeyMapping)field.get(null);
			Class<?> operator = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
			fromLocalPlayer = operator.getMethod("fromLocalPlayer", LocalPlayer.class);
			shoot = operator.getMethod("shoot");
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			shootKey = null;
			fromLocalPlayer = shoot = null;
		}
	}

	private static KeyMapping shootKey() {
		look();
		return shootKey;
	}

	/** TaCZ's own shot from the hand (as its shoot key does); true once it went off. */
	private static boolean shoot(LocalPlayer player) {
		look();
		if (fromLocalPlayer == null || shoot == null) {
			return false;
		}
		try {
			Object result = shoot.invoke(fromLocalPlayer.invoke(null, player));
			return result != null && "SUCCESS".equals(String.valueOf(result));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}
}
