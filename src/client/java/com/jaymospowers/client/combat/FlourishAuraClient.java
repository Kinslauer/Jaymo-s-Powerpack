package com.jaymospowers.client.combat;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.combat.Flourish;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalVoid;
import com.jaymospowers.power.darktide.DarktideLooks;
import com.jaymospowers.power.darktide.DarktidePower;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;

/**
 * Subtle client-side aura for the invisible Flourish meter on Arsenal and Darktide players.
 * Stays faint even at full charge: inky shadow wisps for Darktide, faint ender/void motes for Arsenal.
 */
public final class FlourishAuraClient {
	private FlourishAuraClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(FlourishAuraClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		boolean low = LowEndMode.on();
		long tick = level.getGameTime();
		for (Player player : level.players()) {
			if (!player.isAlive() || player.isSpectator() || player.isInvisible()) {
				continue;
			}
			float ratio = Flourish.ratio(player);
			if (ratio < 0.12F) {
				continue;
			}
			// Faint even at peak: at low ratio every ~12 ticks, at peak every ~4 ticks (twice as sparse in low-end mode).
			int interval = Math.max(4, Math.round(14.0F - ratio * 10.0F)) * (low ? 2 : 1);
			if ((tick + player.getId() * 3L) % interval != 0) {
				continue;
			}
			boolean darktide = DarktidePower.has(player);
			boolean arsenal = Powers.has(player, ArsenalPower.INSTANCE);
			if (!darktide && !arsenal) {
				continue;
			}
			var rng = level.getRandom();
			double angle = rng.nextDouble() * Math.PI * 2.0;
			double rad = player.getBbWidth() * (0.55 + rng.nextDouble() * 0.35);
			double x = player.getX() + Math.cos(angle) * rad;
			double y = player.getY() + 0.2 + rng.nextDouble() * (player.getBbHeight() * 0.85);
			double z = player.getZ() + Math.sin(angle) * rad;
			float scale = 0.22F + ratio * 0.28F; // faint even at 100%
			if (darktide) {
				int color = ratio >= 0.9F ? DarktideLooks.DEEP : DarktideLooks.INK;
				level.addParticle(MagicFx.mote(color, scale), x, y, z, 0.0, 0.012 + ratio * 0.01, 0.0);
			}
			if (arsenal) {
				int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
				level.addParticle(MagicFx.mote(color, scale), x, y, z, 0.0, 0.015 + ratio * 0.012, 0.0);
			}
		}
	}
}
