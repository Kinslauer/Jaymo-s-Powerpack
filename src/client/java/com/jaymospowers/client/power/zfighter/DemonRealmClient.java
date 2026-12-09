package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.power.zfighter.ZFighterDemonRealm;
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
import net.minecraft.util.Util;

/**
 * (Z Fighter beat sheet V1, Andy's pick q41) Crossing into the demons' country ({@link ZFighterDemonRealm#BIOMES}): a dark
 * vignette fades in at the edges of the screen and stays while you are there (no change to the view's width), and a low
 * chant sounds once as you cross. The darker music is the biomes' own ({@code minecraft:audio/background_music} in their
 * files). Out again, the vignette fades away; the chant is heard again only after {@link #REARM_TICKS} away.
 */
public final class DemonRealmClient {
	/** The vignette: how dark at most (alpha 0-255), how deep it reaches (share of the screen's height), its colour, its edge steps. */
	static final int MAX_ALPHA = 150;
	static final float EDGE_SHARE = 0.32F;
	static final int COLOUR = 0x140204;
	static final int BANDS = 6;
	/** How fast it eases (share of the gap closed per second): slowly in, a little faster out. */
	static final float EASE_IN = 0.6F, EASE_OUT = 1.2F;
	/** Ticks out of the realm before crossing back in chants again. */
	static final int REARM_TICKS = 600;

	private static boolean inside;
	private static int away = REARM_TICKS;
	private static float strength;
	private static long last;

	private DemonRealmClient() {
	}

	public static void init() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("demon_realm_vignette"), DemonRealmClient::draw);
		ClientTickEvents.END_CLIENT_TICK.register(DemonRealmClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			inside = false;
			return;
		}
		boolean now = !player.isSpectator() && ZFighterDemonRealm.layerAt(minecraft.level, player.blockPosition()) >= 0;
		if (now && !inside && away >= REARM_TICKS) {
			// the chant: low voices, once, and the souls under it
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.AMBIENT, 0.7F, 0.5F,
				false);
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.AMBIENT, 0.8F, 0.45F,
				false);
		}
		away = now ? 0 : Math.min(REARM_TICKS, away + 1);
		inside = now;
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		long now = Util.getMillis();
		float dt = Math.min(0.1F, (now - last) / 1000.0F);
		last = now;
		if (minecraft.player == null || HudZones.hidden()) {
			return;
		}
		float target = inside ? 1.0F : 0.0F;
		strength += (target - strength) * Math.min(1.0F, (target > strength ? EASE_IN : EASE_OUT) * dt);
		int alpha = Math.round(MAX_ALPHA * strength);
		if (alpha < 4) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		int edge = Math.round(h * EDGE_SHARE);
		int solid = alpha << 24 | COLOUR;
		graphics.fillGradient(0, 0, w, edge, solid, COLOUR);
		graphics.fillGradient(0, h - edge, w, h, COLOUR, solid);
		int band = Mth.ceil(edge / (float)BANDS);
		for (int i = 0; i < BANDS; i++) {
			int a = Math.round(alpha * (1.0F - i / (float)BANDS) * 0.8F);
			graphics.fill(i * band, 0, i * band + band, h, a << 24 | COLOUR);
			graphics.fill(w - i * band - band, 0, w - i * band, h, a << 24 | COLOUR);
		}
	}
}
