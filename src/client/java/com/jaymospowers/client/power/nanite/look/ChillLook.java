package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * How a chilled nanite body looks (see ChillRules): the cubes go a frosty blue and snowflakes drift off it, so everyone
 * around can see the cold has it, and when it thaws. Yours shows as frost at the edges of the screen, melting away with it
 * (no bar and no numbers: the pack has no HUD of them).
 */
public final class ChillLook {
	private ChillLook() {
	}

	/** How blue the cubes go at most (0 to 1). */
	private static final float MOST = 0.75F;
	/** Thawing: the frost fades over this many ticks at the end. */
	private static final float THAW = 8.0F;
	/** How far toward white the frost turns the cubes at most (the white flash a creeper gets, 0 to 1). */
	private static final float WHITEN = 0.7F;
	/** The frost at the screen's edges: its colour, and how many ticks it takes to melt (it starts while the chill still holds). */
	private static final int FROST = 0xC8ECFF;
	private static final float MELT = 20.0F;

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "chill"),
			(graphics, delta) -> edges(graphics));
	}

	/** Ticks of the chill left (0: not chilled). */
	private static float left(final NanoState state) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (!state.chilled() || minecraft.level == null) {
			return 0.0F;
		}
		return Math.max(0.0F, state.chillEnds() - (minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
	}

	/** How frosted this body looks right now (0: not at all). */
	public static float frost(final NanoState state) {
		return MOST * Mth.clamp(left(state) / THAW, 0.0F, 1.0F);
	}

	/** A cube's color (ARGB, multiplied with its picture) with this much frost on it: cooler, toward ice blue. */
	public static int frosted(final int argb, final float frost) {
		if (frost <= 0.0F) {
			return argb;
		}
		final int a = argb >>> 24;
		final int r = Math.round(((argb >> 16) & 0xFF) * (1.0F - 0.42F * frost));
		final int g = Math.round(((argb >> 8) & 0xFF) * (1.0F - 0.16F * frost));
		final int b = argb & 0xFF;
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	/** A cube's overlay (the hurt red, the white flash) with this much frost on it: whiter, the red of a hit still showing. */
	public static int frostOverlay(final int overlay, final float frost) {
		if (frost <= 0.0F) {
			return overlay;
		}
		final int u = Math.max(overlay & 0xFFFF, OverlayTexture.u(frost / MOST * WHITEN));
		return OverlayTexture.pack(u, overlay >>> 16);
	}

	/** Once a tick: snowflakes drifting off every chilled body near you (not your own in first person: they'd be in your eyes). */
	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.player == null || !NanoSettings.enabled || minecraft.isPaused()) {
			return;
		}
		for (Player player : minecraft.level.players()) {
			if (!NanoAttachments.get(player).chilled() || player.isInvisible() || !NanoLook.drawsCubes(player)
				|| player == minecraft.player && minecraft.options.getCameraType().isFirstPerson() || player.getRandom().nextInt(3) != 0) {
				continue;
			}
			minecraft.level.addParticle(ParticleTypes.SNOWFLAKE, player.getRandomX(0.65), player.getRandomY(), player.getRandomZ(0.65), 0.0, -0.03, 0.0);
		}
	}

	/** Frost at the edges of your screen: strongest at the very edge, fading inward, melting away as you thaw. */
	private static void edges(final GuiGraphicsExtractor graphics) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !NanoSettings.enabled) {
			return;
		}
		final float fade = Mth.clamp(left(NanoAttachments.get(minecraft.player)) / MELT, 0.0F, 1.0F);
		if (fade <= 0.0F) {
			return;
		}
		final int width = graphics.guiWidth();
		final int height = graphics.guiHeight();
		final int bands = 6;
		final int band = 3;
		for (int k = 0; k < bands; k++) {
			final int color = ARGB.color(Math.round((60 - k * 10) * fade), FROST);
			final int in = k * band;
			graphics.fill(in, in, width - in, in + band, color);
			graphics.fill(in, height - in - band, width - in, height - in, color);
			graphics.fill(in, in + band, in + band, height - in - band, color);
			graphics.fill(width - in - band, in + band, width - in, height - in - band, color);
		}
	}
}
