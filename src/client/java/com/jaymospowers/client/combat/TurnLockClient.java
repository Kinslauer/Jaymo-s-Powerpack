package com.jaymospowers.client.combat;

import com.jaymospowers.combat.SetMotion;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * The hammer's slam holds your view's turn from its hop to its blow (Andy's Spirit of Fight pick m2, {@link SetMotion}):
 * the mouse still looks up and down, but your facing stays where the hop set it ({@code TurnLockMixin}).
 */
public final class TurnLockClient {
	/** The game time the hold lets go. */
	private static long until = Long.MIN_VALUE;
	/** The facing held as the mouse turned this frame ({@code TurnLockMixin}). */
	private static float heldYaw;

	private TurnLockClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(SetMotion.TurnLock.TYPE, (payload, context) -> {
			if (context.client().level != null) {
				until = context.client().level.getGameTime() + payload.ticks();
			}
		});
	}

	/** Whether {@code entity} is your own player with its turn held just now. */
	public static boolean held(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		return entity == minecraft.player && minecraft.level != null && minecraft.level.getGameTime() < until;
	}

	/** Before the mouse turns {@code entity}: its facing, kept. */
	public static void before(Entity entity) {
		if (held(entity)) {
			heldYaw = entity.getYRot();
		}
	}

	/** After: the facing put back where it was, the look up and down kept. */
	public static void after(Entity entity) {
		if (held(entity)) {
			float turned = entity.getYRot() - heldYaw;
			entity.setYRot(heldYaw);
			entity.yRotO -= turned;
		}
	}
}
