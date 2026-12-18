package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.combat.GuardKey;
import com.jaymoskitchen.pw.combat.GuardStances;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * The guard's stance on this side ({@link GuardStances}; Andy, 2026-12-01: "stances should be accessed with F and scroll
 * up for high, down for middle, so you can still scroll and target limbs"). With the guard key held and something in
 * hand that guards (or a power's own guard on the key: the Z Fighter's arms, the Darktide guard, Time Flow's counter, the
 * web shield; Andy, 2026-12-01: "they should too"), a notch up raises the guard a line (low, middle, high) and a notch down lowers it; the wheel is the
 * stance's then, not the hotbar's or the lock-on's. A quick flick of the view up or down with the key held steps it the
 * same way ({@link GuardFlick}). Without the key the wheel works as it always has. The stance shows
 * over the hotbar as it changes, and on the guard itself. The long and hanging guards past the low and high lines take a
 * second on that line first ({@link #FORM_AFTER_TICKS}).
 */
public final class GuardLineScroll {
	/** The wheel turned so far toward the next notch (a trackpad scrolls in small bits). */
	private static double wheel;
	/**
	 * Andy (2026-12-15): "there should be a buffer like the prone drop, so players arent always entering long and hanging
	 * guard". Ticks on the low line before a notch down takes the guard into the long guard, and on the high line before a
	 * notch up takes it into the hanging guard (as the knee holds a second before prone, {@code StanceScroll}); notches
	 * sooner are dropped, so a fast scroll stops on the line.
	 */
	static final int FORM_AFTER_TICKS = 20;
	/** The stance last stepped to here, and the game time it was stepped to ({@link Long#MIN_VALUE}: long enough ago). */
	private static int onStance = GuardStances.MID;
	private static long onSince = Long.MIN_VALUE;

	private GuardLineScroll() {
	}

	/** From {@code StanceScrollMixin}: the wheel turned. True if the guard's stance took it. */
	public static boolean scroll(double amount) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (amount == 0.0 || player == null || !able(minecraft, player)) {
			wheel = 0.0;
			return false;
		}
		wheel += amount;
		if (Math.abs(wheel) < 1.0) {
			return true;
		}
		int step = wheel > 0.0 ? 1 : -1;
		wheel = 0.0;
		step(player, step);
		return true;
	}

	/**
	 * Whether the guard key steps the guard's stance just now: held in combat mode, nothing open, and something in hand that
	 * guards (or a power's own guard on the key). The wheel ({@link #scroll}) and a flick of the view ({@link GuardFlick})
	 * both ask it.
	 */
	public static boolean able(Minecraft minecraft, LocalPlayer player) {
		return minecraft.gui.screen() == null && GuardKeyClient.down()
			&& (GuardKey.guards(player) || GuardKeyClient.powerOwns(player)) && ClientPlayNetworking.canSend(GuardStances.Step.TYPE);
	}

	/**
	 * Steps the guard's stance a line up ({@code step} 1) or down (-1), past the high and low lines into the hanging and long
	 * guards if the weapon holds them, and shows it: for a notch of the wheel, or a flick of the view with the guard key held
	 * (Andy, 2026-12-18: "the view flick up or down should swap your guard too while holding f").
	 */
	public static void step(LocalPlayer player, int step) {
		// (Hellish Quart picks) past the low line the long guard, past the high line the hanging guard, if the weapon holds them
		int from = GuardStances.form(player);
		int to = GuardStances.stepped(player, from, step);
		if (to == from) {
			// (Andy, 2026-12-18: "if you dont have access to hanging or long guard, then scrolling further in that direction
			// shouldnt refresh") nothing past this line for what's in hand: the notch is taken and nothing changes or shows
			return;
		}
		long now = player.level().getGameTime();
		if (from != onStance) {
			// (put there some other way, or before this session: it has had its time)
			onStance = from;
			onSince = Long.MIN_VALUE;
		}
		if ((to == GuardStances.LONG || to == GuardStances.HANGING) && onSince != Long.MIN_VALUE && now >= onSince
			&& now - onSince < FORM_AFTER_TICKS) {
			// (not on the low or high line long enough yet: the notch is dropped)
			to = from;
		}
		if (to != from) {
			onStance = to;
			onSince = now;
			// told the server, and set here at once so the guard and the swings follow without waiting for the sync
			ClientPlayNetworking.send(new GuardStances.Step(to));
			GuardStances.set(player, to);
			player.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.4F, to == GuardStances.HANGING ? 1.6F : to == GuardStances.HIGH ? 1.4F
				: to == GuardStances.LONG ? 0.65F : to == GuardStances.LOW ? 0.8F : 1.1F);
		}
		String name = switch (to) {
			case GuardStances.HANGING -> "hanging";
			case GuardStances.HIGH -> "high";
			case GuardStances.LONG -> "long";
			case GuardStances.LOW -> "low";
			default -> "middle";
		};
		Component shown = Component.translatable("message.jaymoskitchen.guard_stance." + name);
		player.sendOverlayMessage(shown);
	}
}
