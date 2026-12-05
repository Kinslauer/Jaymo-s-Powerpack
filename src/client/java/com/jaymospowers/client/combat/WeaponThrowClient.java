package com.jaymospowers.client.combat;

import com.jaymospowers.client.compat.ComboClashClient;
import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.WeaponThrow;
import com.jaymospowers.compat.ComboClashCompat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Client side of mid-fight weapon throwing ({@link WeaponThrow}): holding Q in combat mode with a melee weapon (while
 * not sneaking, so Shift+Q leaning stays untouched) winds the weapon back instead of dropping it, and releasing Q hurls
 * it with a first-person arm follow-through.
 */
public final class WeaponThrowClient {
	/** Ticks of holding Q to reach full throw wind-up. */
	static final int MAX_WINDUP = 12;
	/** Ticks the empty throwing arm stays extended in follow-through after release. */
	static final int FOLLOW_TICKS = 7;

	private static boolean winding;
	private static int windupTicks;
	private static int prevWindupTicks;
	private static int followTicks;
	private static int prevFollowTicks;
	private static int heldSlot = -1;

	private WeaponThrowClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(ComboClashClient.BEFORE_CLASH, WeaponThrowClient::tick);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> reset());
	}

	private static void reset() {
		winding = false;
		windupTicks = 0;
		prevWindupTicks = 0;
		followTicks = 0;
		prevFollowTicks = 0;
		heldSlot = -1;
	}

	private static void tick(Minecraft minecraft) {
		prevWindupTicks = windupTicks;
		prevFollowTicks = followTicks;
		if (followTicks > 0) {
			followTicks--;
		}
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.gui.screen() != null) {
			winding = false;
			windupTicks = 0;
			return;
		}
		KeyMapping drop = minecraft.options.keyDrop;
		boolean eligible = !player.isSpectator()
			&& CombatStance.on(player)
			&& !player.isShiftKeyDown()
			&& !player.isUsingItem()
			&& !ComboClashCompat.cantFight(player)
			&& WeaponThrow.throwable(player.getMainHandItem());

		if (!eligible) {
			winding = false;
			windupTicks = 0;
			return;
		}

		int slot = player.getInventory().getSelectedSlot();
		if (winding && slot != heldSlot) {
			// Swapped slots mid-windup: cancel cleanly without throwing
			winding = false;
			windupTicks = 0;
			return;
		}

		boolean clicked = false;
		while (drop.consumeClick()) {
			clicked = true;
		}
		boolean down = drop.isDown();

		if (down || clicked) {
			if (!winding) {
				winding = true;
				windupTicks = 0;
				heldSlot = slot;
			}
			if (windupTicks < MAX_WINDUP) {
				windupTicks++;
			}
			if (!down && clicked) {
				// Quick tap: pressed and released within the same tick
				release();
			}
		} else if (winding) {
			release();
		}
	}

	private static void release() {
		float charge = Mth.clamp(windupTicks / (float)MAX_WINDUP, 0.0F, 1.0F);
		winding = false;
		windupTicks = 0;
		heldSlot = -1;
		followTicks = FOLLOW_TICKS;
		prevFollowTicks = FOLLOW_TICKS;
		ClientPlayNetworking.send(new WeaponThrow.Throw(charge));
	}

	/** Current throw wind-up progress (0..1) for first-person weapon posing. */
	public static float windup(float partialTicks) {
		if (!winding && prevWindupTicks == 0) {
			return 0.0F;
		}
		return Mth.clamp(Mth.lerp(partialTicks, prevWindupTicks, windupTicks) / MAX_WINDUP, 0.0F, 1.0F);
	}

	/** Remaining throw follow-through (1 right after release down to 0) for first-person bare arm posing. */
	public static float followThrough(float partialTicks) {
		if (followTicks <= 0 && prevFollowTicks <= 0) {
			return 0.0F;
		}
		return Mth.clamp(Mth.lerp(partialTicks, prevFollowTicks, followTicks) / FOLLOW_TICKS, 0.0F, 1.0F);
	}
}
