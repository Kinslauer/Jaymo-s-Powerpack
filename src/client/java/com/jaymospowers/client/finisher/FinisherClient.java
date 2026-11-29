package com.jaymospowers.client.finisher;

import com.jaymospowers.client.hud.ContextHints;
import com.jaymospowers.core.finisher.Finishers;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import com.jaymospowers.JaymosPowers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

/**
 * (0.17.7) The execution's hold is left-click's ({@link Finishers}; sneak too, till Andy, 2026-11-20: "Holding left click
 * should execute period"): while it's held with the crosshair on someone down,
 * the server is told who (once, and again when it changes or is let go: {@link Finishers.Execute}). The server times it
 * and decides whether they're down for it. Holding attack on an entity does nothing else in vanilla.
 * <p>
 * (0.17.97) Andy: "stop attacking while charging an execution". Better Combat swings again and again while attack is held,
 * and the click that started the hold was a blow of its own, so the charge took swings at the body it was meant to finish.
 * Now the hands are the hold's ({@link #holdsAttack}, from {@code HeldInputMixin} by way of {@link com.jaymospowers.client.HeldInput}): no click, held swing or digging
 * while the crosshair is on someone you could finish, nor while the finisher or execution plays.
 * <p>
 * (0.19.78) The server's count ({@link Finishers.Charge}) is drawn as {@link Finishers#HOLD_BARS} bars under the crosshair
 * ({@link #bars}); the hands stay the hold's till attack is let go after them ({@link #locked}).
 * <p>
 * Andy (2026-11-29): "Executions and stealth kills should have the same double click, so the function is consistent and
 * universal. No more progress bar for executions or kills". Two presses of attack within {@link #DOUBLE_CLICK_TICKS} on
 * the same one are the kill ({@link Finishers.Click}): on someone down the execution, sneaking behind one on their feet
 * who never saw you the stealth kill, only while the context prompt shows that line ({@link ContextHints#shows}), with
 * its red outline. Holding on someone down only questions them (a questioning perk's grey bars); the kill has no hold.
 * Sneak + a double click of use there is the stealth takedown ({@link #takedownUse}).
 */
public final class FinisherClient {
	/** Who attack was last said to be held on (entity id), or -1. */
	private static int sent = -1;
	/** (0.19.78) Two presses of attack this close (client ticks) are a double click. */
	static final int DOUBLE_CLICK_TICKS = 6;
	/** (0.19.78) The bars: each this wide and tall (gui pixels), this far apart. (0.19.79) Where they go is the BELOW zone's. */
	static final int BAR_WIDTH = 14, BAR_HEIGHT = 3, BAR_GAP = 3;
	/** (0.19.78) A count not renewed for this many ticks is over (let go, or it played). */
	static final int CHARGE_LINGER = 3;
	static final int BAR_BACK = 0x90000000, BAR_EMPTY = 0x60FFFFFF, BAR_FILLING = 0xFFB02020, BAR_FULL = 0xFFFF4040,
		BAR_CHOKE_FILLING = 0xFF8A8A8A, BAR_CHOKE_FULL = 0xFFE0E0E0;
	/** (0.19.78) The server's last count: whom, how far, a choke; when it came (client ticks). */
	private static int chargeTarget = -1, chargeHeld, chargeAt = Integer.MIN_VALUE / 2, ticks;
	private static boolean chargeChoke;
	/** (0.19.78) Attack's state last tick, when and on whom it was last pressed; whether the hands are the hold's till release. */
	private static boolean attackWasDown, locked;
	private static int pressedAt = Integer.MIN_VALUE / 2, pressedOn = -1;
	/**
	 * The takedown's double click ({@link #takedownUse}): use's state last tick (a press is use going down, not vanilla's
	 * repeat of a held use), the first press on whom and when, and whether the press held now was the second (its repeats
	 * are swallowed too).
	 */
	private static boolean useWasDown, takedownHeld;
	private static int firstUseOn = -1, firstUseAt;

