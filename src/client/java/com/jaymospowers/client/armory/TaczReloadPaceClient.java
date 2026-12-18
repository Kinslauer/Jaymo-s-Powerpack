package com.jaymospowers.client.armory;

import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.armory.TaczReloadPace;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;

/**
 * Your own hurried reload ({@link TaczReloadPace}), looked at once a tick: the pace written on the gun in hand while TaCZ
 * says you're reloading it, else 1. {@code TaczReloadAnimPaceMixin} runs the gun's animations at it.
 */
public final class TaczReloadPaceClient {
	private static float pace = 1.0F;
	private static @Nullable Method operator, synState, stateType, reloading;
	private static boolean looked, broken;

	private TaczReloadPaceClient() {
	}

	public static void register() {
		if (TaczGuns.LOADED) {
			ClientTickEvents.END_CLIENT_TICK.register(client -> pace = look(client.player));
		}
	}

	/** How many times as fast your gun's animations run now (1: as TaCZ has them). */
	public static float pace() {
		return pace;
	}

	private static float look(@Nullable LocalPlayer player) {
		if (player == null || broken) {
			return 1.0F;
		}
		float onGun = TaczReloadPace.pace(player.getMainHandItem());
		if (onGun == 1.0F) {
			return 1.0F;
		}
		try {
			if (!looked) {
				looked = true;
				Class<?> gunOperator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
				operator = gunOperator.getMethod("fromLivingEntity", net.minecraft.world.entity.LivingEntity.class);
				synState = gunOperator.getMethod("getSynReloadState");
				stateType = Class.forName("com.tacz.guns.api.entity.ReloadState").getMethod("getStateType");
				reloading = Class.forName("com.tacz.guns.api.entity.ReloadState$StateType").getMethod("isReloading");
			}
			if (operator == null || synState == null || stateType == null || reloading == null) {
				return 1.0F;
			}
			Object state = synState.invoke(operator.invoke(null, player));
			Object type = state == null ? null : stateType.invoke(state);
			return type != null && Boolean.TRUE.equals(reloading.invoke(type)) ? onGun : 1.0F;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			broken = true;
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't read your TaCZ reload: {}", e.toString());
			return 1.0F;
		}
	}
}
