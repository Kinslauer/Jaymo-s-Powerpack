package com.jaymospowers.client;

import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.wounds.BlackoutHush;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import com.jaymospowers.mortal.gravitas.GravitasMove;
import com.jaymospowers.mortal.gravitas.Waking;
import com.jaymospowers.mortal.gravitas.WholeGold;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * The moment a Solmeri's next move can wake ({@link Waking}): the world goes quiet but for a heartbeat ({@link BlackoutHush}), and the
 * move's key shows just right of the crosshair with its name under it and what is left of the moment as a line. Nothing else says so.
 */
public final class WakingClient {
	private static final int GOLD = HudStyle.GOLD & 0xFFFFFF, DARK = 0x14100A;
	/** Ticks between the heartbeats. */
	private static final int BEAT = 16;

	private static Component move;
	private static int slot, left, whole;
	/** The gold over the whole body: ticks of it gone, as this client saw it begin (-1: not on). */
	private static int golden = -1;

	private WakingClient() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Waking.Moment.TYPE, (payload, context) -> {
			GravitasMove one = GravitasMove.byId(payload.move());
			move = payload.ticks() <= 0 ? null : payload.slot() == WholeGold.SLOT ? WholeGold.name() : one == null ? null : GravitasKit.name(one);
			slot = payload.slot();
			left = whole = payload.ticks();
			BlackoutHush.muffle(payload.ticks());
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> move = null);
		ClientTickEvents.END_CLIENT_TICK.register(WakingClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("gravitas_waking"), WakingClient::render);
	}

	/** Whether the ultimate waits for C now, in one it hasn't woken in yet ({@link WholeGold}). */
	static boolean ultimate() {
		return move != null && slot == WholeGold.SLOT;
	}

	private static void tick(Minecraft minecraft) {
		if (!minecraft.isPaused()) {
			golden = minecraft.player != null && WholeGold.has(minecraft.player) && WholeGold.on(minecraft.player) ? golden + 1 : -1;
		}
		if (move == null || minecraft.isPaused()) {
			return;
		}
		if ((whole - left) % BEAT == 0 && minecraft.player != null) {
			minecraft.player.level().playLocalSound(minecraft.player, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 1.0F);
		}
		if (--left <= 0) {
			move = null;
		}
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() != null) {
			return;
		}
		if (move == null) {
			last(minecraft, graphics, delta.getGameTimeDeltaPartialTick(false));
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false), age = whole - left + partial;
		float shown = Mth.clamp(age / 4.0F, 0.0F, 1.0F);
		int alpha = Math.max(5, Math.round(255.0F * shown));
		Font font = minecraft.font;
		Component key = (slot == WholeGold.SLOT ? JaymosPowersClient.ultimateKey() : JaymosPowersClient.keyMapping(PowerKey.byIndex(slot % 4))).getTranslatedKeyMessage(), name = move;
		int w = Math.max(15, font.width(key) + 8), x = graphics.guiWidth() / 2 + 14 + Math.round(6.0F * (1.0F - shown)), y = graphics.guiHeight() / 2 - 8;
		float beat = 0.5F + 0.5F * Mth.cos(age / BEAT * Mth.TWO_PI);
		int gold = alpha << 24 | GOLD, rim = Math.round(alpha * (0.55F + 0.45F * beat)) << 24 | GOLD;
		// the key's cap, its rim beating with the heart
		graphics.fill(x, y, x + w, y + 15, rim);
		graphics.fill(x + 1, y + 1, x + w - 1, y + 13, Math.round(alpha * 0.85F) << 24 | DARK);
		graphics.centeredText(font, key, x + w / 2, y + 3, gold);
		graphics.text(font, name, x + w + 4, y + 3, alpha << 24 | 0xFFFFFF, true);
		int line = w + 4 + font.width(name);
		graphics.fill(x, y + 17, x + Math.round(line * Mth.clamp((left - partial) / whole, 0.0F, 1.0F)), y + 18, gold);
	}

	/** Under the crosshair while the gold covers you: C, and what is left as a line, to put into the last punch. */
	private static void last(Minecraft minecraft, GuiGraphicsExtractor graphics, float partial) {
		if (golden < 0 || golden >= WholeGold.TICKS) {
			return;
		}
		Component key = JaymosPowersClient.ultimateKey().getTranslatedKeyMessage();
		int w = Math.max(11, minecraft.font.width(key) + 6), x = graphics.guiWidth() / 2, y = graphics.guiHeight() / 2 + 14;
		graphics.centeredText(minecraft.font, key, x, y, 0xC0000000 | GOLD);
		int line = Math.round((w + 40) * Mth.clamp(1.0F - (golden + partial) / WholeGold.TICKS, 0.0F, 1.0F));
		graphics.fill(x - line / 2, y + 10, x - line / 2 + line, y + 11, 0xC0000000 | GOLD);
	}
}
