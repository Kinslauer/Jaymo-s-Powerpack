package com.jaymospowers.client.wounds;

import com.jaymospowers.core.Carry;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Coming to while carried off out cold ({@link com.jaymospowers.core.wounds.CarriedOut}). Andy (2026-12-17): "when i was
 * being carried, it was black the whole time, when i should have come to little by little, the letterboxes opening
 * mimicing eyelids and the text wiping away after the first 15s". His picks:
 * <ul>
 * <li>The line shows on the black while they're out cold (the server's {@link #LINE_TICKS}-ish knock-out), then fades out
 * ({@link #LINE_FADE}); the eyes open right after it.</li>
 * <li>Little by little over about 20 s ({@link #AT}, {@link #SHUT}): a slit, shut, a wider slit, shut, then half open. The
 * black is the lids, curved like eyelids ({@link #lids}).</li>
 * <li>Dim and blurred at first, sharpening as they open ({@link #DIM_FIRST}, {@link #GROGGY_TICKS}).</li>
 * <li>Now and then the lids droop shut for a few seconds and open again, until they're set down ({@link #droop}).</li>
 * <li>Muffled while they're shut, clearing as they open: the game's sound follows {@link #darkness} ({@link BlackoutHush}).</li>
 * <li>First person, hanging over the carrier's shoulder, bobbing with his steps; the mouse moves the head a little
 * ({@link #TURN_YAW} each way, {@link #TURN_PITCH_UP} / {@link #TURN_PITCH_DOWN}), the body never turns ({@link #turn},
 * {@link #view}).</li>
 * <li>The HUD hidden until they're set down ({@code CarriedEyesHudMixin}); no swinging or using ({@code HandsOff}).</li>
 * <li>Set down or dropped: no black, the lids open from wherever they were ({@link #END_TICKS}); no second wake flutter.</li>
 * </ul>
 */
public final class CarriedEyes {
	/** About how long the black lasts before the eyes open, should the server never say they've come round (ticks). */
	static final int LINE_TICKS = 20 * 15, LINE_MOST = LINE_TICKS + 200;
	/** The line fades out over this long once they come round, and the eyes begin to open as it's gone (ticks). */
	static final int LINE_FADE = 20;
	/** The opening: how shut the eyes are (1 = shut) at each mark, and the tick of each mark from the start of it. */
	private static final float[] SHUT = {1.0F, 0.8F, 1.0F, 0.64F, 1.0F, 0.6F, 0.5F, 0.45F};
	private static final float[] AT = {0.0F, 40.0F, 90.0F, 150.0F, 210.0F, 290.0F, 340.0F, 400.0F};
	/** After the opening, the lids part a little further over this long, to this (ticks, shut). */
	static final float SETTLE_TICKS = 600.0F, SETTLED = 0.32F;
	/** Drooping shut: every this long or so (ticks, the least and the spread), closing over this long, held, and opening again. */
	static final int DROOP_EVERY = 260, DROOP_SPREAD = 300, DROOP_CLOSE = 16, DROOP_HOLD = 40, DROOP_HOLD_SPREAD = 60, DROOP_OPEN = 40;
	/** How dim the world is as the eyes first open (0-1), and once they've settled. */
	static final float DIM_FIRST = 0.55F, DIM_SETTLED = 0.15F;
	/** Blurred this long after the eyes begin to open (ticks). */
	static final int GROGGY_TICKS = 600;
	/** Set down: the lids open from where they were over this long (ticks). */
	static final int END_TICKS = 40;
	/** No wake flutter for this long after a carry ends: the eyes are already open (ticks). */
	static final int AFTER_TICKS = 60;
	/** The head's turn with the mouse: degrees each way, up, down; the mouse's turn to degrees. */
	static final float TURN_YAW = 60.0F, TURN_PITCH_UP = 35.0F, TURN_PITCH_DOWN = 40.0F, TURN = 0.15F;
	/** Hung over the shoulder: the view looks back past the carrier and this far down (degrees); his steps bob it this much. */
	static final float HANG_PITCH = 40.0F, BOB = 2.5F;
	/** The lids: columns this wide (gui pixels), and their soft edge (share of the screen's height). */
	static final int COLUMN = 2;
	static final float SOFT = 0.08F;
	/** The line on the black: this big, wrapped at this share of the screen's width. */
	static final float LINE_SCALE = 1.5F, LINE_WIDTH = 0.6F;

	/** Ticks since the carry began, or -1 (not carried out cold). */
	private static int t = -1;
	/** The tick the eyes began to come round (the line fading), or -1. */
	private static int openAt = -1;
	/** Set down (not carried any more): the tick the lids began to open the rest of the way, or -1. */
	private static boolean ending;
	private static int endAt = -1;
	private static float endFrom;
	/** A droop: ticks into it (-1: none), how long it holds shut, and ticks to the next. */
	private static int droop = -1, droopHold, toDroop;
	/** How shut the eyes are, last tick and now (0-1), and the line's strength, last tick and now. */
	private static float lid = 1.0F, lidBefore = 1.0F, lineA = 1.0F, lineBefore = 1.0F;
	private static @Nullable String line;
	/** The head's turn from hanging (degrees). */
	private static float yaw, pitch;
	/** The view the player had before the carry, put back after it (null: it was first person). */
	private static @Nullable CameraType before;
	private static int sinceEnd = Integer.MAX_VALUE;

	private CarriedEyes() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(CarriedEyes::tick);
	}

	/** Whether the local player is carried by someone who isn't a player: a captor's shoulder, or carried in. */
	private static boolean carried(LocalPlayer player) {
		LivingEntity holder = Carry.holderOf(player);
		if (holder != null) {
			return !(holder instanceof Player);
		}
		return player.getVehicle() instanceof LivingEntity vehicle && !(vehicle instanceof Player);
	}

	/** Who carries the local player, if anyone ({@link Carry#holderOf}, or what they ride). */
	private static @Nullable Entity holder(LocalPlayer player) {
		LivingEntity holder = Carry.holderOf(player);
		return holder != null ? holder : player.getVehicle();
	}

	private static void tick(Minecraft minecraft) {
		if (sinceEnd < Integer.MAX_VALUE) {
			sinceEnd++;
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive()) {
			if (t >= 0) {
				stop(minecraft);
			}
			return;
		}
		boolean knocked = player.hasAttached(Downed.KNOCKED);
		boolean carried = carried(player);
		if (t < 0) {
			if (!knocked || !carried) {
				return;
			}
			begin(minecraft, player);
		}
		t++;
		lidBefore = lid;
		lineBefore = lineA;
		if (openAt < 0 && (!knocked || t >= LINE_MOST)) {
			openAt = t;
		}
		if (!carried && !ending) {
			ending = true;
		}
		if (ending && endAt < 0 && !knocked) {
			endAt = t;
			endFrom = lid;
		}
		if (endAt >= 0) {
			float k = Math.min(1.0F, (t - endAt) / (float) END_TICKS);
			lid = endFrom * (1.0F - k * k * (3.0F - 2.0F * k));
			if (t - endAt >= END_TICKS) {
				stop(minecraft);
				return;
			}
		} else {
			lid = opening(player);
		}
		lineA = openAt < 0 ? 1.0F : Math.max(0.0F, 1.0F - (t - openAt) / (float) LINE_FADE);
		if (openAt >= 0 && t - openAt == LINE_FADE) {
			player.level().playLocalSound(player, SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.5F, 0.75F);
		}
		com.jaymospowers.client.hud.HudZones.hideFor(100L);
	}

	private static void begin(Minecraft minecraft, LocalPlayer player) {
		t = 0;
		openAt = -1;
		ending = false;
		endAt = -1;
		droop = -1;
		toDroop = DROOP_EVERY;
		lid = lidBefore = 1.0F;
		lineA = lineBefore = 1.0F;
		yaw = 0.0F;
		pitch = 0.0F;
		line = player.getAttached(Mortality.WAKE_LINE);
		CameraType view = minecraft.options.getCameraType();
		before = view.isFirstPerson() || DownedOrbit.tookEyes() ? null : view;
		if (!view.isFirstPerson()) {
			minecraft.options.setCameraType(CameraType.FIRST_PERSON);
		}
	}

	private static void stop(Minecraft minecraft) {
		t = -1;
		openAt = -1;
		ending = false;
		endAt = -1;
		lid = lidBefore = 0.0F;
		sinceEnd = 0;
		if (before != null && minecraft.options.getCameraType().isFirstPerson()) {
			minecraft.options.setCameraType(before);
		}
		before = null;
	}

	/** How shut the eyes are this tick while they come round on the shoulder. */
	private static float opening(LocalPlayer player) {
		if (openAt < 0) {
			return 1.0F;
		}
		float s = t - openAt - LINE_FADE;
		if (s <= 0.0F) {
			return 1.0F;
		}
		if (s <= AT[AT.length - 1]) {
			for (int i = 1; i < AT.length; i++) {
				if (s <= AT[i]) {
					float k = (s - AT[i - 1]) / (AT[i] - AT[i - 1]);
					float eased = k * k * (3.0F - 2.0F * k);
					return SHUT[i - 1] + (SHUT[i] - SHUT[i - 1]) * eased;
				}
			}
		}
		float settled = Mth.lerp(Math.min(1.0F, (s - AT[AT.length - 1]) / SETTLE_TICKS), SHUT[SHUT.length - 1], SETTLED);
		return Math.max(settled, droop(player, settled));
	}

	/** Drooping shut now and then and opening again: how shut this tick (0 while not drooping). */
	private static float droop(LocalPlayer player, float settled) {
		if (droop < 0) {
			if (--toDroop <= 0) {
				droop = 0;
				droopHold = DROOP_HOLD + player.getRandom().nextInt(DROOP_HOLD_SPREAD);
			}
			return 0.0F;
		}
		droop++;
		float shut;
		if (droop <= DROOP_CLOSE) {
			float k = droop / (float) DROOP_CLOSE;
			shut = settled + (1.0F - settled) * k * k;
		} else if (droop <= DROOP_CLOSE + droopHold) {
			shut = 1.0F;
		} else {
			float k = Math.min(1.0F, (droop - DROOP_CLOSE - droopHold) / (float) DROOP_OPEN);
			shut = 1.0F - (1.0F - settled) * k * k * (3.0F - 2.0F * k);
			if (k >= 1.0F) {
				droop = -1;
				toDroop = DROOP_EVERY + player.getRandom().nextInt(DROOP_SPREAD);
			}
		}
		return shut;
	}

	// ---- what the rest asks -------------------------------------------------------------------------------------------

	/** Whether the local player is coming to on a carrier's shoulder (or being set down from one). */
	public static boolean active() {
		return t >= 0;
	}

	/** Whether a wake's flutter ({@link WakeEyes}) should be left out: the eyes are open already, or opening here. */
	static boolean holdsEyes() {
		return t >= 0 || sinceEnd <= AFTER_TICKS;
	}

	/** How shut the eyes are now (0-1): the darkness the sound and the rest follow. */
	static float darkness() {
		return lid;
	}

	/** The mouse's turn while carried ({@code DownedLookMixin}): the head turns a little, never the body. */
	public static void turn(double yawDelta, double pitchDelta) {
		yaw = Mth.clamp(yaw + (float) yawDelta * TURN, -TURN_YAW, TURN_YAW);
		pitch = Mth.clamp(pitch + (float) pitchDelta * TURN, -TURN_PITCH_UP, TURN_PITCH_DOWN);
	}

	/** The view's turn this frame, first person ({@code CarryCameraMixin}): {yaw, pitch}, or null to leave it. */
	public static float @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer player = minecraft.player;
		if (t < 0 || player == null || !minecraft.options.getCameraType().isFirstPerson()) {
			return null;
		}
		Entity holder = holder(player);
		if (!(holder instanceof LivingEntity carrier)) {
			return null;
		}
		// looking back past his back, down at the ground he's walked, his steps nodding the head
		float body = Mth.rotLerp(partialTicks, carrier.yBodyRotO, carrier.yBodyRot);
		float stride = Math.min(1.0F, carrier.walkAnimation.speed(partialTicks));
		float bob = Mth.sin(carrier.walkAnimation.position(partialTicks) * 0.6662F * 2.0F) * BOB * stride;
		return new float[] {body + 180.0F + yaw, Mth.clamp(HANG_PITCH + pitch + bob, -89.0F, 89.0F)};
	}

	/** Whether the local player rides a carrier ({@code WakeUp}'s carry in), for the struggle keys ({@code CarryClient}). */
	public static boolean ridden(LocalPlayer player) {
		return t >= 0 && Carry.holderOf(player) == null && player.getVehicle() instanceof LivingEntity vehicle && !(vehicle instanceof Player);
	}

	// ---- drawing (in place of the whole HUD, CarriedEyesHudMixin) ---------------------------------------------------------

	public static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float shut = Mth.lerp(partial, lidBefore, lid);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		if (shut >= 0.995F) {
			graphics.fill(0, 0, w, h, 0xFF000000);
		} else {
			float since = openAt < 0 ? 0.0F : t - openAt - LINE_FADE + partial;
			if (since < GROGGY_TICKS && endAt < 0 && minecraft.gui.screen() == null) {
				// (blurred at first; the game allows one blur a frame, and a screen over this has its own)
				try {
					graphics.blurBeforeThisStratum();
				} catch (IllegalStateException e) {
					// (something else blurred this frame)
				}
			}
			float dim = Mth.lerp(Math.min(1.0F, Math.max(0.0F, since) / (AT[AT.length - 1] + SETTLE_TICKS)), DIM_FIRST, DIM_SETTLED);
			if (endAt >= 0) {
				dim *= 1.0F - Math.min(1.0F, (t - endAt + partial) / END_TICKS);
			}
			if (dim > 0.0F) {
				graphics.fill(0, 0, w, h, Math.round(dim * 255.0F) << 24);
			}
			lids(graphics, shut);
		}
		float strength = Mth.lerp(partial, lineBefore, lineA);
		int alpha = Math.round(strength * 255.0F);
		if (line != null && alpha > 8) {
			Font font = minecraft.font;
			int width = Math.round(w * LINE_WIDTH / LINE_SCALE);
			java.util.List<FormattedCharSequence> rows = font.split(com.jaymospowers.core.wounds.Mortality.wakeText(minecraft.player, line), width);
			graphics.pose().pushMatrix();
			graphics.pose().translate(w / 2.0F, h / 2.0F - rows.size() * font.lineHeight * LINE_SCALE / 2.0F);
			graphics.pose().scale(LINE_SCALE, LINE_SCALE);
			for (int i = 0; i < rows.size(); i++) {
				graphics.centeredText(font, rows.get(i), 0, i * font.lineHeight, alpha << 24 | 0xD8D8D8);
			}
			graphics.pose().popMatrix();
		}
	}

	/**
	 * The lids, {@code shut} of the way closed: one down from the top and one up from the bottom, curved like eyelids (the
	 * gap widest in the middle, the corners closing first), soft at their edges. Wide open, the curve goes flat and away.
	 */
	private static void lids(GuiGraphicsExtractor graphics, float shut) {
		if (shut <= 0.0F) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		float half = h / 2.0F, open = 1.0F - shut, soft = h * SOFT;
		float flat = open * open * open * open;
		for (int x = 0; x < w; x += COLUMN) {
			float u = (x + COLUMN / 2.0F - w / 2.0F) / (w * 0.55F);
			float shape = 0.45F + 0.55F * (float) Math.sqrt(Math.max(0.0F, 1.0F - u * u));
			float gap = half * open * 1.35F * Mth.lerp(flat, shape, 1.0F);
			int lid = Math.round(half - gap);
			int x2 = Math.min(w, x + COLUMN);
			if (lid > 0) {
				graphics.fill(x, 0, x2, lid, 0xFF000000);
				graphics.fill(x, h - lid, x2, h, 0xFF000000);
			}
			int edge = Math.round(soft);
			if (lid + edge > 0) {
				int top = Math.max(0, lid);
				graphics.fillGradient(x, top, x2, Math.min(Math.round(half), lid + edge), 0xFF000000, 0x00000000);
				graphics.fillGradient(x, Math.max(Math.round(half), h - lid - edge), x2, h - top, 0x00000000, 0xFF000000);
			}
		}
	}
}
