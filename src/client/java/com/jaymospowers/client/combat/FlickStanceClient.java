package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.Sides;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;

/**
 * Flicking the weapon's side with the mouse ({@link Sides}; Andy's KingdomCome: Combat - Continue picks, 2026-12-18). In
 * combat mode, locked on to a foe, the mouse no longer turns the view, which the lock holds on them: a short flick puts
 * the weapon up, left, right or down ({@link #THRESHOLD}, then {@link #COOLDOWN_TICKS} before the next), and the next
 * click throws the blow from there (s1, s3). After each blow the side flips (s5). The side shows as a star of four arrows
 * round the lock's dot (s4), and on the body ({@link SidePose}). With the guard key held, a flick up or down puts the guard
 * on the high or low line with the wheel's click and name ({@link GuardLineScroll#flickTo}), and a flick to the side has
 * to be a plain one ({@link #GUARDED_SIDE_THRESHOLD}).
 * <p>
 * Andy (2026-12-19, "combat's crosshair elements are too hard to follow"; his picks k1, k2, k5): the arrows are solid
 * light grey with a dark outline, {@link #STAR_SIZE} long and {@link #STAR_REACH} out (both grow with the Blow warning
 * size, {@link CueSize}). Colour on them only ever means a blow coming, in the blow's own colours (white parry it, violet
 * can't be blocked, red too heavy, gold now, then how it met your guard: {@link IncomingBlowsClient#starCue}); the side
 * you hold shows by shape instead, its arrow bigger ({@link #HELD_GROW}) and a pixel further out ({@link #HELD_OUT}). And
 * the mouse no longer moves the lock: a big turn used to hand it to the next foe that way, or let it go with nobody there
 * (his KingdomCome pick s2), which a busy mouse in a fight did by accident. In combat mode only the scroll wheel moves the
 * lock between foes ({@code LockOnClient}).
 *
 * <p><b>Switched off for now</b> ({@link #ENABLED}; Andy, 2026-12-20: "lets remove a few features for now, to isolate
 * problems", "remove the indicators around the red combat dot", and the guard swapping to high when he didn't want it).
 * Any small upward mouse move while locked on flicked the weapon up, and the up side puts the guard on the high line
 * ({@code Sides#set}), so the guard kept jumping to high. Off, the mouse turns the view while locked on as it does
 * unlocked, a blow is steered by W, A, S and D as it is unlocked, no side is held (so nothing moves the guard's line but
 * the wheel with the guard key), and the star isn't drawn.
 *
 * <p>Costs: a few adds per mouse move and per tick while locked in combat mode, and a few dozen small fills a frame for
 * the star; nothing otherwise.
 */
public final class FlickStanceClient {
	// ===== the knobs ================================================================================================
	/** Whether flicking sides is on at all (off for now: see the class note). */
	static final boolean ENABLED = false;
	/** How far the mouse must move (the turn's own units: about a pixel each at the default sensitivity) to flick. */
	static final double THRESHOLD = 8.0;
	/**
	 * With the guard key held, how far a flick to the side must go ({@link #THRESHOLD}'s units), and how many times its
	 * travel up or down, before it moves the weapon to that side (Andy, 2026-12-18: holding F, the guard kept slipping back
	 * to the middle line). Up and down flicks put the guard on the high or low line then, at {@link #THRESHOLD}.
	 */
	static final double GUARDED_SIDE_THRESHOLD = 12.0, GUARDED_SIDE_RATIO = 2.0;
	/** Ticks after a flick before another counts. */
	static final int COOLDOWN_TICKS = 5;
	/** What's left of the mouse's unflicked travel each tick (a slow drift never adds up to a flick). */
	static final double DECAY = 0.7;
	/**
	 * The star: its arrows' distance from the lock's dot and their length, in GUI pixels at the Normal Blow warning size;
	 * the held side's arrow this much longer and this much further out.
	 */
	static final int STAR_REACH = 10, STAR_SIZE = 5, HELD_GROW = 2, HELD_OUT = 1;
	/** The arrows' own colour (a light grey, clear of a white warning) and their outline. */
	static final int STAR_GREY = 0xFFAEB4BB, STAR_EDGE = 0xC0000000;
	// ================================================================================================================

	private static boolean flicking;
	private static int side = Sides.NONE;
	private static double accX, accY;
	private static long cooldownUntil = Long.MIN_VALUE;

