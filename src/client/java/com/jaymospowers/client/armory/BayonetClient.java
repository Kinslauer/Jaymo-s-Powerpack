package com.jaymospowers.client.armory;

import com.jaymospowers.armory.BayonetClash;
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
 * musket empty, the click no longer dry-fires ({@code TaczShootKeyMixin}): locked on in combat mode it throws Combo
 * Clash's string ({@link BayonetClash}, whose moves are played here as the gun's own first-person clips), and otherwise
 * it thrusts as the melee key does. Loaded, the click fires as ever. TaCZ is reached by reflection.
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
		ClientPlayNetworking.registerGlobalReceiver(BayonetClash.Stab.TYPE, (payload, context) -> play(context.player(), payload.state()));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (gap > 0) {
				gap--;
			}
		});
		ClientPreAttackCallback.EVENT.register(com.jaymospowers.client.compat.ComboClashClient.BEFORE_CLASH, (minecraft, player, clicks) -> {
			if (clicks <= 0 || !BayonetClash.empty(player.getMainHandItem()) || stringLocked()) {
				return false;
			}
			if (gap <= 0) {
				gap = CLICK_GAP;
				melee(player);
			}
			return true;
		});
	}

	/** Whether the empty musket's click is Combo Clash's string: a fight's lock held in combat mode. */
	public static boolean stringLocked() {
		return LockOnClient.locked() != null && !com.jaymospowers.client.compat.ComboClashClient.off();
	}

	/** Whether the click with what's in hand is the musket's own, not Combo Clash's (for {@code ComboClashClient#yieldsAttack}). */
	public static boolean ownsAttack(LocalPlayer player) {
		ItemStack held = player.getMainHandItem();
		return TaczFlintlocks.bayonetMetal(held) != null && (!BayonetClash.empty(held) || !stringLocked());
	}

	/** Whether TaCZ's shoot key should be left alone this tick: an empty bayonet musket in hand (its click stabs instead). */
	public static boolean holdsFire() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && BayonetClash.empty(player.getMainHandItem());
	}

	/** Whether Better Combat's swing on yourself should be left out: the musket's own first-person clip stands in for it. */
	public static boolean firstPersonClip(LocalPlayer player) {
		return TaczFlintlocks.bayonetMetal(player.getMainHandItem()) != null && Minecraft.getInstance().options.getCameraType().isFirstPerson();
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

	/** Plays the held gun's first-person melee state {@code state} (the string's moves; the server deals the blows). */
	private static void play(LocalPlayer player, String state) {
		look();
		if (player == null || getGunDisplay == null || stateMachine == null || trigger == null) {
			return;
		}
		try {
			Optional<?> display = (Optional<?>)getGunDisplay.invoke(null, player.getMainHandItem());
			if (display.isPresent()) {
				Object machine = stateMachine.invoke(display.get());
				if (machine != null) {
					trigger.invoke(machine, state);
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// (no clip: the blow still lands)
		}
	}
}
