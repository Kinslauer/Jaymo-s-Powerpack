package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Splats;
import com.jaymospowers.client.hud.HudZones;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Ink in the face (Andy's pick, 2026-12-18: "a player hit in the head sees ink blots for a few seconds"): an ink sac
 * or glow ink thrown into your head ({@link Splats#INKED}) blots your view with a few dark splats (the blood screen's
 * splat pictures, tinted ink-black), which hold a couple of seconds and fade. It isn't blood: the blood settings don't
 * touch it. Nothing in spectator, and all of it goes when you die.
 */
public final class InkScreen {
	/** How many blots one hit throws, give or take one; how long each holds, give or take; its fade (ticks). */
	static final int BLOTS = 4, HOLD = 50, HOLD_SPREAD = 30, FADE = 30;
	/** Its size (a share of the screen's height), smallest and biggest, and its strength at most. */
	static final float SIZE_SMALL = 0.3F, SIZE_BIG = 0.55F, MAX_ALPHA = 0.9F;
	/** The ink's colour. */
	static final int INK = 0x0C0C12;
	private static final int PICTURES = 5;
	private static final Identifier[] TEXTURES = new Identifier[PICTURES];

	static {
		for (int i = 0; i < PICTURES; i++) {
			TEXTURES[i] = JaymosPowers.id("textures/gui/blood/screen_splat_" + (i + 1) + ".png");
		}
	}

	private record Blot(float x, float y, float size, int picture, float turn, long born, int hold) {
	}

	private static final List<Blot> BLOTS_UP = new ArrayList<>();
	private static final RandomSource RANDOM = RandomSource.create();
	private static long now;
	/** The last ink hit seen (game time), so each is blotted once. */
	private static long seen = Long.MIN_VALUE;

	private InkScreen() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(InkScreen::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BLOTS_UP.clear();
			seen = Long.MIN_VALUE;
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("ink_screen"), InkScreen::draw);
	}

	private static void tick(Minecraft minecraft) {
		now++;
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive() || player.isSpectator()) {
			BLOTS_UP.clear();
			return;
		}
		Long inked = player.getAttached(Splats.INKED);
		if (inked != null && inked != seen) {
			boolean fresh = seen != Long.MIN_VALUE || minecraft.level != null && minecraft.level.getGameTime() - inked < 40L;
			seen = inked;
			if (fresh) {
				int count = BLOTS - 1 + RANDOM.nextInt(3);
				for (int i = 0; i < count; i++) {
					BLOTS_UP.add(new Blot(0.15F + RANDOM.nextFloat() * 0.7F, 0.15F + RANDOM.nextFloat() * 0.6F,
						Mth.lerp(RANDOM.nextFloat(), SIZE_SMALL, SIZE_BIG), RANDOM.nextInt(PICTURES), RANDOM.nextFloat() * Mth.TWO_PI, now,
						HOLD + RANDOM.nextInt(HOLD_SPREAD + 1)));
				}
			}
		}
		BLOTS_UP.removeIf(blot -> now - blot.born() > blot.hold() + FADE);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (BLOTS_UP.isEmpty() || HudZones.hidden()) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		for (Blot blot : BLOTS_UP) {
			float age = now - blot.born() + partial;
			float fade = Mth.clamp((blot.hold() + FADE - age) / FADE, 0.0F, 1.0F);
			float alpha = MAX_ALPHA * fade * Mth.clamp(age / 1.5F, 0.0F, 1.0F);
			if (alpha < 0.01F) {
				continue;
			}
			// (it runs down a little as it holds)
			float ran = Mth.clamp(age / (blot.hold() + FADE), 0.0F, 1.0F);
			int side = Math.max(2, Math.round(blot.size() * h));
			int tint = ARGB.color(Math.round(alpha * 255.0F), INK);
			graphics.pose().pushMatrix();
			graphics.pose().translate(blot.x() * w, blot.y() * h + ran * 0.2F * side);
			graphics.pose().scale(1.0F, 1.0F + ran * 0.2F);
			graphics.pose().rotate(blot.turn());
			graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURES[blot.picture()], -side / 2, -side / 2, 0.0F, 0.0F, side, side, side, side, tint);
			graphics.pose().popMatrix();
		}
	}
}
