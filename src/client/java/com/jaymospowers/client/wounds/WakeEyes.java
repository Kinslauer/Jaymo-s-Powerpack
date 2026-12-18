package com.jaymospowers.client.wounds;

import com.jaymospowers.client.CrawlTaps;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.WakeUp;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * The eyes opening on a wake ({@link WakeUp}). Andy (2026-12-17): "you should also always wake up and have to physically
 * stand when you wake from a respawn or otherwise, (scrollprone, face up, letterboxing buffers then opens like eyelids)".
 * <p>
 * The wake opens on the eyes shut: the lids (drawn as {@link DownedHud}'s, from the top and the bottom like a letterbox)
 * part a little and fall shut, part further and droop, then open all the way, with our HUD held back till they're open.
 * They wait, shut, for a screen (the death screen, the story) or the black of a scene to be done with first. The server's
 * word to lie down puts them prone on their back at once, while the eyes are still shut: as the stance wheel's prone
 * turned over, so getting up is Sneak + scroll up, Jump or the Crawl key. Waking in a bed after a full sleep opens the eyes
 * too (vanilla gets them out of the bed on their feet).
 */
public final class WakeEyes {
	/** The flutter: how shut the eyes are (1 = shut) at each mark, and the tick of each mark from the start. */
	private static final float[] SHUT = {1.0F, 1.0F, 0.72F, 0.96F, 0.5F, 0.8F, 0.0F};
	private static final float[] AT = {0.0F, 10.0F, 22.0F, 31.0F, 45.0F, 54.0F, 74.0F};
	/** The longest the eyes wait shut for a screen or the black to be done with (ticks). */
	static final int WAIT_MOST = 20 * 30;
	/** A second word to open within this many ticks of the first is the same wake. */
	static final int SAME_WAKE = 20;
	/** A sleep at least this long (ticks of the sleep timer) is a night's sleep to wake from. */
	static final int SLEPT = 100;

	/** Waiting shut (ticks waited), or -1. */
	private static int waiting = -1;
	/** Ticks into the flutter, or -1. */
	private static int opening = -1;
	private static int sinceStart = Integer.MAX_VALUE;
	private static int sleptFor;

	private WakeEyes() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(WakeUp.Eyes.TYPE, (payload, context) -> {
			LocalPlayer player = context.player();
			if (payload.lie() && player != null) {
				lieDown(player);
			}
			if (payload.open()) {
				shut();
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(WakeEyes::tick);
	}

	/** Prone on the back, now (the stance wheel's prone, turned over). */
	private static void lieDown(LocalPlayer player) {
		if (Downed.isDowned(player) || player.isPassenger() || !com.jaymospowers.core.Crawl.canCrawl(player)) {
			return;
		}
		CrawlTaps.goProne(player, false);
		CrawlTaps.turnOver(player, true);
	}

	/** The eyes shut, to open once nothing else is on the screen. */
	private static void shut() {
		if (CarriedEyes.holdsEyes()) {
			// (come round on a carrier's shoulder: the eyes are opening there, or open already)
			return;
		}
		if (sinceStart <= SAME_WAKE) {
			return;
		}
		sinceStart = 0;
		waiting = 0;
		opening = -1;
	}

	private static void tick(Minecraft minecraft) {
		if (sinceStart < Integer.MAX_VALUE) {
			sinceStart++;
		}
		LocalPlayer player = minecraft.player;
		if (player == null) {
			waiting = -1;
			opening = -1;
			sleptFor = 0;
			return;
		}
		// a night's sleep ended: the eyes open (out of the bed on their feet, as vanilla has it)
		if (player.isSleeping()) {
			sleptFor = Math.max(sleptFor, player.getSleepTimer());
		} else {
			if (sleptFor >= SLEPT && player.isAlive()) {
				shut();
			}
			sleptFor = 0;
		}
		if (waiting >= 0) {
			boolean held = minecraft.gui.screen() != null || !player.isAlive() || player.hasAttached(Downed.KNOCKED)
				|| player.hasAttached(com.jaymospowers.core.wounds.Mortality.REBORNING) || DownedHud.darkness() >= 1.0F;
			if (held && ++waiting < WAIT_MOST) {
				com.jaymospowers.client.hud.HudZones.hideFor(100L);
				return;
			}
			waiting = -1;
			opening = 0;
			player.level().playLocalSound(player, SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 0.6F, 0.8F);
		}
		if (opening >= 0) {
			com.jaymospowers.client.hud.HudZones.hideFor(100L);
			if (++opening > AT[AT.length - 1]) {
				opening = -1;
			}
		}
	}

	/** Whether the eyes are shut or opening (they draw the lids, in place of the black's). */
	public static boolean active() {
		return waiting >= 0 || opening >= 0;
	}

	/** How shut the eyes are this frame (0-1). */
	static float lid(float partialTick) {
		if (waiting >= 0) {
			return 1.0F;
		}
		if (opening < 0) {
			return 0.0F;
		}
		float t = opening + partialTick;
		for (int i = 1; i < AT.length; i++) {
			if (t <= AT[i]) {
				float k = (t - AT[i - 1]) / (AT[i] - AT[i - 1]);
				float eased = k * k * (3.0F - 2.0F * k);
				return SHUT[i - 1] + (SHUT[i] - SHUT[i - 1]) * eased;
			}
		}
		return 0.0F;
	}
}
