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
 * (0.19.78) Andy: "it should be 3 bars that fill, and once the third is filled the execution plays ... maybe we try a double
 * left click as the override?". The server's count ({@link Finishers.Charge}) is drawn as {@link Finishers#HOLD_BARS} bars
 * under the crosshair ({@link #bars}), each filling in turn; and two presses of attack within {@link #DOUBLE_CLICK_TICKS},
 * sneaking with the crosshair on the same one, ask for it at once ({@link Finishers.Rush}), and the second press must stay
 * held till the killing blow: let go before and it's called off ({@link #rushHeld}). The hands stay the hold's till
 * attack is let go after the bars ({@link #locked}), as {@code HeldInput} did for the old action-bar dots.
 * <p>
 * Andy (2026-11-29): "shift left click a stealth kill ... and the same for executions, it should now prompt with a red
 * outline so players know its deadly". A click of attack (let go within {@link #TAP_TICKS}) on someone down is the
 * execution, and sneaking behind one on their feet who never saw you the stealth kill ({@link Finishers.Click}), only
 * while the context prompt shows that line ({@link ContextHints#shows}). Holding on someone down still fills the bars
 * (and puts the choice to question); the stealth kill has no hold any more. Sneak + a double click of use there is the
 * stealth takedown ({@link #takedownUse}).
 */
public final class FinisherClient {
	/** Who attack was last said to be held on (entity id), or -1. */
	private static int sent = -1;
	/** (0.18.97) The body the choice is put about (question or kill), or -1; and which way you faced when it was. */
	private static int choosing = -1;
	private static float choiceYaw;
	/** (0.18.97) The choice's slider: this many marks a side. */
	private static final int CHOICE_MARKS = 6;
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
	/** (0.19.78) A double click was sent and its press is still held: letting go is told to the server (it calls it off). */
	private static boolean rushHeld;
	/** A press of attack let go within this many ticks is a click: the execution or the stealth kill ({@link Finishers.Click}). */
	static final int TAP_TICKS = 5;
	/** The last press of attack on someone: on whom (entity id, -1 none), and when (client ticks). */
	private static int tapOn = -1, tapAt;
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
		// (0.18.97) the hold's full and the choice is yours: turn left to question, right to kill
		ClientPlayNetworking.registerGlobalReceiver(Finishers.Choose.TYPE, (payload, context) -> {
			choosing = payload.target();
			choiceYaw = context.player().getYRot();
		});
		// (0.19.78) the hold's count, drawn as three bars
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
			// (Andy, 2026-11-12) attack let go: the symbiote's execution stops if it hasn't killed yet
			ClientPlayNetworking.send(new Finishers.Execute(Finishers.LET_GO_ID));
			sent = -1;
		}
		if (pressed && player != null && minecraft.gui.screen() == null && minecraft.hitResult instanceof EntityHitResult hit
			&& hit.getEntity() instanceof LivingEntity body) {
			tapOn = body.getId();
			tapAt = ticks;
		}
		if (released && tapOn >= 0 && ticks - tapAt <= TAP_TICKS && player != null && minecraft.gui.screen() == null && !Finishers.busy(player)
			&& minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body && body.getId() == tapOn
			&& clickKills(player, body)) {
			// a click: the execution, or the stealth kill, as the prompt said
			ClientPlayNetworking.send(new Finishers.Click(body.getId(), true));
		}
		if (!down) {
			tapOn = -1;
		}
		locked = player != null && (charging() || choosing >= 0 || locked && down);
		if (rushHeld && (!down || player == null)) {
			// (0.19.78) the double click's press let go: before the kill, the execution's off
			rushHeld = false;
			if (player != null) {
				ClientPlayNetworking.send(new Finishers.Rush(-1));
			}
		}
		int target = -1;
		// (Andy, 2026-11-20: "Holding left click should execute period") attack held on someone down is the execution's,
		// sneaking or not; on one standing, only sneaking (Quiet Word, a hit streak's quick kill)
		boolean held = player != null && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && !player.isSpectator();
		if (held && choosing >= 0) {
			// (0.18.97) turning to choose takes the crosshair off them: the hold stays on whom it was
			target = choosing;
		} else if (held && minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity body
			&& (player.isShiftKeyDown() || down(body))) {
			target = body.getId();
		}
		if (choosing >= 0 && (player == null || target != choosing)) {
			// (let go: no choice)
			choosing = -1;
		}
		if (choosing >= 0) {
			choose(player);
		}
		if (target != sent && (player != null || target < 0)) {
			sent = target;
			if (player != null) {
				ClientPlayNetworking.send(new Finishers.Execute(target));
			}
		}
		if (pressed && target >= 0 && choosing < 0) {
			// (0.19.78) the double click: a second press on the same one, soon after the first
			if (target == pressedOn && ticks - pressedAt <= DOUBLE_CLICK_TICKS) {
				ClientPlayNetworking.send(new Finishers.Rush(target));
				rushHeld = true;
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

	/**
	 * (0.18.97) Andy: "select either question or kill dragging either left or right". How far you've turned since the choice
	 * came: past {@link Finishers#CHOOSE_DEGREES} to the left it's question, to the right kill; till then a slider shows it.
	 */
	private static void choose(LocalPlayer player) {
		float turned = Mth.wrapDegrees(player.getYRot() - choiceYaw);
		if (Math.abs(turned) >= Finishers.CHOOSE_DEGREES) {
			ClientPlayNetworking.send(new Finishers.Pick(choosing, turned < 0.0F));
			choosing = -1;
			return;
		}
		int at = Math.round(turned / Finishers.CHOOSE_DEGREES * CHOICE_MARKS);
		StringBuilder slider = new StringBuilder();
		for (int i = -CHOICE_MARKS; i <= CHOICE_MARKS; i++) {
			slider.append(i == at ? '\u25C6' : '\u2500');
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.finisher.choose", slider.toString()).withStyle(ChatFormatting.GOLD));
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
			// ((0.19.78) or the bars are filling, the choice is up, or attack's still held from either)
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