	private FinisherClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(FinisherClient::tick);
		// (0.19.78) the hold's count, drawn as three bars (now only a questioning's)
		ClientPlayNetworking.registerGlobalReceiver(Finishers.Charge.TYPE, (payload, context) -> {
			chargeTarget = payload.target();
			chargeHeld = payload.held();
			chargeChoke = payload.choke();
			chargeAt = ticks;
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("finisher_bars"), FinisherClient::bars);
		// (0.18.97) a player held down for questioning, and the one asking: their screens
		QuestionScreen.register();
		PromptClient.register();
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyAttack.isDown();
		boolean pressed = down && !attackWasDown;
		boolean released = !down && attackWasDown;
		attackWasDown = down;
		useWasDown = minecraft.options.keyUse.isDown();
		if (!useWasDown) {
			takedownHeld = false;
		}
		if (released && player != null) {
			// (attack let go: the hold's over)
			ClientPlayNetworking.send(new Finishers.Execute(Finishers.LET_GO_ID));
			sent = -1;
		}
		locked = player != null && (charging() || locked && down);
		int target = -1;
		// (Andy, 2026-11-20: "Holding left click should execute period") attack held on someone down is the execution's,
		// sneaking or not; on one standing, only sneaking (Quiet Word, a hit streak's quick kill)
		boolean held = player != null && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && !player.isSpectator();
		if (held && minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body
			&& (player.isShiftKeyDown() || down(body))) {
			target = body.getId();
		}
		if (target != sent && (player != null || target < 0)) {
			sent = target;
			if (player != null) {
				ClientPlayNetworking.send(new Finishers.Execute(target));
			}
		}
		if (pressed && target >= 0) {
			// the double click: a second press on the same one, soon after the first, while the prompt shows the kill
			if (target == pressedOn && ticks - pressedAt <= DOUBLE_CLICK_TICKS && player.level().getEntity(target) instanceof LivingEntity body
				&& !Finishers.busy(player) && clickKills(player, body)) {
				ClientPlayNetworking.send(new Finishers.Click(target, true));
				pressedAt = Integer.MIN_VALUE / 2;
				pressedOn = -1;
			} else {
				pressedAt = ticks;
				pressedOn = target;
			}
		}
	}

	/** (0.19.78) Whether the server's count is still coming. */
	private static boolean charging() {
		return chargeTarget >= 0 && ticks - chargeAt <= CHARGE_LINGER;
	}

