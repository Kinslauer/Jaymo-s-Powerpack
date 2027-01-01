package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.world.hunters.HunterAdrenaline;
import com.jaymoskingdoms.world.hunters.HunterBlades;
import com.jaymoskingdoms.world.hunters.HunterSenses;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Rangers;
import com.jaymoskingdoms.player.skills.SecondClass;
import com.jaymoskingdoms.Spellcraft;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

/**
 * A Hunter's ways on this client (RPG classes, patch 1; {@link com.jaymoskingdoms.world.hunters.HunterWays} on the server):
 * <ul>
 * <li><b>The senses</b> ({@link HunterSenses}): the Ranger's class key (J, or the second class's key for a Ranger taken
 * second) held, not sneaking, for {@link #SENSE_HOLD} ticks takes them up, and letting go puts them down; let go sooner it
 * is the tap it always was (the ground read for tracks). While they are up this screen dims, easing in and out
 * ({@link #DIM_MOST}, {@link #DIM_STEP}); nothing is written on it.</li>
 * <li><b>Adrenaline</b> ({@link HunterAdrenaline}): up to three small pips left of the hotbar, beyond the Warlord's composure
 * bar ({@link ComposureHud}), amber; bright and pulsing in a battle trance. Hidden at none.</li>
 * <li><b>The swords' key</b> ({@link HunterBlades.Swap}): the number pad's minus by default, beside the signs' keys and
 * under their heading.</li>
 * </ul>
 */
public final class HunterWaysClient {
	/** How long the class key is held (ticks) before it is the senses, not a tap. */
	static final int SENSE_HOLD = 5;
	/** How dark the screen goes with the senses up (alpha share), and how much it eases each tick. */
	static final float DIM_MOST = 0.38F, DIM_STEP = 0.08F;
	/** The pips: their size, the space between, and the gap past the composure bar (gui pixels). */
	static final int PIP = 3, PIP_GAP = 2, BAR_GAP = 3;
	/** The pips' amber, and the dim's deep blue-black. */
	static final int PIP_COLOUR = 0xF0A030, DIM_COLOUR = 0x060812;

	/** The swap key's default: the number pad's minus ({@code InputConstants} names no constant for it; its key codes are SDL's scancodes). */
	static final int KP_MINUS = org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_MINUS;

	/** The class key (0) or the second class's (1) held for the senses: the ticks so far; -1 when not. */
	private static final int[] held = {-1, -1};
	private static KeyMapping swap;
	/** The dim now and a tick ago (0 to {@link #DIM_MOST}). */
	private static float dim, dimBefore;

	private HunterWaysClient() {
	}

