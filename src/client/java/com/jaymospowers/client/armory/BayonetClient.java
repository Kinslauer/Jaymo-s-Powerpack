package com.jaymospowers.client.armory;

import com.jaymospowers.armory.TaczFlintlocks;
import com.jaymospowers.client.LockOnClient;
import java.lang.reflect.Method;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The bayonet musket on this side (Andy, 2026-12-09: "melee key thrust and left click stabs when empty", "adapt it to the
 * combat mode strings when empty and locked"). TaCZ's melee key thrusts with the blade as its own melee does. With the
 * musket empty, the click no longer dry-fires ({@code TaczShootKeyMixin}): it thrusts as the melee key does (the string
 * it threw locked on went with the old fight, 2026-12-25). Loaded, the click fires as ever. TaCZ is reached by reflection.
 */
public final class BayonetClient {
	/** Ticks between two click thrusts (TaCZ keeps its own melee cooldown as well). */
	static final int CLICK_GAP = 4;

	private static boolean looked;
	private static Method fromLocalPlayer, melee, getGunDisplay, stateMachine, trigger;
	private static int gap;

	private BayonetClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (gap > 0) {
				gap--;
			}
		});
		ClientPreAttackCallback.EVENT.register(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, (minecraft, player, clicks) -> {
			if (clicks <= 0 || !empty(player.getMainHandItem())) {
				return false;
			}
			if (gap <= 0) {
				gap = CLICK_GAP;
				melee(player);
			}
			return true;
		});
	}

	/** Whether TaCZ's shoot key should be left alone this tick: an empty bayonet musket in hand (its click stabs instead). */
	public static boolean holdsFire() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && empty(player.getMainHandItem());
	}

	/** Whether {@code stack} is a bayonet musket with nothing loaded. */
	static boolean empty(ItemStack stack) {
		return TaczFlintlocks.bayonetMetal(stack) != null && com.jaymospowers.armory.TaczGuns.ammo(stack) <= 0;
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Class<?> operator = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
			fromLocalPlayer = operator.getMethod("fromLocalPlayer", LocalPlayer.class);
			melee = operator.getMethod("melee");
			getGunDisplay = Class.forName("com.tacz.guns.api.TimelessAPI").getMethod("getGunDisplay", ItemStack.class);
			stateMachine = Class.forName("com.tacz.guns.client.resource.GunDisplayInstance").getMethod("getAnimationStateMachine");
			trigger = Class.forName("com.tacz.guns.api.client.animation.statemachine.AnimationStateMachine").getMethod("trigger", String.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			fromLocalPlayer = melee = getGunDisplay = stateMachine = trigger = null;
		}
	}

	/** TaCZ's own melee from the hand, as its melee key does (the thrust, with its sound and its blow on the server). */
	private static void melee(LocalPlayer player) {
		look();
		if (fromLocalPlayer == null || melee == null) {
			return;
		}
		try {
			melee.invoke(fromLocalPlayer.invoke(null, player));
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (TaCZ changed: the click just does nothing)
		}
	}

}
