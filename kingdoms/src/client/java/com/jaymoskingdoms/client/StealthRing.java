package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Noticers;
import com.jaymoskingdoms.Pickpocket;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Senses;
import com.jaymoskingdoms.client.hud.HudZones;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The crouch overlay (Andy, 2026-12-22: "can our crouch display an overlay showing the enemy directions", after
 * KenshiCraft's, whose idea it is; drawn from scratch): a faint ring round the crosshair with an arc on it for each one
 * who could spot you ({@link Noticers.Seen}), pointing their way: ahead at the top, behind at the bottom.
 * <ul>
 * <li><b>When</b> (c1, "crouch not sneak, gets stronger if you stop to kneel"): in Jaymo's Powers' low crouch, or prone.
 * Soft ({@link #SOFT}) while you move, full strength once you stop (on one knee, or lying still). Standing or in a plain
 * sneak it comes up for {@link #ALERT_TICKS} each time someone starts noticing you or spots you.</li>
 * <li><b>Colour</b> (c3): dim grey, could spot you but hasn't noticed; white filling to amber, noticing; red, spotted you;
 * a broken amber arc, searching. With Colour-blind colours on, amber is sky blue and red is violet (c7). A red arc blinks
 * just after you're spotted, only with Flashes on Full.</li>
 * <li><b>Shape</b> (c4): longer the nearer they are ({@link #FAR_SPAN} to {@link #NEAR_SPAN} degrees); a notch on the outer
 * edge when they're {@link #LEVELS} blocks or more above you, on the inner edge when below.</li>
 * <li><b>Size</b> (c2, c7, c8): {@link StealthHudSettings}, never so wide that it runs into the eye at the top; the arcs
 * thicken with Powers' Blow warning size.</li>
 * <li><b>The line</b> (c6) under the crosshair while you kneel: what the keenest of them makes of you, and a thin bar
 * filling as they come to notice you.</li>
 * <li><b>A lift's odds</b> (x2): crouched and set to pick someone's pocket, the chance they feel it
 * ({@link Pickpocket.Odds}), under that line.</li>
 * </ul>
 * Stalking beasts you can't feel are never sent (c5), so nothing here gives them away.
 */
final class StealthRing {
	/** The ring's strength in the low crouch while you move (full once you kneel). */
	static final float SOFT = 0.6F;
	/** Fading in and out (a quarter second), and between soft and full, a tick. */
	private static final float FADE = 0.2F, FIRM = 0.1F;
	/** Standing, how long (ticks) it stays up after someone starts noticing you. */
	static final int ALERT_TICKS = 60;
	/** Moving less than this a tick (blocks, across the ground), for this many ticks, is stopped: Powers' {@code Kneel}'s own rule. */
	private static final double STILL = 0.03;
	private static final int KNEEL_AFTER = 8;
	/** An arc's length (degrees) at {@link #FAR} blocks and beyond, and at {@link #NEAR} and closer (an eighth of the ring). */
	static final float FAR_SPAN = 6.0F, NEAR_SPAN = 45.0F;
	static final double FAR = 40.0, NEAR = 4.0;
	/** This many blocks above or below you and an arc has its notch. */
	static final double LEVELS = 4.0;
	/** Arcs are drawn in straight pieces this long (degrees). */
	private static final float PIECE = 3.0F;
	/** The ring is drawn in quarter pixels, so its curve is smooth. */
	private static final int FINE = 4;
	/** The faint ring's own strength, and that of an arc that hasn't noticed you. */
	private static final float RING_ALPHA = 0.14F, WATCHING_ALPHA = 0.6F;
	/** A red arc's blink just after you're spotted: half a beat (ticks), and how far it dims. */
	private static final int BLINK = 5;
	private static final float BLINK_DIM = 0.35F;
	static final int GREY = 0xA8A8A8, WHITE = 0xF0F0F0, AMBER = 0xE0A030, RED = 0xD04030, CB_RED = 0x9B59FF;
	/** The line's bar. */
	private static final int LINE_BAR = 60, LINE_BAR_H = 2;

	private static boolean low;
	private static float shown, lastShown, strength = SOFT, lastStrength = SOFT;
	private static int alertLeft, stillFor, ticks;
	/** Whose pocket a lift would go in (-1: nobody's), and the chance they'd feel it (percent). */
	private static int oddsMark = -1, oddsPercent;

	private static @Nullable MethodHandle cueScale, tamed;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				MethodHandles.Lookup lookup = MethodHandles.publicLookup();
				cueScale = lookup.findStatic(Class.forName("com.jaymospowers.client.combat.CueSize"), "scale", MethodType.methodType(float.class));
				tamed = lookup.findStatic(Class.forName("com.jaymospowers.client.FlashSettings"), "tamed", MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				// an older Powers: the usual size, and the blink as at Full
			}
		}
	}

	private StealthRing() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Pickpocket.Odds.TYPE, (payload, context) -> context.client().execute(() -> {
			oddsMark = payload.markId();
			oddsPercent = payload.percent();
		}));
	}

	static void clear() {
		low = false;
		shown = lastShown = 0.0F;
		strength = lastStrength = SOFT;
		alertLeft = stillFor = 0;
		oddsMark = -1;
	}

	/** Someone has just started noticing you, or spotted you. */
	static void alert() {
		alertLeft = ALERT_TICKS;
	}

	/** Whether you're down in the low crouch or prone, where the stealth HUD shows in full. */
	static boolean low() {
		return low;
	}

	/** How far the ring is up (0 to 1, eased): the small ticks under the eye give way to it. */
	static float shown(float partial) {
		return Mth.lerp(partial, lastShown, shown);
	}

	static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer me = minecraft.player;
		low = me != null && me.isAlive() && !me.isCreative() && !me.isSpectator()
			&& (PowersCompat.prone(me) || me.isShiftKeyDown() && PowersCompat.lowStance(me));
		double dx = me == null ? 0.0 : me.getX() - me.xo, dz = me == null ? 0.0 : me.getZ() - me.zo;
		stillFor = low && me.onGround() && dx * dx + dz * dz < STILL * STILL ? stillFor + 1 : 0;
		if (alertLeft > 0) {
			alertLeft--;
		}
		lastShown = shown;
		boolean up = StealthHudSettings.ring() && (low || alertLeft > 0);
		shown = up ? Math.min(1.0F, shown + FADE) : Math.max(0.0F, shown - FADE);
		lastStrength = strength;
		// (a warning on your feet is at full strength; fading out, it keeps the strength it had)
		if (up) {
			float to = !low || stillFor >= KNEEL_AFTER ? 1.0F : SOFT;
			strength += Mth.clamp(to - strength, -FIRM, FIRM);
		}
	}

	/** An arc's (or tick's) colour (RGB) for a noticer's state and fill (0 to 1), as this player sees colours. */
	static int colour(int state, float fill) {
		boolean blind = ColourBlind.on();
		int amber = blind ? ColourBlind.SKY : AMBER;
		return switch (state) {
			case Senses.SPOTTED -> blind ? CB_RED : RED;
			case Senses.SEARCHING -> amber;
			case Senses.WATCHING -> GREY;
			default -> ARGB.srgbLerp(fill, WHITE, amber);
		};
	}

	/**
	 * The ring and its arcs, at most {@code room} pixels in radius (clear of the eye), as visible as {@code clear} (the
	 * zoom's fade); {@code blinking}: just spotted.
	 */
	static void ring(GuiGraphicsExtractor graphics, Minecraft minecraft, int[] ids, byte[] states, byte[] fills, float room, float clear,
		boolean blinking, float partial) {
		float a = shown(partial) * Mth.lerp(partial, lastStrength, strength) * clear;
		if (a <= 0.01F || minecraft.level == null || minecraft.player == null) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight(), size = StealthHudSettings.ringSize();
		float least = h * StealthHudSettings.RADIUS[StealthHudSettings.SMALL];
		float radius = Math.max(least, Math.min(room, h * StealthHudSettings.RADIUS[size]));
		float thick = StealthHudSettings.THICK[size] * cueScale();
		graphics.pose().pushMatrix();
		graphics.pose().translate(w / 2.0F, h / 2.0F);
		for (float at = 0.0F; at < 360.0F; at += PIECE) {
			piece(graphics, at, PIECE, radius, 1.0F, ARGB.color(a * RING_ALPHA, WHITE));
		}
		Vec3 eye = minecraft.player.getPosition(partial);
		float yaw = minecraft.player.getViewYRot(partial);
		// (the list has the keenest first: drawn last, on top)
		for (int i = ids.length - 1; i >= 0; i--) {
			Entity e = minecraft.level.getEntity(ids[i]);
			if (e != null) {
				Vec3 to = e.getPosition(partial).subtract(eye);
				float bearing = Mth.wrapDegrees((float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F - yaw);
				float fill = Mth.clamp(fills[i] / (float)Senses.FILL_STEPS, 0.0F, 1.0F);
				arc(graphics, bearing, to, radius, thick, states[i], fill, a, blinking);
			}
		}
		graphics.pose().popMatrix();
	}

	private static void arc(GuiGraphicsExtractor graphics, float bearing, Vec3 to, float radius, float thick, int state, float fill, float a,
		boolean blinking) {
		float near = (float)Mth.clamp((FAR - to.length()) / (FAR - NEAR), 0.0, 1.0);
		float span = Mth.lerp(near, FAR_SPAN, NEAR_SPAN);
		float alpha = state == Senses.WATCHING ? a * WATCHING_ALPHA : a;
		if (state == Senses.SPOTTED && blinking && !tamed() && ticks / BLINK % 2 == 1) {
			alpha *= BLINK_DIM;
		}
		int colour = ARGB.color(alpha, colour(state, fill));
		int pieces = Math.max(2, Math.round(span / PIECE));
		if (state == Senses.SEARCHING) {
			// (broken: every other piece, an odd number so both ends are drawn)
			pieces = Math.max(3, pieces | 1);
		}
		float each = span / pieces;
		for (int i = 0; i < pieces; i++) {
			if (state != Senses.SEARCHING || i % 2 == 0) {
				piece(graphics, bearing - span / 2.0F + (i + 0.5F) * each, each, radius, thick, colour);
			}
		}
		if (Math.abs(to.y) >= LEVELS) {
			notch(graphics, bearing, radius, thick, to.y > 0.0, colour);
		}
	}

	/** A straight piece of the ring {@code degrees} long, its middle at {@code at} degrees (0 up, clockwise). */
	private static void piece(GuiGraphicsExtractor graphics, float at, float degrees, float radius, float thick, int colour) {
		int half = Math.max(1, Math.round((float)Math.tan(degrees * Mth.DEG_TO_RAD / 2.0F) * radius * FINE));
		int inner = Math.round((radius - thick / 2.0F) * FINE), outer = Math.max(inner + 1, Math.round((radius + thick / 2.0F) * FINE));
		graphics.pose().pushMatrix();
		graphics.pose().rotate(at * Mth.DEG_TO_RAD);
		graphics.pose().scale(1.0F / FINE, 1.0F / FINE);
		graphics.fill(-half, -outer, half, -inner, colour);
		graphics.pose().popMatrix();
	}

	/** A small wedge on the arc's outer edge ({@code above}: they're over you) or its inner edge, pointing away from it. */
	private static void notch(GuiGraphicsExtractor graphics, float at, float radius, float thick, boolean above, int colour) {
		int rows = Math.max(3, Math.round(thick));
		graphics.pose().pushMatrix();
		graphics.pose().rotate(at * Mth.DEG_TO_RAD);
		graphics.pose().scale(1.0F / FINE, 1.0F / FINE);
		int edge = Math.round((above ? radius + thick / 2.0F : radius - thick / 2.0F) * FINE);
		for (int i = 0; i < rows; i++) {
			int half = (rows - i) * FINE;
			int from = above ? -edge - (i + 1) * FINE : -edge + i * FINE;
			graphics.fill(-half, from, half, from + FINE, colour);
		}
		graphics.pose().popMatrix();
	}

	/** The line under the crosshair while you kneel, and a lift's odds; {@code keenest}: the state to tell, {@code fill} 0 to 1. */
	static void lines(GuiGraphicsExtractor graphics, Minecraft minecraft, int keenest, float fill, float clear, float partial) {
		float firm = Mth.clamp((Mth.lerp(partial, lastStrength, strength) - SOFT) / (1.0F - SOFT), 0.0F, 1.0F);
		float a = low ? shown(partial) * firm * clear : 0.0F;
		if (a > 0.05F) {
			Component word = Component.translatable("hud.jaymoskingdoms.stealth.line." + switch (keenest) {
				case Senses.SPOTTED -> "spotted";
				case Senses.SEARCHING -> "searching";
				case Senses.NOTICING -> "noticing";
				case Senses.WATCHING -> "watching";
				default -> "hidden";
			});
			int textW = minecraft.font.width(word), w = Math.max(textW, LINE_BAR);
			int[] at = HudZones.place(HudZones.BELOW, "jaymoskingdoms:stealth_line", 12, w, 9 + 1 + LINE_BAR_H);
			if (at != null) {
				int rgb = keenest == Senses.IDLE ? WHITE : colour(keenest, fill);
				graphics.text(minecraft.font, word, at[0] + (w - textW) / 2, at[1], ARGB.color(a, rgb), true);
				int x = at[0] + (w - LINE_BAR) / 2, y = at[1] + 10;
				graphics.fill(x, y, x + LINE_BAR, y + LINE_BAR_H, ARGB.color(a * 0.5F, 0));
				int full = keenest == Senses.SPOTTED ? LINE_BAR : keenest == Senses.NOTICING ? Math.round(LINE_BAR * fill) : 0;
				if (full > 0) {
					graphics.fill(x, y, x + full, y + LINE_BAR_H, ARGB.color(a, rgb));
				}
			}
		}
		if (oddsMark >= 0 && clear > 0.05F && minecraft.player != null && minecraft.player.isShiftKeyDown()) {
			Component odds = oddsPercent <= 0 ? Component.translatable("hud.jaymoskingdoms.stealth.lift.none")
				: Component.translatable("hud.jaymoskingdoms.stealth.lift", oddsPercent);
			int w = minecraft.font.width(odds);
			int[] at = HudZones.place(HudZones.BELOW, "jaymoskingdoms:lift_odds", 13, w, 9);
			if (at != null) {
				graphics.text(minecraft.font, odds, at[0], at[1], ARGB.color(clear, WHITE), true);
			}
		}
	}

	/** Powers' Blow warning size (1, 1.5 or 2). */
	private static float cueScale() {
		if (cueScale == null) {
			return 1.0F;
		}
		try {
			return (float)cueScale.invokeExact();
		} catch (Throwable e) {
			return 1.0F;
		}
	}

	/** Whether Powers' Flashes setting is Soft or Off: nothing blinks. */
	private static boolean tamed() {
		if (tamed == null) {
			return false;
		}
		try {
			return (boolean)tamed.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}
}
