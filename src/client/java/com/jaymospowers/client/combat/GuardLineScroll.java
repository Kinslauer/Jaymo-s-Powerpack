package com.jaymospowers.client.combat;

import com.jaymospowers.combat.GuardKey;
import com.jaymospowers.combat.GuardStances;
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
 * stance's then, not the hotbar's or the lock-on's. Bare fists in combat mode step it too, each line bringing its boxing
 * style (Andy, 2026-12-17: "also bare-handed, where the line is your boxing style") and that style's guard: the Arrow
 * Slit high, the Long Guard in the middle, the Bastion low (Andy, 2026-12-17: "I should be able to switch from arrow to
 * bastion, and back with the wheel"). Locked on, a flick up or down with the key held puts it straight on the high or low
 * line ({@link #flickTo}). In combat mode the wheel alone steps it too ({@link #wheel}; Andy, 2026-12-20, when the wheel stopped
 * aiming at limbs). Out of combat without the key the wheel works as it always has. The stance shows
 * over the hotbar as it changes, and on the guard itself. The long and hanging guards past the low and high lines take a
 * half a second on that line first ({@link #FORM_AFTER_TICKS}), unless the wheel had stopped first ({@link #FRESH_SCROLL_TICKS}).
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
	static final int FORM_AFTER_TICKS = 10;
	/**
	 * Andy (2026-12-17, halving the wait: "if you hit the wall scrolling up or down and scroll again you get there"): a notch
	 * that comes after the wheel has been still this long is a fresh scroll, and goes on past the line at once; a fast scroll
	 * still stops on the line.
	 */
	static final int FRESH_SCROLL_TICKS = 4;
	/**
	 * Andy (2026-12-20): "the scroll is too responsive ... there is constant swapping when i dont want high guard". After
	 * the wheel moves the guard a line, notches for this many ticks (0.3 s) are taken and change nothing, so a spin of the
	 * wheel (or a trackpad's run of small ones) moves it one line, not two or three.
	 */
	static final int STEP_COOLDOWN_TICKS = 6;
	/** Game time the wheel last moved the guard a line ({@link Long#MIN_VALUE}: not yet). */
	private static long lastStep = Long.MIN_VALUE;
	/** Game time of the last notch the stance took or dropped ({@link Long#MIN_VALUE}: none yet). */
	private static long lastNotch = Long.MIN_VALUE;
	/** The stance last stepped to here, and the game time it was stepped to ({@link Long#MIN_VALUE}: long enough ago). */
	private static int onStance = GuardStances.MID;
	private static long onSince = Long.MIN_VALUE;

	/**
	 * How long (ticks) the stance's name stays over the hotbar, as the game shows any such line. While it shows, a guard
	 * put on another line some other way (a blow carrying the weapon round to a side, a perfect parry's counter side, the
	 * guard key bringing the middle guard) renames it (Andy, 2026-12-18: "the screen will say low guard but the player is
	 * still in high and vice versa").
	 */
	static final int SHOWN_TICKS = 60;
	/** The stance named over the hotbar, and the game time it was named ({@link Long#MIN_VALUE}: none showing). */
	private static int shownStance = GuardStances.MID;
	private static long shownAt = Long.MIN_VALUE;

	private GuardLineScroll() {
	}

	public static void init() {
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(GuardLineScroll::tick);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> shownAt = Long.MIN_VALUE);
	}

	/** Keeps the name over the hotbar true while it shows: the guard on another line now is named instead, without the click. */
	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || shownAt == Long.MIN_VALUE) {
			return;
		}
		long now = player.level().getGameTime();
		if (now < shownAt || now - shownAt >= SHOWN_TICKS) {
			shownAt = Long.MIN_VALUE;
			return;
		}
		int form = GuardStances.form(player);
		if (form != shownStance) {
			show(player, form);
		}
	}

	/**
	 * The guard key has just raised a guard: it starts on the middle line (Andy, 2026-12-17: "whenever players raise guard
	 * with F, they take the middle stance"; 2026-12-18, flicking sides too), told the server and set here at once. Nothing is shown: the line is named only
	 * as you scroll (Andy's pick s-show).
	 */
	public static void raised(LocalPlayer player) {
		wheel = 0.0;
		onStance = GuardStances.MID;
		onSince = player.level().getGameTime();
		if (FlickStanceClient.flicking()) {
			// (Andy, 2026-12-18: "every time f is pressed a middle guard should be brought") flicking sides too: the weapon
			// comes to a middle side (the one it was on, if left or right), and the guard up on the middle line
			FlickStanceClient.lineStepped(GuardStances.MID);
		}
		if (GuardStances.form(player) != GuardStances.MID || com.jaymospowers.boxing.Boxing.fists(player)) {
			// (bare fists: the server puts the middle line's style, the Long Guard, back up too, GuardStances#set)
			if (ClientPlayNetworking.canSend(GuardStances.Step.TYPE)) {
				ClientPlayNetworking.send(new GuardStances.Step(GuardStances.MID));
			}
			GuardStances.set(player, GuardStances.MID);
		}
	}

	/** From {@code StanceScrollMixin}: the wheel turned. True if the guard's stance took it (with the guard key held). */
	public static boolean scroll(double amount) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (amount == 0.0 || player == null || !able(minecraft, player)) {
			wheel = 0.0;
			return false;
		}
		return step(player, amount);
	}

	/**
	 * From {@code CombatHotbarScrollMixin}: the wheel turned in combat mode where it would have turned the hotbar (everything
	 * else on the wheel, a power's flight or reel, a gun's sights, Sneak's stances, took it first or passed). Andy
	 * (2026-12-20): "remove scroll targeting of limbs ... now scroll shoulf change your guards like it does responsively
	 * now. different moves are thrown from the different guards as now as well." The wheel alone steps the guard's line,
	 * as with the guard key held; Sneak + the wheel stays the stance's. True if it took it.
	 */
	public static boolean wheel(double amount) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (amount == 0.0 || player == null || minecraft.options.keyShift.isDown() || !guards(minecraft, player)) {
			wheel = 0.0;
			return false;
		}
		return step(player, amount);
	}

	/** The wheel's turn, {@code amount}, stepping the guard's line a notch at a time. */
	private static boolean step(LocalPlayer player, double amount) {
		wheel += amount;
		if (Math.abs(wheel) < 1.0) {
			return true;
		}
		int step = wheel > 0.0 ? 1 : -1;
		wheel = 0.0;
		long time = player.level().getGameTime();
		if (lastStep != Long.MIN_VALUE && time >= lastStep && time - lastStep < STEP_COOLDOWN_TICKS) {
			// (just stepped: this notch is taken and changes nothing, and counts as the wheel still turning)
			lastNotch = time;
			return true;
		}
		// (Hellish Quart picks) past the low line the long guard, past the high line the hanging guard, if the weapon holds them
		int from = GuardStances.form(player);
		int to = GuardStances.stepped(player, from, step);
		if (to == from) {
			// (Andy, 2026-12-18: "if you dont have access to hanging or long guard, then scrolling further in that direction
			// shouldnt refresh") nothing past this line for what's in hand: the notch is taken and nothing changes or shows
			return true;
		}
		long now = player.level().getGameTime();
		if (from != onStance) {
			// (put there some other way, or before this session: it has had its time)
			onStance = from;
			onSince = Long.MIN_VALUE;
		}
		boolean fresh = lastNotch == Long.MIN_VALUE || now < lastNotch || now - lastNotch >= FRESH_SCROLL_TICKS;
		lastNotch = now;
		if ((to == GuardStances.LONG || to == GuardStances.HANGING) && !fresh && onSince != Long.MIN_VALUE && now >= onSince
			&& now - onSince < FORM_AFTER_TICKS) {
			// (not on the low or high line long enough yet: the notch is dropped)
			to = from;
		}
		if (to != from) {
			onStance = to;
			onSince = now;
			lastStep = now;
			put(player, to);
		}
		show(player, to);
		return true;
	}

	/**
	 * Whether the guard key steps the guard's stance just now: held in combat mode, nothing open, and something that guards
	 * (a weapon or shield in hand, a power's own guard on the key, or bare fists, whose line is the boxing style
	 * ({@code GuardStances#set}); Andy, 2026-12-17). The wheel ({@link #scroll}) and a locked-on flick
	 * ({@link FlickStanceClient}) both ask it, and the lock-on's wheel stands aside for it.
	 */
	public static boolean able(Minecraft minecraft, LocalPlayer player) {
		return GuardKeyClient.down() && guards(minecraft, player);
	}

	/** Whether {@code player} has a guard whose line the wheel could step just now: nothing open, and something that guards. */
	private static boolean guards(Minecraft minecraft, LocalPlayer player) {
		return minecraft.gui.screen() == null
			&& (GuardKey.guards(player) || GuardKeyClient.powerOwns(player) || com.jaymospowers.boxing.Boxing.fists(player))
			&& ClientPlayNetworking.canSend(GuardStances.Step.TYPE);
	}

	/**
	 * From {@link FlickStanceClient}: locked on with the guard key held, a flick up or down puts the guard straight on the
	 * high or low line (Andy's picks, 2026-12-18: "straight to the end", never the long or hanging guard), with the wheel's
	 * click and name. Already on that line (a hanging guard on the high line too), nothing changes or shows.
	 */
	public static void flickTo(LocalPlayer player, int line) {
		if (GuardStances.lineOf(GuardStances.form(player)) == line) {
			return;
		}
		onStance = line;
		onSince = player.level().getGameTime();
		put(player, line);
		show(player, line);
	}

	/** Puts the guard on {@code to}: told the server, and set here at once so the guard and the swings follow without waiting for the sync. */
	private static void put(LocalPlayer player, int to) {
		ClientPlayNetworking.send(new GuardStances.Step(to));
		GuardStances.set(player, to);
		FlickStanceClient.lineStepped(to);
		player.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.4F, to == GuardStances.HANGING ? 1.6F : to == GuardStances.HIGH ? 1.4F
			: to == GuardStances.LONG ? 0.65F : to == GuardStances.LOW ? 0.8F : 1.1F);
	}

	/** Names the stance over the hotbar (a boxer's with its style). */
	private static void show(LocalPlayer player, int to) {
		String name = switch (to) {
			case GuardStances.HANGING -> "hanging";
			case GuardStances.HIGH -> "high";
			case GuardStances.LONG -> "long";
			case GuardStances.LOW -> "low";
			default -> "middle";
		};
		Component shown = Component.translatable("message.jaymospowers.guard_stance." + name);
		com.jaymospowers.boxing.Boxing.Style style = GuardStances.boxingStyleAt(to);
		if (com.jaymospowers.boxing.Boxing.fists(player)) {
			// a boxer's line is a style's guard too (Andy, 2026-12-17: "the arrow slit, bastion and long guard should be the
			// guard poses for their respective lines"), learnt or not; only a learnt one changes the punches
			shown = Component.translatable("message.jaymospowers.guard_stance.boxing", shown,
				Component.translatable("boxing.jaymospowers.style." + style.id));
		}
		player.sendOverlayMessage(shown);
		shownStance = to;
		shownAt = player.level().getGameTime();
	}
}
