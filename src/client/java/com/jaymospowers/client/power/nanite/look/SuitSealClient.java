package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.server.SuitSeal;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;

/**
 * Client side of {@link SuitSeal}:
 * <ul>
 * <li>Your own breathing while sealed and running or underwater (sounds only, jittered timing).</li>
 * <li>A thin air-store bar in the right HUD dock while the store is draining.</li>
 * </ul>
 */
public final class SuitSealClient {
	private static final SoundEvent BREATH = SoundEvent.createVariableRangeEvent(JaymosPowers.id("helm.breath"));
	private static final int BAR_WIDTH = 72;
	private static final int AIR_ROW = 25;
	private static final int CYAN = 0xFF7FD0FF, AMBER = 0xFFFFC040, RED = 0xFFFF4040;

	private static int untilBreath = 20;

	private SuitSealClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(SuitSealClient::tick);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
			Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "suit_air"), SuitSealClient::drawAirBar);
	}

	public static void clear() {
		untilBreath = 20;
	}

	private static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || minecraft.isPaused() || !player.isAlive() || player.isSpectator()) {
			untilBreath = 20;
			return;
		}
		if (!SuitSeal.sealed(player)) {
			untilBreath = 20;
			return;
		}
		final boolean running = player.isSprinting();
		final boolean underwater = player.isEyeInFluid(FluidTags.WATER);
		if (!running && !underwater) {
			untilBreath = Math.min(untilBreath, 16);
			return;
		}
		if (--untilBreath <= 0) {
			final var rand = player.getRandom();
			untilBreath = running ? 32 + rand.nextInt(11) : 48 + rand.nextInt(15);
			final float volume = running ? 0.34F : 0.28F;
			final float pitch = (running ? 1.15F : 0.95F) + rand.nextFloat() * 0.1F;
			player.level().playLocalSound(player, BREATH, SoundSource.PLAYERS, volume, pitch);
		}
	}

	private static void drawAirBar(final GuiGraphicsExtractor graphics, final DeltaTracker delta) {
		final Minecraft minecraft = Minecraft.getInstance();
		final LocalPlayer player = minecraft.player;
		if (player == null || player.isSpectator() || !SuitSeal.isDraining(player)) {
			return;
		}
		final int air = SuitSeal.air(player);
		final float share = Mth.clamp(air / (float) SuitSeal.AIR_MAX, 0.0F, 1.0F);
		final int[] at = HudZones.place(HudZones.DOCK_RIGHT, "jaymosnanites:suit_air", AIR_ROW, BAR_WIDTH, HudStyle.LABELLED_BAR_H);
		if (at == null) {
			return;
		}
		final int seconds = Mth.ceil(air / 20.0F);
		final Component label = Txt.t("hud.air_store", "AIR %s:%s", seconds / 60, String.format("%02d", seconds % 60));
		final int color = share <= 0.10F ? RED : share <= 0.25F ? AMBER : CYAN;
		HudStyle.labelledBar(graphics, minecraft.font, label, at[0], at[1], BAR_WIDTH, share, color);
	}
}