	/**
	 * (0.19.78) The three bars under the crosshair: each a third of {@link Finishers#HOLD_TICKS}, filling left to right,
	 * bright once full; the third full, the server begins it (and the bars go).
	 */
	private static void bars(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !charging()) {
			return;
		}
		// (it counts a tick ahead of the last word, till the next comes: smooth, never past full)
		float held = Mth.clamp(chargeHeld + delta.getGameTimeDeltaPartialTick(false), 0.0F, Finishers.HOLD_TICKS);
		float per = Finishers.HOLD_TICKS / (float) Finishers.HOLD_BARS;
		int bars = Finishers.HOLD_BARS;
		int total = bars * BAR_WIDTH + (bars - 1) * BAR_GAP;
		// (HUD rework) under the crosshair, under the guard bar (BELOW row 20): one piece, the bars and their frames
		int[] at = com.jaymospowers.client.hud.HudZones.place(com.jaymospowers.client.hud.HudZones.BELOW, "jaymospowers:finisher_bars", 20,
			total + 2, BAR_HEIGHT + 2);
		if (at == null) {
			return;
		}
		int x = at[0] + 1, y = at[1] + 1;
		int filling = chargeChoke ? BAR_CHOKE_FILLING : BAR_FILLING, full = chargeChoke ? BAR_CHOKE_FULL : BAR_FULL;
		for (int i = 0; i < bars; i++) {
			float share = Mth.clamp((held - i * per) / per, 0.0F, 1.0F);
			graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, BAR_BACK);
			graphics.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, BAR_EMPTY);
			int w = Math.round(BAR_WIDTH * share);
			if (w > 0) {
				graphics.fill(x, y, x + w, y + BAR_HEIGHT, share >= 1.0F ? full : filling);
			}
			x += BAR_WIDTH + BAR_GAP;
		}
	}

	/** Someone down for an execution as they are (downed, crippled, legless, tripped, or a prompted finisher open on them). */
	private static boolean down(LivingEntity body) {
		// (not one carried or slung over a horse: the server won't finish them, and the rider's attack strikes a slung captive)
		return (Finishers.helpless(body) || com.jaymospowers.core.finisher.Prompts.open(body)) && !com.jaymospowers.core.Carry.isCarried(body);
	}

	/**
	 * Whether the crosshair is on someone helpless enough to execute: left-click held there is the execution's (Andy,
	 * 2026-11-20: "Holding left click should execute period"; it used to want sneak too), so the powers' own held-attack
	 * moves (Z Fighter's combos and race holds, a weapon's wind-up) stand aside. Sneaking, also someone on their feet to take
	 * from behind (Quiet Word) or a full hit streak's quick kill.
	 */
	public static boolean aimingAtHelpless(Minecraft minecraft) {
		if (minecraft.player == null || !(minecraft.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity body)) {
			return false;
		}
		return down(body) || minecraft.player.isShiftKeyDown() && (Finishers.chokeable(minecraft.player, body) || Finishers.quickKillable(minecraft.player, body)
			|| Finishers.stealthKillable(minecraft.player, body));
	}

	/**
	 * Whether a click of attack on {@code body} is a kill now: someone down, with the execution's line showing, or, sneaking,
	 * the stealth kill's ({@link ContextHints#shows}).
	 */
	private static boolean clickKills(LocalPlayer player, LivingEntity body) {
		if (down(body)) {
			return ContextHints.shows(ContextHints.EXECUTE);
		}
		return player.isShiftKeyDown() && Finishers.stealthKillable(player, body) && ContextHints.shows(ContextHints.STEALTH_KILL);
	}

	/**
	 * (from {@code TakedownUseMixin}) Use, sneaking, with the crosshair on one you could take down from behind ({@link
	 * Finishers#takedownable}, not after you), while the prompt shows it (Andy, 2026-11-29: "only accesible when the prompt
	 * shows, so there arent mis inputs"). Andy: "You should have to click twice to confirm the stealth knockout, so that
	 * shift right click hold can stay the pickpocket bind": the first press is a use like any (a pickpocket's hand goes in,
	 * and holding keeps it there); a second press on the same one within {@link #DOUBLE_CLICK_TICKS} is the takedown, and
	 * it and its held repeats never reach them as a use (true).
	 */
	public static boolean takedownUse(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (takedownHeld) {
			return true;
		}
		if (player == null || !player.isShiftKeyDown() || player.isSpectator() || minecraft.gui.screen() != null || Finishers.busy(player)
			|| !(minecraft.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity body)
			|| !player.isWithinEntityInteractionRange(body, 0.0) || body instanceof net.minecraft.world.entity.Mob mob && mob.isAggressive()
			|| !Finishers.takedownable(player, body) || !ContextHints.shows(ContextHints.TAKEDOWN)) {
			return false;
		}
		if (useWasDown) {
			// (vanilla's repeat of a held use: the pickpocket's hold, not a click)
			return false;
		}
		if (body.getId() == firstUseOn && ticks - firstUseAt <= DOUBLE_CLICK_TICKS) {
			firstUseOn = -1;
			takedownHeld = true;
			ClientPlayNetworking.send(new Finishers.Click(body.getId(), false));
			return true;
		}
		firstUseOn = body.getId();
		firstUseAt = ticks;
		return false;
	}

	/**
	 * Whether sneaking with the crosshair on {@code body} is the stealth kill's alone: not someone down, not Quiet Word's
	 * choke, not a quick kill. Then attack is the kill's click, never a blow.
	 */
	private static boolean stealthOnly(LocalPlayer player, LivingEntity body) {
		return player.isShiftKeyDown() && !down(body) && !Finishers.chokeable(player, body) && !Finishers.quickKillable(player, body)
			&& Finishers.stealthKillable(player, body);
	}

	/**
	 * (0.17.97) Whether attack is the execution's just now, not a blow: a finisher or a symbiote execution playing, or the
	 * crosshair on someone helpless and something in hand that finishes them (a torch or a loaf finishes
	 * nobody, so it still swings: {@link Finishers#move}).
	 */
	public static boolean holdsAttack(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || player.isSpectator()) {
			return false;
		}
		if (Finishers.busy(player) || locked) {
			// ((0.19.78) or the bars are filling, or attack's still held from them)
			return true;
		}
		if (!aimingAtHelpless(minecraft)) {
			return false;
		}
		if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body && stealthOnly(player, body)) {
			// (stealthKillable has already asked for something in hand that kills)
			return true;
		}
		ItemStack stack = player.getMainHandItem();
		return stack.isEmpty() || Finishers.kind(stack) != Finishers.Kind.FIST || stack.isDamageableItem();
	}
}
