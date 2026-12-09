package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SizeRules;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * The energy bar (where powers cost energy, see EnergyRules): a thin bar just above your hunger, with a nanite cube at
 * its start and the number after it. It shows while energy is being used or isn't full, and fades away a moment after
 * it fills up again. Cyan, amber when it's low; while a power you're in is draining it, it shimmers. Above the air
 * bubbles when those show, and above a mount's hearts when you ride one.
 */
public final class EnergyHud {
	private EnergyHud() {
	}

	private static final int CYAN = 0xD27FFF;
	private static final int AMBER = 0xFFB030;
	/** How long the bar stays after filling up (seconds), the last part fading. */
	private static final float LINGER = 1.5F;
	private static final float FADE = 0.5F;

	private static long fullSince = -1L;
	/** The amount shown, eased toward the real one so the bar doesn't jump between server updates. */
	private static float shown = EnergyRules.MAX;
	private static float lastEnergy = EnergyRules.MAX;
	private static long lastDrop = -1L;

	public static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.AIR_BAR, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "energy_bar"),
			EnergyHud::draw);
	}

	private static void draw(final GuiGraphicsExtractor graphics, final DeltaTracker delta) {
		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer player = minecraft.player;
		if (player == null || !NanoSettings.enabled || minecraft.gameMode == null || !minecraft.gameMode.canHurtPlayer()) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || !EnergyRules.fair(player)) {
			fullSince = -1L;
			shown = EnergyRules.MAX;
			return;
		}
		final float energy = NanoAttachments.energy(player);
		final long now = System.nanoTime();
		if (energy < lastEnergy - 1.0E-3F) {
			lastDrop = now;
		}
		lastEnergy = energy;
		shown += (energy - shown) * 0.35F;
		if (Math.abs(energy - shown) < 0.05F) {
			shown = energy;
		}
		final boolean draining = EnergyRules.upkeep(state, SizeRules.size(player), false) > 0.0F;
		final float alpha;
		if (energy >= EnergyRules.MAX - 1.0E-3F && !draining) {
			if (fullSince < 0L) {
				fullSince = now;
			}
			final float since = (now - fullSince) / 1.0E9F;
			alpha = Mth.clamp((LINGER - since) / FADE, 0.0F, 1.0F);
			if (alpha <= 0.0F) {
				return;
			}
		} else {
			fullSince = -1L;
			alpha = 1.0F;
		}

		final int xRight = graphics.guiWidth() / 2 + 91;
		int y = graphics.guiHeight() - 39 - 8;
		// a mount's hearts take the hunger row's place (and rows above it)
		final LivingEntity mount = player.getVehicle() instanceof LivingEntity living && living.showVehicleHealth() ? living : null;
		if (mount != null) {
			final int hearts = Math.min(30, (int) (mount.getMaxHealth() + 0.5F) / 2);
			y -= Math.max(0, Mth.ceil(hearts / 10.0F) - 1) * 10;
		}
		// the air bubbles sit just above the hunger row while they show
		if (player.isEyeInFluid(FluidTags.WATER) || player.getAirSupply() < player.getMaxAirSupply()) {
			y -= 10;
		}

		final boolean low = energy <= EnergyRules.LOW;
		final float seconds = (now % 1_000_000_000_000L) / 1.0E9F;
		final int color = low ? AMBER : CYAN;
		final int left = xRight - 81;
		// the nanite cube: a little square with a lit top edge
		graphics.fill(left, y, left + 6, y + 6, ARGB.color((int) (230 * alpha), 0x10, 0x18, 0x1C));
		graphics.fill(left + 1, y + 1, left + 5, y + 5, ARGB.color((int) (255 * alpha), color));
		graphics.fill(left + 1, y + 1, left + 5, y + 2, ARGB.color((int) (255 * alpha), 0xFFFFFF));
		// the bar: a dark track, the fill, and a lighter line along its top
		final int barLeft = left + 8;
		final int barRight = xRight - 1;
		graphics.fill(barLeft - 1, y, barRight + 1, y + 6, ARGB.color((int) (200 * alpha), 0x08, 0x0C, 0x10));
		final int filled = Math.round((barRight - barLeft) * Mth.clamp(shown / EnergyRules.MAX, 0.0F, 1.0F));
		if (filled > 0) {
			float glow = 1.0F;
			if (draining) {
				glow = 0.8F + 0.2F * Mth.sin(seconds * 9.0F); // shimmers while a power drains it
			}
			if (low && lastDrop > 0L && (now - lastDrop) / 1.0E9F < 0.4F) {
				glow = 1.25F; // a flash as low energy gets spent
			}
			graphics.fill(barLeft, y + 1, barLeft + filled, y + 5, ARGB.color((int) (255 * alpha), scale(color, glow)));
			graphics.fill(barLeft, y + 1, barLeft + filled, y + 2, ARGB.color((int) (200 * alpha), scale(color, 1.3F * glow)));
		}
		// the number, after the bar
		final String number = Integer.toString(Mth.floor(energy));
		graphics.text(minecraft.font, number, barRight + 4, y - 1, ARGB.color((int) (255 * alpha), low ? AMBER : 0xF3D8FF), true);
	}

	/** A color made lighter (or darker), each channel capped. */
	private static int scale(final int rgb, final float by) {
		final int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * by));
		final int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * by));
		final int b = Math.min(255, Math.round((rgb & 0xFF) * by));
		return (r << 16) | (g << 8) | b;
	}
}