	/** After {@link HunterSignsClient#register}, whose key heading the swap key shares. */
	static void register() {
		swap = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.hunter_swap_blades", KP_MINUS, HunterSignsClient.category()));
		ClientTickEvents.END_CLIENT_TICK.register(HunterWaysClient::tick);
		HudElementRegistry.attachElementBefore(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("hunter_senses"), HunterWaysClient::drawDim);
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, JaymosKingdoms.id("hunter_adrenaline"), HunterWaysClient::drawPips);
	}

	/**
	 * A press of the class key ({@code which} 0) or the second class's (1), from {@link ClassKeys}: true when it is a
	 * Hunter's (a Ranger in that slot, not sneaking), so it is told apart here, a tap from a hold, and nothing else takes it.
	 */
	static boolean takes(LocalPlayer player, int which) {
		if (held[which] >= 0) {
			// a key held down clicks again and again
			return true;
		}
		Classes.PlayerClass slot = which == 0 ? Classes.classOf(player) : Classes.second(player);
		if (slot != Classes.PlayerClass.HUNTER || player.isShiftKeyDown()) {
			return false;
		}
		held[which] = 0;
		return true;
	}

	private static void tick(Minecraft minecraft) {
		for (int which = 0; which < held.length; which++) {
			hold(minecraft, which);
		}
		while (swap.consumeClick()) {
			if (minecraft.player != null && minecraft.gui.screen() == null && Rangers.hunter(minecraft.player)) {
				ClientPlayNetworking.send(new HunterBlades.Swap());
			}
		}
		dimBefore = dim;
		float target = sensing() ? DIM_MOST : 0.0F;
		dim = dim < target ? Math.min(target, dim + DIM_STEP) : Math.max(target, dim - DIM_STEP);
	}

	/** A Hunter's class key held: let go early it is a tap; held {@link #SENSE_HOLD} it is the senses, until it's let go. */
	private static void hold(Minecraft minecraft, int which) {
		if (held[which] < 0) {
			return;
		}
		KeyMapping key = which == 0 ? ClassKeys.classKey() : ClassKeys.secondKey();
		boolean connected = minecraft.getConnection() != null;
		if (minecraft.player == null || minecraft.gui.screen() != null || !connected || !key.isDown()) {
			if (connected && held[which] >= SENSE_HOLD) {
				ClientPlayNetworking.send(new HunterSenses.Sense(false));
			} else if (connected && minecraft.player != null && minecraft.gui.screen() == null) {
				ClientPlayNetworking.send(which == 0 ? new Spellcraft.Imbue(false) : new SecondClass.Key(false));
			}
			held[which] = -1;
		} else if (held[which] < SENSE_HOLD && ++held[which] >= SENSE_HOLD) {
			// it stays at the full count until the key is let go, so the hold isn't followed by a tap
			ClientPlayNetworking.send(new HunterSenses.Sense(true));
		}
	}

	/** Whether this client has its senses up. */
	static boolean sensing() {
		// (or held from the skill bar)
		return held[0] >= SENSE_HOLD || held[1] >= SENSE_HOLD || com.jaymoskingdoms.client.forms.BarKeyDrive.held("hunter_senses");
	}

	private static void drawDim(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float shade = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), dimBefore, dim);
		if (shade <= 0.0F) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		graphics.fill(0, 0, w, h, ARGB.color(Math.round(255 * shade), DIM_COLOUR));
		// the edges a little darker still, so the middle of the view stays the clearest
		int edge = Math.max(8, Math.min(w, h) / 8), deeper = ARGB.color(Math.round(255 * shade * 0.6F), DIM_COLOUR);
		graphics.fill(0, 0, w, edge, deeper);
		graphics.fill(0, h - edge, w, h, deeper);
		graphics.fill(0, edge, edge, h - edge, deeper);
		graphics.fill(w - edge, edge, w, h - edge, deeper);
	}

	private static void drawPips(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer self = minecraft.player;
		if (self == null || self.isSpectator() || !Rangers.hunter(self)) {
			return;
		}
		int points = HunterAdrenaline.points(self);
		boolean tranced = HunterAdrenaline.tranced(self);
		if (points <= 0 && !tranced) {
			return;
		}
		int x = graphics.guiWidth() / 2 - 91 - ComposureHud.GAP - ComposureHud.WIDTH - 1 - BAR_GAP - PIP, bottom = graphics.guiHeight() - 1;
		float glint = tranced ? 0.75F + 0.25F * Mth.sin((self.tickCount + delta.getGameTimeDeltaPartialTick(false)) * 0.4F) : 1.0F;
		int lit = ARGB.color(255, Math.round(ARGB.red(PIP_COLOUR) * glint), Math.round(ARGB.green(PIP_COLOUR) * glint), Math.round(ARGB.blue(PIP_COLOUR) * glint));
		for (int i = 0; i < HunterAdrenaline.MOST; i++) {
			int top = bottom - (i + 1) * PIP - i * PIP_GAP;
			graphics.fill(x - 1, top - 1, x + PIP + 1, top + PIP + 1, HudStyle.PLATE);
			graphics.fill(x, top, x + PIP, top + PIP, i < points ? lit : 0xFF3A3020);
		}
	}
}
