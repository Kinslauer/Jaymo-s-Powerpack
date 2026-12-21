package com.jaymospowers.client.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Pain;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * (0.14.5) Wounds phase 5 on your own screen: the edges darken and slowly throb while your head or body is low and the
 * pain isn't dulled ({@link Pain#dulled}); a red edge flashes as any part drops ({@link WoundsHud} spots it), brightest on
 * the side the blow came from (Andy's AAA polish tips, 2026-12-02: "a brightening edge indicator on the side of the screen
 * where the attack is coming from" in place of a flash all round; {@code HitWeightClient#hitSide}); and with
 * head or body nearly gone, while still on your feet, your heart pounds (faster the worse it gets) with a faint red
 * pulse in time. Nothing in creative or spectator.
 */
public final class PainHud {
	/**
	 * Head or body below this fraction hurts: the dark edges. Andy (2026-12-21, downed by a froglin in a couple of blows with
	 * nothing but the red hit edge first; his pick "a clearer warning before you're downed"): the warnings start earlier, the
	 * edges and the grey ({@code HurtGrey}) with a little under half left, the heartbeat from under a third.
	 */
	static final float PAIN_FROM = 0.45F;
	/** Head or body below this fraction is critical: the heartbeat. */
	static final float CRITICAL_FROM = 0.3F;
	/** The pain's edges: colour (RGB), how thick at most (0-255, at nothing left), how wide (a fraction of the screen's height), and how fast they throb. */
	static final int PAIN = 0x000000, PAIN_ALPHA = 0xB0;
	static final float PAIN_EDGE = 0.22F, PAIN_THROB = 0.07F;
	/** A hit's red edge: how long (ticks), its colour, how thick at most, and its strength (a small drop, plus this per whole part lost). */
	static final int HIT_FLASH_TICKS = 6, HIT = 0xB01010, HIT_ALPHA = 0xC0;
	static final float HIT_MIN = 0.35F, HIT_PER_DROP = 2.0F;
	/**
	 * A hit from one side: the rest of the frame keeps this share of the flash, the side it came from is this much deeper
	 * and brighter, with a hot core ({@link #HIT_CORE}) this share of the edge's depth.
	 */
	static final float HIT_ELSEWHERE = 0.25F, HIT_SIDE_DEPTH = 1.3F, HIT_SIDE_BOOST = 1.25F, HIT_CORE_DEPTH = 0.35F;
	static final int HIT_CORE = 0xFF6A48;
	/** Critical: a heartbeat every this many ticks (at the threshold, and at nothing left), how loud and how deep. */
	static final int BEAT_SLOW = 18, BEAT_FAST = 11;
	static final float BEAT_VOLUME = 0.6F, BEAT_PITCH = 0.85F;
	/** Critical: the red pulse with each beat, its thickness and how long it fades (ticks). */
	static final int BEAT_ALPHA = 0x50, BEAT_FADE_TICKS = 7;
	/** Just joined (ticks): a drop from "whole" to what was saved isn't a hit. */
	static final int JOIN_GRACE = 20;
	/**
	 * (Survival picks, lso-thresholds) A head at {@code PartStrain.LOW} or less aches: a pale haze over the view that swells
	 * and ebbs with the throb (our own headache, held off by a painkiller like the rest). Its colour, how thick at the
	 * swell (0-255), and how fast it throbs.
	 */
	static final int HEADACHE = 0xE8E0D8, HEADACHE_ALPHA = 0x70;
	static final float HEADACHE_THROB = 0.12F;

	private static int ticks;
	private static int hitTicks;
	private static float hitStrength;
	/** Ticks since the last heartbeat (counting up), and until the next. */
	private static int sinceBeat = Integer.MAX_VALUE / 2, toBeat;

	private PainHud() {
	}

	/** From {@link WoundsHud#init}. */
	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(PainHud::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("pain_hud"), PainHud::render);
	}

	/** From {@link WoundsHud}: a part dropped by {@code drop} (a fraction of the part) this tick. */
	static void hit(float drop) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || player.tickCount < JOIN_GRACE) {
			return;
		}
		float strength = Mth.clamp(HIT_MIN + drop * HIT_PER_DROP, 0.0F, 1.0F);
		hitStrength = hitTicks > 0 ? Math.max(hitStrength, strength) : strength;
		hitTicks = HIT_FLASH_TICKS;
	}

	/** Whether {@code player}'s screen shows any of this (alive, and not in creative or spectator). */
	private static boolean shown(LocalPlayer player) {
		return player.isAlive() && !player.isCreative() && !player.isSpectator();
	}

	/** The lower of head and body (0-1). */
	private static float vital() {
		return Math.min(WoundsHud.part(0), WoundsHud.part(1));
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		if (hitTicks > 0) {
			hitTicks--;
		}
		if (sinceBeat < Integer.MAX_VALUE / 2) {
			sinceBeat++;
		}
		LocalPlayer player = minecraft.player;
		float vital = vital();
		if (player == null || !shown(player) || vital >= CRITICAL_FROM || Downed.isDowned(player)) {
			// (downed: DownedHud's own slow heartbeat takes over once passed out)
			toBeat = 0;
			return;
		}
		if (--toBeat > 0) {
			return;
		}
		player.level().playLocalSound(player, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, BEAT_VOLUME, BEAT_PITCH);
		sinceBeat = 0;
		float worse = Mth.clamp(1.0F - vital / CRITICAL_FROM, 0.0F, 1.0F);
		toBeat = Math.round(Mth.lerp(worse, BEAT_SLOW, BEAT_FAST));
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !shown(player)) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		int edge = Math.max(24, (int) (h * PAIN_EDGE));
		float vital = vital();
		if (vital < PAIN_FROM && !Pain.dulled(player)) {
			float how = Mth.clamp(1.0F - vital / PAIN_FROM, 0.0F, 1.0F);
			// the game's Darkness Effect slider calms the throb to a steady edge (Andy's accessibility picks, 2026-12-19)
			float throb = 0.7F + 0.3F * Mth.lerp(com.jaymospowers.client.MotionSettings.darknessPulse(), 0.5F, Mth.sin(ticks * PAIN_THROB));
			edges(graphics, w, h, (int) (edge * (0.6F + 0.4F * how)), (int) (PAIN_ALPHA * how * throb), PAIN);
		}
		if (vital < CRITICAL_FROM && !Downed.isDowned(player) && sinceBeat < BEAT_FADE_TICKS) {
			edges(graphics, w, h, edge, BEAT_ALPHA * (BEAT_FADE_TICKS - sinceBeat) / BEAT_FADE_TICKS, HIT);
		}
		if (hitTicks > 0) {
			int alpha = (int) (HIT_ALPHA * hitStrength * hitTicks / (float) HIT_FLASH_TICKS);
			Float side = com.jaymospowers.client.combat.HitWeightClient.hitSide();
			if (side == null) {
				edges(graphics, w, h, edge, alpha, HIT);
			} else {
				sided(graphics, w, h, edge, alpha, side);
			}
		}
		float head = WoundsHud.part(0);
		if (head <= com.jaymospowers.core.wounds.PartStrain.LOW && !Pain.dulled(player) && !Downed.isDowned(player)) {
			float swell = 0.5F + 0.5F * Mth.sin(ticks * HEADACHE_THROB);
			// a steady faint ache at Distortion Effects 0 (Andy's accessibility picks, 2026-12-19)
			int alpha = (int) (HEADACHE_ALPHA * com.jaymospowers.client.MotionSettings.telling(swell * swell));
			graphics.fill(0, 0, w, h, alpha << 24 | HEADACHE);
			edges(graphics, w, h, edge, alpha, HEADACHE);
		}
	}

	/**
	 * A hit's flash from one side ({@code side}: degrees round from straight ahead, + to the right): a faint frame all
	 * round, and the edge it came from (top for ahead, bottom for behind, the sides for the sides, shared between two for
	 * a blow at a slant) deeper and brighter, with a hot core along the very edge.
	 */
	private static void sided(GuiGraphicsExtractor graphics, int w, int h, int edge, int alpha, float side) {
		edges(graphics, w, h, edge, (int) (alpha * HIT_ELSEWHERE), HIT);
		float rad = side * Mth.DEG_TO_RAD;
		float right = Math.max(0.0F, Mth.sin(rad)), left = Math.max(0.0F, -Mth.sin(rad));
		float ahead = Math.max(0.0F, Mth.cos(rad)), behind = Math.max(0.0F, -Mth.cos(rad));
		int deep = (int) (edge * HIT_SIDE_DEPTH), core = Math.max(4, (int) (edge * HIT_CORE_DEPTH));
		for (int pass = 0; pass < 2; pass++) {
			int depth = pass == 0 ? deep : core, colour = pass == 0 ? HIT : HIT_CORE;
			float boost = pass == 0 ? HIT_SIDE_BOOST : 1.0F;
			band(graphics, w, h, depth, (int) (alpha * boost * ahead), colour, 0);
			band(graphics, w, h, depth, (int) (alpha * boost * behind), colour, 1);
			band(graphics, w, h, depth, (int) (alpha * boost * left), colour, 2);
			band(graphics, w, h, depth, (int) (alpha * boost * right), colour, 3);
		}
	}

	/** One edge's soft band ({@code which}: 0 top, 1 bottom, 2 left, 3 right), {@code alpha} at the very edge. */
	private static void band(GuiGraphicsExtractor graphics, int w, int h, int depth, int alpha, int colour, int which) {
		alpha = Mth.clamp(alpha, 0, 255);
		if (alpha <= 0) {
			return;
		}
		int solid = alpha << 24 | colour;
		switch (which) {
			case 0 -> graphics.fillGradient(0, 0, w, depth, solid, colour);
			case 1 -> graphics.fillGradient(0, h - depth, w, h, colour, solid);
			default -> {
				for (int i = 0; i < depth; i++) {
					int a = (int) (alpha * (1.0F - i / (float) depth) * 0.8F);
					if (a <= 0) {
						break;
					}
					int x = which == 2 ? i : w - i - 1;
					graphics.fill(x, 0, x + 1, h, a << 24 | colour);
				}
			}
		}
	}

	/** A soft frame of {@code colour} closing in from the edges, {@code alpha} thick at the very edge (as Resonance's hush draws its own). */
	private static void edges(GuiGraphicsExtractor graphics, int w, int h, int edge, int alpha, int colour) {
		alpha = Mth.clamp(alpha, 0, 255);
		if (alpha <= 0) {
			return;
		}
		int solid = alpha << 24 | colour;
		graphics.fillGradient(0, 0, w, edge, solid, colour);
		graphics.fillGradient(0, h - edge, w, h, colour, solid);
		// (the sides fade a pixel at a time, as smooth as the top and bottom: wider bands showed as red steps)
		for (int i = 0; i < edge; i++) {
			int a = (int) (alpha * (1.0F - i / (float) edge) * 0.8F);
			if (a <= 0) {
				break;
			}
			graphics.fill(i, 0, i + 1, h, a << 24 | colour);
			graphics.fill(w - i - 1, 0, w - i, h, a << 24 | colour);
		}
	}
}
