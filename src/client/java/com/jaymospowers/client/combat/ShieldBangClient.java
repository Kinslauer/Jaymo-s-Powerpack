package com.jaymospowers.client.combat;

import com.jaymospowers.client.compat.ComboClashClient;
import com.jaymospowers.client.hud.HudBars;
import com.jaymospowers.combat.GuardKey;
import com.jaymospowers.combat.ShieldCraft;
import com.jaymospowers.combat.ShieldBang;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.TreeLocks;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/**
 * The shield's clicks on this side ({@link ShieldBang}): the attack key while a shield is raised. Vanilla eats attack
 * clicks while you block, so the key is read directly. A short click bashes (or bangs, with nobody in reach: the server
 * tells which); held past {@link ShieldBang#THROW_MIN} ticks a charge bar fills (so {@code HeldInput} keeps every other
 * swing off it), and letting go throws the shield.
 */
public final class ShieldBangClient {
	private static final String BAR = "shield_throw";

	private static boolean holding, pressed;
	private static int held, wait;

	private ShieldBangClient() {
	}

	public static void init() {
		ClientTickEvents.START_CLIENT_TICK.register(ComboClashClient.BEFORE_CLASH, ShieldBangClient::take);
		ClientTickEvents.END_CLIENT_TICK.register(ShieldBangClient::tick);
	}

	/** Take the queued press before vanilla discards attack clicks during item use. */
	private static void take(Minecraft minecraft) {
		pressed = false;
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.gui.screen() != null || !player.isAlive() || player.isSpectator()
			|| player.isShiftKeyDown() || minecraft.options.keyJump.isDown()) {
			return;
		}
		if (!ShieldBang.ready(player)) {
			// F and attack can arrive together. GuardKeyClient raises the shield before our end-tick check.
			if (!GuardKeyClient.down() || GuardKeyClient.powerOwns(player) || player.isUsingItem()) {
				return;
			}
			InteractionHand hand = GuardKey.guardHand(player);
			if (hand == null || !ShieldCraft.isShield(player.getItemInHand(hand))) {
				return;
			}
		}
		while (minecraft.options.keyAttack.consumeClick()) {
			pressed = true;
		}
	}

	private static void tick(Minecraft minecraft) {
		if (wait > 0) {
			wait--;
		}
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyAttack.isDown();
		if (player == null || minecraft.gui.screen() != null || !holdsAttack(minecraft)) {
			// the shield came down (or a screen opened): the hold is off
			if (holding) {
				holding = false;
				HudBars.clear(BAR);
			}
			return;
		}
		if (pressed && !holding) {
			// a fresh press only: a swing still held as the shield comes up charges no throw
			holding = wait <= 0;
			held = 0;
			if (down) {
				return;
			}
		}
		if (!holding) {
			return;
		}
		if (down) {
			held++;
			if (held >= ShieldBang.THROW_MIN && !TreeLocks.has(player, TreeLocks.SHIELD_THROW)) {
				holding = false;
				HudBars.clear(BAR);
				return;
			}
			if (held == ShieldBang.THROW_MIN) {
				ClientPlayNetworking.send(new ShieldBang.Throw(true));
			}
			if (held >= ShieldBang.THROW_MIN) {
				HudBars.show(BAR, HudBar.style(HudBar.HOLD, HudBar.GREY, 0, true), Math.min(1.0F, charge()), null, null);
			}
			return;
		}
		// let go
		holding = false;
		wait = ShieldBang.COOLDOWN;
		if (held < ShieldBang.THROW_MIN) {
			ClientPlayNetworking.send(ShieldBang.Click.INSTANCE);
		} else {
			ClientPlayNetworking.send(new ShieldBang.Throw(false));
			HudBars.clear(BAR);
		}
	}

	private static float charge() {
		return (held - ShieldBang.THROW_MIN) / (float) (ShieldBang.THROW_FULL - ShieldBang.THROW_MIN);
	}

	/** Whether the attack key is the raised shield's right now, not a swing's. */
	public static boolean holdsAttack(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		// sneak + attack is the shield's slam and jump + attack its rising uppercut, not a bash
		return player != null && !player.isShiftKeyDown() && !minecraft.options.keyJump.isDown() && ShieldBang.ready(player);
	}
}
