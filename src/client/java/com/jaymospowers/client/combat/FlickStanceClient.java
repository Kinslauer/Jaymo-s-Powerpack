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
 * click throws the blow from there (s1, s3). A big turn ({@link #SWITCH_DEGREES} within {@link #SWITCH_TICKS}) moves the
 * lock to the next foe that way, or lets go if there's none (s2). After each blow the side flips (s5). The side shows as a
 * star of four small marks round the lock's dot, the one held lit (s4), and on the body ({@link SidePose}). With the guard
 * key held, a flick up or down steps the guard's line a notch instead ({@link GuardLineScroll#step}), and a flick to the
 * side has to be a plain one ({@link #GUARDED_SIDE_THRESHOLD}).
 *
 * <p>Costs: a few adds per mouse move and per tick while locked in combat mode, and four tiny fills a frame for the star;
 * nothing otherwise.
 */
public final class FlickStanceClient {
	// ===== the knobs ================================================================================================
	/** How far the mouse must move (the turn's own units: about a pixel each at the default sensitivity) to flick. */
	static final double THRESHOLD = 8.0;
	/**
	 * With the guard key held, how far a flick to the side must go ({@link #THRESHOLD}'s units), and how many times its
	 * travel up or down, before it moves the weapon to that side (Andy, 2026-12-18: holding F, the guard kept slipping back
	 * to the middle line). Up and down flicks step the guard's line then, at {@link #THRESHOLD}.
	 */
	static final double GUARDED_SIDE_THRESHOLD = 12.0, GUARDED_SIDE_RATIO = 2.0;
	/** Ticks after a flick before another counts. */
	static final int COOLDOWN_TICKS = 5;
	/** What's left of the mouse's unflicked travel each tick (a slow drift never adds up to a flick). */
	static final double DECAY = 0.7;
	/** A turn this big (degrees of yaw) within this many ticks moves the lock on (s2). */
	static final float SWITCH_DEGREES = 35.0F;
	static final int SWITCH_TICKS = 20;
	/** Degrees of yaw per unit of the turn (as {@code Entity.turn} takes it). */
	static final double DEGREES_PER_UNIT = 0.15;
	/** The star: its marks' distance from the lock's dot, and their size, in GUI pixels. */
	static final int STAR_REACH = 8, STAR_SIZE = 3;
	static final int STAR_LIT = 0xFFFFC94A, STAR_DIM = 0x70FFFFFF, STAR_EDGE = 0x90000000;
	// ================================================================================================================

	private static boolean flicking;
	private static int side = Sides.NONE;
	private static double accX, accY;
	private static long cooldownUntil = Long.MIN_VALUE;
	/** Yaw turned (degrees) in each of the last {@link #SWITCH_TICKS} ticks, and in this one so far. */
	private static final float[] TURNED = new float[SWITCH_TICKS];
	private static int turnedAt;
	private static float turning;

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
		java.util.Arrays.fill(TURNED, 0.0F);
		turning = 0.0F;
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
		if (player == null || !player.isAlive() || player.isSpectator() || minecraft.gui.screen() != null || !FightingClient.active()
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
			// (free view: the view turns, and a quick flick up or down with the guard key held steps the guard, GuardFlick)
			GuardFlick.turned(units, 0.0);
			return units;
		}
		accX += units;
		turning += (float)(units * DEGREES_PER_UNIT);
		flick();
		return 0.0;
	}

	/** From {@code FlickLookMixin}: the mouse's pitch turn (+ is down); what's left of it to turn the view. */
	public static double pitch(double units) {
		if (!flicking) {
			GuardFlick.turned(0.0, units);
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
			// flick up or down steps the guard's line as a notch of the wheel does, and a flick to the side must be plainly one,
			// so a small wobble of the mouse no longer drops a high or low guard back to the middle line
			if (upDown >= across) {
				int step = accY > 0.0 ? -1 : 1;
				accX = 0.0;
				accY = 0.0;
				cooldownUntil = now + COOLDOWN_TICKS;
				GuardLineScroll.step(player, step, true);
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
			java.util.Arrays.fill(TURNED, 0.0F);
			turning = 0.0F;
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
		TURNED[turnedAt] = turning;
		turnedAt = (turnedAt + 1) % SWITCH_TICKS;
		turning = 0.0F;
		float sum = 0.0F;
		for (float turned : TURNED) {
			sum += turned;
		}
		if (Math.abs(sum) >= SWITCH_DEGREES) {
			java.util.Arrays.fill(TURNED, 0.0F);
			// (s2) a big turn: on to the next foe that way, or the lock lets go if there's none
			LockOnClient.turnAway(sum > 0.0F);
		}
	}

	/** The star round the lock's dot: four small marks, the side held lit. */
	private static void star(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		int x = LockOnClient.markX, y = LockOnClient.markY;
		if (!flicking || x < 0 || y < 0) {
			return;
		}
		// (Andy's pick d8) the side to meet the blow coming lights in its colour (white, yellow or red), the side held stays gold
		net.minecraft.world.entity.LivingEntity foe = LockOnClient.locked();
		int[] cue = foe == null ? null : IncomingBlowsClient.starCue(foe);
		for (int s = Sides.UP; s <= Sides.DOWN; s++) {
			boolean warned = cue != null && (cue[0] == s || cue[0] == Sides.MIDDLE && (s == Sides.LEFT || s == Sides.RIGHT));
			int colour = warned ? 0xFF000000 | cue[1] : s == side ? STAR_LIT : STAR_DIM;
			mark(graphics, x, y, s, colour, warned && s == side ? STAR_LIT : STAR_EDGE);
		}
	}

	/** One mark: a small wedge on {@code s}'s side of the dot, its point outward, over an edge one pixel wider (gold: the side held meets the blow). */
	private static void mark(GuiGraphicsExtractor graphics, int x, int y, int s, int colour, int edge) {
		int dx = s == Sides.LEFT ? -1 : s == Sides.RIGHT ? 1 : 0;
		int dy = s == Sides.UP ? -1 : s == Sides.DOWN ? 1 : 0;
		// the wedge's base, nearest the dot
		int bx = x + dx * STAR_REACH, by = y + dy * STAR_REACH;
		for (int pass = 0; pass < 2; pass++) {
			int grow = pass == 0 ? 1 : 0;
			int fill = pass == 0 ? edge : colour;
			for (int k = -grow; k < STAR_SIZE + grow; k++) {
				int half = Math.max(0, STAR_SIZE - 1 - k) + grow;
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
