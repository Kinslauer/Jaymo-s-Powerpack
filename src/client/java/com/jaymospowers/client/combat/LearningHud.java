package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.combat.Learning;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * A move being learnt, on screen (Andy's picks for the Within, 2026-12-14: no move names; a faint silhouette of the move
 * inside a small progress ring, at the left or right edge of the screen, never near the foe). Each time a sighting, a
 * block or a stop counts toward a move ({@link Learning.Progress}), its ring fades in at the right edge
 * ({@link HudZones#EDGE}, which the player can move with the rest of the HUD), fills to its new share, stays a few seconds
 * and fades out. Inside it the body stands as it does when that move's blow lands ({@link LearningFigure}). A move learnt
 * fills its ring in gold and shows a little longer. Up to {@link #MOST} rings show at once, newest kept.
 * <p>
 * Cost: nothing while no ring shows. A showing ring is a 40 by 40 grid worked out each frame and drawn as runs of
 * flat rectangles (a few dozen fills); each move's pose is read from its clip once.
 */
public final class LearningHud {
	/** Most rings at once. */
	static final int MOST = 3;
	/** The piece's size (gui pixels), the ring's outer radius and its width. */
	static final int SIZE = 40, RADIUS = 19, RING = 2;
	/** How the figure is drawn: gui pixels a model unit, and how far (degrees) it's turned from facing you (toward the middle). */
	static final float SCALE = 0.72F, VIEW_TURN = 35.0F;
	/** Ticks: fading in, filling to the new share, staying (learnt: longer), fading out. */
	static final int FADE_IN = 4, FILL = 8, STAY = 60, STAY_LEARNT = 90, FADE_OUT = 20;
	/** Colours: the plate inside the ring, the ring's empty part, its filled part (learning, waiting full, learnt), the figure. */
	static final int PLATE = HudStyle.PLATE_SOFT, TRACK = HudStyle.TRACK, FILLED = 0xD0E8DCB4, WAITING = 0xC0A8A8B8, LEARNT = HudStyle.GOLD,
		FIGURE = 0x70FFFFFF, FIGURE_LEARNT = 0xC0FFF0C0;
	private static final String ID = JaymosPowers.MOD_ID + ":learning_";

	private static final class Ring {
		final String key;
		float from, to;
		boolean learnt, full;
		LearningFigure.Pose pose;
		float changed, since;

		Ring(String key, float to, LearningFigure.Pose pose, float now) {
			this.key = key;
			this.from = this.to = to;
			this.pose = pose;
			this.changed = this.since = now;
		}

		float shown(float now) {
			float t = Mth.clamp((now - this.changed) / FILL, 0.0F, 1.0F);
			// eased in and out
			t = t * t * (3.0F - 2.0F * t);
			return Mth.lerp(t, this.from, this.to);
		}

		float alpha(float now) {
			float in = Mth.clamp((now - this.since) / FADE_IN, 0.0F, 1.0F);
			float stay = FILL + (this.learnt ? STAY_LEARNT : STAY);
			float out = 1.0F - Mth.clamp((now - this.changed - stay) / FADE_OUT, 0.0F, 1.0F);
			return Math.min(in, out);
		}
	}

	private static final List<Ring> RINGS = new ArrayList<>();
	/** Points last heard for each move this session (where its ring fills from). */
	private static final Map<String, Integer> HEARD = new HashMap<>();
	private static long ticks;
	/** The grid one ring is worked out on: 0 nothing, then {@link #PLATE_CELL} and on. */
	private static final byte[] CELLS = new byte[SIZE * SIZE];
	private static final byte PLATE_CELL = 1, TRACK_CELL = 2, FILL_CELL = 3, FIGURE_CELL = 4;

	private LearningHud() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Learning.Progress.TYPE, (payload, context) -> heard(payload));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			ticks++;
			if (!RINGS.isEmpty()) {
				RINGS.removeIf(ring -> ticks - ring.changed > FILL + (ring.learnt ? STAY_LEARNT : STAY) + FADE_OUT);
			}
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("move_learning"), LearningHud::draw);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			RINGS.clear();
			HEARD.clear();
			LearningFigure.forget();
		});
	}

	private static void heard(Learning.Progress progress) {
		float now = ticks;
		float share = Mth.clamp(progress.points() / (float) Learning.TO_LEARN, 0.0F, 1.0F);
		Integer before = HEARD.get(progress.key());
		if (progress.learnt()) {
			HEARD.remove(progress.key());
		} else {
			if (HEARD.size() > 256) {
				HEARD.clear();
			}
			HEARD.put(progress.key(), progress.points());
		}
		Ring ring = null;
		for (Ring each : RINGS) {
			if (each.key.equals(progress.key())) {
				ring = each;
			}
		}
		if (ring == null) {
			if (RINGS.size() >= MOST) {
				Ring oldest = RINGS.get(0);
				for (Ring each : RINGS) {
					if (each.changed < oldest.changed) {
						oldest = each;
					}
				}
				RINGS.remove(oldest);
			}
			float was = before != null ? before / (float) Learning.TO_LEARN : Math.max(0.0F, share - 1.0F / Learning.TO_LEARN);
			ring = new Ring(progress.key(), was, LearningFigure.of(progress.key(), progress.peak()), now);
			RINGS.add(ring);
		} else {
			float alpha = ring.alpha(now);
			ring.from = ring.shown(now);
			// (fading out: back in from where it was)
			ring.since = now - alpha * FADE_IN;
		}
		ring.to = share;
		ring.learnt = progress.learnt();
		ring.full = !progress.learnt() && progress.points() >= Learning.TO_LEARN;
		ring.changed = now;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (RINGS.isEmpty()) {
			// (rests where it would show, so the HUD arrange screen offers it before a move is ever seen)
			HudZones.rest(HudZones.EDGE, ID + 0, 0, SIZE, SIZE);
			return;
		}
		if (Minecraft.getInstance().player == null) {
			return;
		}
		float now = ticks + delta.getGameTimeDeltaPartialTick(false);
		for (int i = 0; i < RINGS.size(); i++) {
			Ring ring = RINGS.get(i);
			float alpha = ring.alpha(now);
			if (alpha <= 0.02F) {
				HudZones.rest(HudZones.EDGE, ID + i, i, SIZE, SIZE);
				continue;
			}
			int[] at = HudZones.place(HudZones.EDGE, ID + i, i, SIZE, SIZE);
			if (at != null) {
				ring(graphics, ring, at[0], at[1], ring.shown(now), alpha);
			}
		}
	}

	/** One ring at {@code x, y}: the plate, the ring filled to {@code share}, the figure inside, all faded by {@code alpha}. */
	private static void ring(GuiGraphicsExtractor graphics, Ring ring, int x, int y, float share, float alpha) {
		java.util.Arrays.fill(CELLS, (byte) 0);
		float c = (SIZE - 1) / 2.0F;
		float inner = RADIUS - RING;
		for (int py = 0; py < SIZE; py++) {
			for (int px = 0; px < SIZE; px++) {
				float dx = px - c, dy = py - c;
				float d = (float) Math.sqrt(dx * dx + dy * dy);
				if (d < inner) {
					CELLS[py * SIZE + px] = PLATE_CELL;
				} else if (d < RADIUS) {
					// clockwise from the top
					float turn = (float) (Math.atan2(dx, -dy) / (Math.PI * 2.0));
					if (turn < 0.0F) {
						turn += 1.0F;
					}
					CELLS[py * SIZE + px] = turn <= share ? FILL_CELL : TRACK_CELL;
				}
			}
		}
		figure(ring.pose, c, inner - 1.0F);
		int fill = ring.learnt ? LEARNT : ring.full ? WAITING : FILLED;
		int figure = ring.learnt ? FIGURE_LEARNT : FIGURE;
		int[] colours = {0, faded(PLATE, alpha), faded(TRACK, alpha), faded(fill, alpha), faded(over(figure, PLATE), alpha)};
		for (int py = 0; py < SIZE; py++) {
			int run = 0;
			while (run < SIZE) {
				byte cell = CELLS[py * SIZE + run];
				int end = run + 1;
				while (end < SIZE && CELLS[py * SIZE + end] == cell) {
					end++;
				}
				if (cell != 0) {
					graphics.fill(x + run, y + py, x + end, y + py + 1, colours[cell]);
				}
				run = end;
			}
		}
	}

	// ---- the figure ----------------------------------------------------------------------------------------------------------

	/** Marks the figure's cells: the body as the vanilla player model is built, turned by {@code pose}, inside {@code within} of the middle. */
	private static void figure(LearningFigure.Pose pose, float c, float within) {
		// model units from the waist, y down, front toward -z
		float[] neck = turn(pose.torso(), 0.0F, -12.0F, 0.0F);
		float[] rightShoulder = turn(pose.torso(), -5.0F, -10.0F, 0.0F), leftShoulder = turn(pose.torso(), 5.0F, -10.0F, 0.0F);
		float[] head = add(neck, turn(pose.torso(), turn(pose.head(), 0.0F, -4.0F, 0.0F)));
		float[] rightHand = add(rightShoulder, turn(pose.torso(), turn(pose.rightArm(), 0.0F, 10.0F, 0.0F)));
		float[] leftHand = add(leftShoulder, turn(pose.torso(), turn(pose.leftArm(), 0.0F, 10.0F, 0.0F)));
		float[] rightHip = {-2.0F, 0.0F, 0.0F}, leftHip = {2.0F, 0.0F, 0.0F};
		float[] rightFoot = add(rightHip, turn(pose.rightLeg(), 0.0F, 12.0F, 0.0F)), leftFoot = add(leftHip, turn(pose.leftLeg(), 0.0F, 12.0F, 0.0F));
		// the middle of the figure (head top to feet) sits in the middle of the ring
		float lift = 4.0F;
		limb(new float[3], neck, 3.4F, c, lift, within);
		limb(rightShoulder, leftShoulder, 2.2F, c, lift, within);
		limb(rightShoulder, rightHand, 2.0F, c, lift, within);
		limb(leftShoulder, leftHand, 2.0F, c, lift, within);
		limb(rightHip, rightFoot, 2.2F, c, lift, within);
		limb(leftHip, leftFoot, 2.2F, c, lift, within);
		limb(rightHip, leftHip, 2.2F, c, lift, within);
		limb(head, head, 5.6F, c, lift, within);
		if (pose.weapon()) {
			// a held weapon points on from the hand as the arm's front does
			float[] tip = add(rightHand, turn(pose.torso(), turn(pose.rightArm(), 0.0F, 1.0F, -12.0F)));
			limb(rightHand, tip, 1.2F, c, lift, within);
		}
	}

	/** Marks a thick line from {@code a} to {@code b} (model units), seen from a little to the figure's right. */
	private static void limb(float[] a, float[] b, float thick, float c, float lift, float within) {
		float ax = screenX(a), ay = (a[1] + lift) * SCALE, bx = screenX(b), by = (b[1] + lift) * SCALE;
		float r = thick * SCALE * 0.5F + 0.5F;
		int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(bx - ax), Math.abs(by - ay))));
		for (int i = 0; i <= steps; i++) {
			float t = i / (float) steps;
			float px = c + Mth.lerp(t, ax, bx), py = c + Mth.lerp(t, ay, by);
			for (int gy = (int) Math.floor(py - r); gy <= (int) Math.ceil(py + r); gy++) {
				for (int gx = (int) Math.floor(px - r); gx <= (int) Math.ceil(px + r); gx++) {
					if (gx < 0 || gy < 0 || gx >= SIZE || gy >= SIZE) {
						continue;
					}
					float dx = gx - px, dy = gy - py, ox = gx - c, oy = gy - c;
					if (dx * dx + dy * dy <= r * r && ox * ox + oy * oy < within * within) {
						CELLS[gy * SIZE + gx] = FIGURE_CELL;
					}
				}
			}
		}
	}

	private static float screenX(float[] p) {
		float turn = VIEW_TURN * Mth.DEG_TO_RAD;
		return (p[0] * Mth.cos(turn) + p[2] * Mth.sin(turn)) * SCALE;
	}

	/** {@code (x, y, z)} turned as a vanilla model part turns its own: about x, then y, then z. */
	private static float[] turn(float[] by, float x, float y, float z) {
		float cx = Mth.cos(by[0]), sx = Mth.sin(by[0]);
		float y1 = y * cx - z * sx, z1 = y * sx + z * cx;
		float cy = Mth.cos(by[1]), sy = Mth.sin(by[1]);
		float x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
		float cz = Mth.cos(by[2]), sz = Mth.sin(by[2]);
		return new float[] {x2 * cz - y1 * sz, x2 * sz + y1 * cz, z2};
	}

	private static float[] turn(float[] by, float[] v) {
		return turn(by, v[0], v[1], v[2]);
	}

	private static float[] add(float[] a, float[] b) {
		return new float[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	// ---- colours ---------------------------------------------------------------------------------------------------------

	/** {@code argb} with its alpha times {@code alpha}. */
	private static int faded(int argb, float alpha) {
		int a = Math.round((argb >>> 24) * Mth.clamp(alpha, 0.0F, 1.0F));
		return a << 24 | argb & 0xFFFFFF;
	}

	/** {@code top} laid over {@code under}, as one colour (the figure's cells take the plate's place). */
	private static int over(int top, int under) {
		float ta = (top >>> 24) / 255.0F, ua = (under >>> 24) / 255.0F;
		float a = ta + ua * (1.0F - ta);
		if (a <= 0.0F) {
			return 0;
		}
		int[] out = new int[3];
		for (int i = 0; i < 3; i++) {
			int shift = 16 - i * 8;
			float t = (top >> shift & 0xFF) * ta, u = (under >> shift & 0xFF) * ua * (1.0F - ta);
			out[i] = Math.round((t + u) / a);
		}
		return Math.round(a * 255.0F) << 24 | out[0] << 16 | out[1] << 8 | out[2];
	}
}