	private FlickStanceClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(FlickStanceClient::tick);
		// (Andy's KingdomCome pick d4) a perfect parry snaps the weapon to the counter's side, and readies the slow first instant
		ClientPlayNetworking.registerGlobalReceiver(Sides.Snap.TYPE, (payload, context) -> snapped(context.client(), payload.side()));
		ClientPlayNetworking.registerGlobalReceiver(com.jaymospowers.combat.Guard.Parried.TYPE, (payload, context) -> {
			LocalPlayer player = context.client().player;
			if (payload.perfect() && player != null) {
				slowUntil = player.level().getGameTime() + com.jaymospowers.combat.Guard.PERFECT_RIPOSTE_TICKS;
			}
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> reset());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> reset());
		HudElementRegistry.attachElementAfter(JaymosPowers.id("lock_on_marker"), JaymosPowers.id("weapon_side_star"), FlickStanceClient::star);
	}

	/** Until when (game time) the next blow is the riposte out of a perfect parry, its first instant held ({@link #RIPOSTE_HOLD_MS}). */
	private static long slowUntil = Long.MIN_VALUE;
	/** How long the riposte's body holds still as it starts (milliseconds): its first instant plays slow (Andy's pick d4). */
	static final long RIPOSTE_HOLD_MS = 120L;

	private static void snapped(Minecraft minecraft, int to) {
		LocalPlayer player = minecraft.player;
		if (player != null && flicking && Sides.valid(to)) {
			side = to;
			Sides.set(player, to);
		}
	}

	/** From {@code FightingClient}: a blow was clicked. The first after a perfect parry starts held a moment, so its first instant plays slow. */
	public static void blowClicked(LocalPlayer player) {
		long now = player.level().getGameTime();
		if (now <= slowUntil && slowUntil - now <= com.jaymospowers.combat.Guard.PERFECT_RIPOSTE_TICKS) {
			slowUntil = Long.MIN_VALUE;
			com.jaymospowers.client.HitStopClient.flick(player.getId(), player.getId(), RIPOSTE_HOLD_MS);
		}
	}

	private static void reset() {
		slowUntil = Long.MIN_VALUE;
		flicking = false;
		side = Sides.NONE;
		accX = 0.0;
		accY = 0.0;
		cooldownUntil = Long.MIN_VALUE;
	}

	/** Whether the mouse flicks sides just now: combat mode, locked on, nothing open, no bow or gun out. */
	public static boolean flicking() {
		return flicking;
	}

	/** The side held ({@link Sides}), or {@link Sides#NONE} when not flicking. */
	public static int side() {
		return flicking ? side : Sides.NONE;
	}

	/** The string's place the next blow is thrown from ({@link Sides#place}), or {@code Steer.NONE} when not flicking. */
	public static int place() {
		return Sides.place(side());
	}

	private static boolean wanted(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (!ENABLED || player == null || !player.isAlive() || player.isSpectator() || minecraft.gui.screen() != null || !FightingClient.active()
			|| LockOnClient.locked() == null) {
			return false;
		}
		ItemStack held = player.getMainHandItem();
		if (ranged(held) || ranged(player.getOffhandItem())) {
			return false;
		}
		// using something that isn't a guard (eating, drinking, drawing): the mouse is the player's own
		return !player.isUsingItem() || player.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
	}

	private static boolean ranged(ItemStack stack) {
		return !stack.isEmpty() && (stack.getItem() instanceof ProjectileWeaponItem || stack.is(Items.TRIDENT) || TaczGuns.isModern(stack));
	}

	/** From {@code FlickLookMixin}: the mouse's yaw turn; what's left of it to turn the view (none while flicking). */
	public static double yaw(double units) {
		if (!flicking) {
			return units;
		}
		accX += units;
		flick();
		return 0.0;
	}

	/** From {@code FlickLookMixin}: the mouse's pitch turn (+ is down); what's left of it to turn the view. */
	public static double pitch(double units) {
		if (!flicking) {
			return units;
		}
		accY += units;
		flick();
		return 0.0;
	}

	private static void flick() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		long now = player.level().getGameTime();
		if (now < cooldownUntil && cooldownUntil - now <= COOLDOWN_TICKS || Math.max(Math.abs(accX), Math.abs(accY)) < THRESHOLD) {
			return;
		}
		double across = Math.abs(accX), upDown = Math.abs(accY);
		if (GuardLineScroll.able(minecraft, player)) {
			// (Andy, 2026-12-18: "swapping guards isnt responsive, I would hold F and nothing happens") with the guard key held, a
			// flick up or down puts the guard straight on the high or low line, named and clicked as the wheel does, and a flick
			// to the side must be plainly one, so a small wobble of the mouse no longer drops it back to the middle line
			if (upDown >= across) {
				int line = accY > 0.0 ? GuardStances.LOW : GuardStances.HIGH;
				accX = 0.0;
				accY = 0.0;
				cooldownUntil = now + COOLDOWN_TICKS;
				GuardLineScroll.flickTo(player, line);
				return;
			}
			if (across < GUARDED_SIDE_THRESHOLD || across < upDown * GUARDED_SIDE_RATIO) {
				return;
			}
		}
		int to = across > upDown ? accX > 0.0 ? Sides.RIGHT : Sides.LEFT : accY > 0.0 ? Sides.DOWN : Sides.UP;
		accX = 0.0;
		accY = 0.0;
		cooldownUntil = now + COOLDOWN_TICKS;
		pick(player, to, true);
	}

	private static void pick(LocalPlayer player, int to, boolean sound) {
		if (to == side) {
			return;
		}
		side = to;
		if (ClientPlayNetworking.canSend(Sides.Pick.TYPE)) {
			ClientPlayNetworking.send(new Sides.Pick(to));
		}
		// set here at once too, so the guard's line and the body follow without waiting for the sync
		Sides.set(player, to);
		if (sound && Sides.valid(to)) {
			player.playSound(SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.18F, to == Sides.UP ? 1.5F : to == Sides.DOWN ? 0.85F : 1.15F);
		}
	}

	/** From {@code FightingClient}: a blow was thrown from the side held; the weapon comes round to the other (s5). */
	public static void blown() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (flicking && player != null && Sides.valid(side)) {
			pick(player, Sides.flip(side), false);
		}
	}

	/** From {@code GuardLineScroll}: the wheel stepped the guard's line; the side goes with it (up high, down low). */
	public static void lineStepped(int line) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (flicking && player != null) {
			pick(player, Sides.fromLine(GuardStances.lineOf(line), side), false);
		}
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean want = wanted(minecraft);
		if (want != flicking) {
			flicking = want;
			accX = 0.0;
			accY = 0.0;
			if (player != null) {
				// starting: the side of the guard's line as it is; stopping: none
				pick(player, want ? Sides.fromLine(GuardStances.stance(player), Sides.NONE) : Sides.NONE, false);
			}
			side = want ? side : Sides.NONE;
		}
		if (!flicking || player == null) {
			return;
		}
		accX *= DECAY;
		accY *= DECAY;
	}

	/** The star round the lock's dot: four arrows, the side held bigger, the side to meet a blow in its colour. */
	private static void star(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		int x = LockOnClient.markX, y = LockOnClient.markY;
		if (!flicking || x < 0 || y < 0) {
			return;
		}
		// (Andy's pick d8) the side to meet the blow coming lights in the blow's colour; colour means nothing else here
		net.minecraft.world.entity.LivingEntity foe = LockOnClient.locked();
		int[] cue = foe == null ? null : IncomingBlowsClient.starCue(foe, delta.getGameTimeDeltaPartialTick(false));
		int reach = CueSize.px(STAR_REACH), size = CueSize.px(STAR_SIZE);
		for (int s = Sides.UP; s <= Sides.DOWN; s++) {
			boolean warned = cue != null && (cue[0] == s || cue[0] == Sides.MIDDLE && (s == Sides.LEFT || s == Sides.RIGHT));
			boolean held = s == side;
			mark(graphics, x, y, s, warned ? cue[1] : STAR_GREY, held ? reach + HELD_OUT : reach, held ? size + HELD_GROW : size);
		}
	}

	/** One arrow: a wedge {@code size} long on {@code s}'s side of the dot, {@code reach} out, its point outward, over an outline. */
	private static void mark(GuiGraphicsExtractor graphics, int x, int y, int s, int colour, int reach, int size) {
		int dx = s == Sides.LEFT ? -1 : s == Sides.RIGHT ? 1 : 0;
		int dy = s == Sides.UP ? -1 : s == Sides.DOWN ? 1 : 0;
		// the wedge's base, nearest the dot
		int bx = x + dx * reach, by = y + dy * reach;
		// the outline keeps the arrow's own fade (a warning fading out after the blow)
		int edge = (int) ((STAR_EDGE >>> 24) * ((colour >>> 24) / 255.0F)) << 24 | STAR_EDGE & 0xFFFFFF;
		for (int pass = 0; pass < 2; pass++) {
			int grow = pass == 0 ? 1 : 0;
			int fill = pass == 0 ? edge : colour;
			for (int k = -grow; k < size + grow; k++) {
				int half = Math.max(0, size - 1 - k) + grow;
				if (dy != 0) {
					int row = by + dy * k;
					graphics.fill(bx - half, row, bx + half + 1, row + 1, fill);
				} else {
					int col = bx + dx * k;
					graphics.fill(col, by - half, col + 1, by + half + 1, fill);
				}
			}
		}
	}
}
