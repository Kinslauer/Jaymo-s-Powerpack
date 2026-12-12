package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.combat.CombatMode;
import com.jaymoskitchen.pw.combat.CombatStance;
import com.jaymoskitchen.pw.combat.WeaponThrow;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * Client side of the mid-fight weapon throw ({@link WeaponThrow}), as Powers has it: holding Q in combat mode with a melee
 * weapon (not sneaking) winds the weapon back instead of dropping it, and letting go hurls it with a first-person arm
 * follow-through ({@code FirstPersonCombatStance}).
 */
public final class WeaponThrowClient {
	/** Ticks of holding Q to reach full throw wind-up. */
	static final int MAX_WINDUP = 12;
	/** Ticks the empty throwing arm stays out in follow-through after the throw. */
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
		ClientTickEvents.START_CLIENT_TICK.register(CombatModeClient.BEFORE_CLASH, WeaponThrowClient::tick);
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
			ItemTossClient.reset();
			return;
		}
		KeyMapping drop = minecraft.options.keyDrop;
		boolean eligible = !player.isSpectator()
			&& CombatStance.on(player)
			&& !player.isShiftKeyDown()
			&& !player.isUsingItem()
			&& !CombatMode.cantFight(player)
			&& WeaponThrow.throwable(player.getMainHandItem());
		if (!eligible) {
			winding = false;
			windupTicks = 0;
			// (Vanilla+) any other item: hold Q to throw it (ItemToss)
			ItemTossClient.tick(minecraft, player, drop);
			return;
		}
		ItemTossClient.reset();

		int slot = player.getInventory().getSelectedSlot();
		if (winding && slot != heldSlot) {
			// swapped slots mid-wind-up: let it go without throwing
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
				// a quick tap: pressed and let go within one tick
				release();
			}
		} else if (winding) {
			release();
		}
	}

	private static void release() {
		float charge = KMth.clamp(windupTicks / (float) MAX_WINDUP, 0.0F, 1.0F);
		winding = false;
		windupTicks = 0;
		heldSlot = -1;
		followTicks = FOLLOW_TICKS;
		prevFollowTicks = FOLLOW_TICKS;
		ClientPlayNetworking.send(new WeaponThrow.Throw(charge));
	}

	/** How far the throw is wound up (0..1), for the first-person weapon. */
	public static float windup(float partialTicks) {
		if (!winding && prevWindupTicks == 0) {
			return 0.0F;
		}
		return KMth.clamp(Mth.lerp(partialTicks, prevWindupTicks, windupTicks) / MAX_WINDUP, 0.0F, 1.0F);
	}

	/** What's left of the throw's follow-through (1 right after the throw, down to 0), for the first-person bare arm. */
	public static float followThrough(float partialTicks) {
		if (followTicks <= 0 && prevFollowTicks <= 0) {
			return 0.0F;
		}
		return KMth.clamp(Mth.lerp(partialTicks, prevFollowTicks, followTicks) / FOLLOW_TICKS, 0.0F, 1.0F);
	}
}
