package com.jaymospowers.client.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * (0.14.1) A downed player's own screen ({@link Downed}): greyed while down, darker once they've passed out, with a
 * slow heartbeat. The "hold sneak to give up" line and its bar come from the server, over the hotbar.
 * <p>
 * (0.18.84) Andy: "Players see a black screen and can mash to wake faster." Knocked out ({@link Downed#KNOCKED}: a rock,
 * too much poppy), the screen goes black; coming round, it fades back in. The "mash sneak" line comes from the server.
 * <p>
 * (0.19.55) Bleeding out (ideas from Death Engine, rebuilt): a dark red ring closes in from the edges as their strength
 * fades ({@link Downed#strength}), and their heart is heard while still awake: racing on the first adrenaline, then
 * slowing and pounding louder as they weaken, slowest once passed out.
 * <p>
 * Andy's UI overhaul pick w1 (2026-12-30): "grey, heartbeat, one line, their words in subtitles, nothing else". While you're
 * down the rest of the HUD goes: our zoned pieces, the body block, vanilla's hotbar, bars, crosshair and effect icons, Jade,
 * the tip cards and chat. The one line is the action-bar line (the give-up hold). Words said around you come as subtitles
 * (Kingdoms' {@code DownedSubtitles}, which reads {@code jaymos:downed}).
 */
public final class DownedHud {
	/** The grey laid over the screen (RGB), and how thick (0-255) while down and once passed out. */
	static final int GREY = 0x2A2A2A, DOWN_ALPHA = 0x60, OUT_ALPHA = 0xC0;
	/** How long the grey takes to come over the screen (ticks). */
	static final int FADE_IN_TICKS = 20;
	/** Passed out: a heartbeat this loud and this deep ((0.19.55) how often: {@link #BEAT_OUT}). */
	static final float HEARTBEAT_VOLUME = 0.7F, HEARTBEAT_PITCH = 0.6F;

	/**
	 * (0.19.55) The bleeding-out ring: its colour (RGB), how far in from the edges it reaches at full strength and spent
	 * (share of the screen's shorter side), how thick at the very edge (0-255) at full strength and spent, and the bands
	 * it's drawn in (more is smoother). It breathes in and out with the heartbeat by this much.
	 */
	static final int RING = 0x3A0000, RING_BANDS = 14;
	static final float RING_STRONG = 0.12F, RING_SPENT = 0.48F, RING_EDGE_STRONG = 90.0F, RING_EDGE_SPENT = 245.0F, RING_PULSE = 0.08F;
	/** (0.19.55) Awake: a heartbeat every this many ticks at full strength (racing) and spent, this loud at each. */
	static final float BEAT_STRONG = 14.0F, BEAT_SPENT = 44.0F, BEAT_VOLUME_STRONG = 0.3F, BEAT_VOLUME_SPENT = 0.65F;
	/** (0.19.55) Passed out: slower still. */
	static final float BEAT_OUT = 52.0F;

	/** (0.18.84) Knocked out: how long the black takes to come over the screen, and to lift as they come round (ticks). */
	static final float BLACK_IN_TICKS = 6.0F, BLACK_OUT_TICKS = 30.0F;
	/** (0.21.66) Passing out to turn: the eyes take this long to close (ticks); the soft edge of a lid (share of the screen). */
	static final float TURN_CLOSE_TICKS = 50.0F, LID_SOFT = 0.12F;
	/**
	 * (0.20.94) A death turned away (Mortality.WAKE_LINE): the black lifts this slowly, the line on it this big, and wrapped
	 * at this share of the screen's width.
	 */
	static final float WAKE_OUT_TICKS = 80.0F, LINE_SCALE = 1.5F, LINE_WIDTH = 0.6F;

	/**
	 * (0.21.42) Dying mid-turn: the vignette's reach (as {@link #ring}'s strength, lower reaches further), how bright, and one
	 * slow breath every this many ticks.
	 */
	static final float TURN_STRENGTH = 0.25F, TURN_GLOW = 1.1F, TURN_BREATH = 70.0F;

	/**
	 * (dw_blink, after Ragdollified Revive &amp; Drag's downed screen; nothing of it copied) Down and awake, the eyes droop shut
	 * and open again: one blink every this many ticks at full strength and spent, each taking this long, closing this far
	 * (1 = shut).
	 */
	static final float BLINK_EVERY_STRONG = 100.0F, BLINK_EVERY_SPENT = 35.0F, BLINK_TICKS_STRONG = 6.0F, BLINK_TICKS_SPENT = 22.0F;
	static final float BLINK_DEPTH_STRONG = 0.75F, BLINK_DEPTH_SPENT = 1.0F;

	/** Out of the body (OutOfBodyClient): the ice blue laid over the screen (RGB), and how thick (0-255). */
	static final int GHOST = 0xB4F0FF, GHOST_ALPHA = 0x26;

	/** (0.20.94) The line on the black now (a lang key), kept while the black lifts. */
	private static @org.jspecify.annotations.Nullable String line;
	/**
	 * The last action-bar line that came while a line was on the black ({@link #holdOverlay}), shown once the black has
	 * lifted. Andy's clip had a tongue notice, a town's name and the line itself again all over the black.
	 */
	private static net.minecraft.network.chat.@org.jspecify.annotations.Nullable Component held;
	/** The black this dark or more, with a line on it, keeps the chat and the rest of the HUD off the screen. */
	static final float SCENE_DARK = 0.5F;

	/** The last hold's cue: a heartbeat this loud and this low, and the edge pulse's fade per tick (it lasts a second). */
	static final float HOLD_VOLUME = 1.0F, HOLD_PITCH = 0.5F, HOLD_PULSE_FADE = 0.05F;
	/** The hold's spent-at time last seen, and the edge pulse's strength (0-1), last tick and now. */
	private static @org.jspecify.annotations.Nullable Long holdSeen;
	private static float holdPulse, holdPulseBefore;

	private static int downTicks;
	/** (dw_blink) Ticks to the next blink, how far into the one going on (ticks, or -1), and how shut the eyes are (0-1) last tick and now. */
	private static float toBlink = BLINK_EVERY_STRONG, blinking = -1.0F, lid, lidBefore;
	/** (0.19.55) Ticks since the last heartbeat, and how far through the beat's swell the ring is (0-1). */
	private static float sinceBeat, beatSwell, beatSwellBefore;
	/** (0.18.84) How black the screen is (0-1), last tick and this one. */
	private static float black, blackBefore;

	/**
	 * Choosing to reincarnate (the death screen's Reincarnate, or the character menu's): the screen is black from that very
	 * frame, and held so for up to this many ticks (counted while alive) until the server's {@code Mortality.REBORNING}
	 * arrives and keeps it so. Andy's clip had a quick look at his body in the last spot before the black came.
	 */
	static final int CHOSEN_WAIT = 40;
	private static int chosen;
	/** Set while the death screen's Limbo button respawns them: that is no reincarnation. */
	private static boolean intoLimbo;
	/**
	 * Andy: "the screen should stay black, slowing fading white to simulate "going into the light" then back to the Who are
	 * you screen". While a life is over and its new one not yet begun (REBORNING with FINAL still on them), the black turns
	 * to white ({@code Mortality.LIGHT_HOLD_TICKS} only black, then over {@code LIGHT_FADE_TICKS}); the story's screen opens
	 * on it. How white (0-1) last tick and now, and how long the light has been coming (ticks).
	 */
	private static float white, whiteBefore;
	private static int lightTicks;
	/** How fast the white goes (per tick) once the new life is being made: its screen is up over it by then. */
	static final float WHITE_OUT = 0.1F;
	static final int WHITE = 0xFFFFFF;

	private DownedHud() {
	}

	/** What goes while you're down (pick w1): vanilla's hotbar, bars, crosshair and effect icons. */
	private static final net.minecraft.resources.Identifier[] HIDDEN = {VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR,
		VanillaHudElements.ARMOR_BAR, VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR,
		VanillaHudElements.MOUNT_HEALTH, VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL,
		VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS};

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(DownedHud::tick);
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("jaymos:downed", (java.util.function.BooleanSupplier)DownedHud::down);
		for (net.minecraft.resources.Identifier id : HIDDEN) {
			HudElementRegistry.replaceElement(id, old -> (graphics, delta) -> {
				if (!down()) {
					old.extractRenderState(graphics, delta);
				}
			});
		}
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("downed_hud"), DownedHud::render);
		// (0.18.84) over the hotbar and bars too, under only the "mash sneak" line
		HudElementRegistry.attachElementBefore(VanillaHudElements.OVERLAY_MESSAGE, JaymosPowers.id("knocked_out_hud"), DownedHud::renderBlack);
		// (the chat draws over everything before it: while a line is on the black it waits, its messages there once it lifts)
		HudElementRegistry.replaceElement(VanillaHudElements.CHAT, old -> (graphics, delta) -> {
			if (!scene() && !down() || Minecraft.getInstance().gui.screen() != null) {
				old.extractRenderState(graphics, delta);
			}
		});
	}

	/** The player chose to reincarnate (their own click): black at once, as the server will keep it ({@link #CHOSEN_WAIT}). */
	public static void reincarnating() {
		chosen = CHOSEN_WAIT;
		black = 1.0F;
		blackBefore = 1.0F;
		line = "message.jaymospowers.mortality.ended";
	}

	/**
	 * The local player is respawning ({@code LocalPlayer.respawn}): from the death screen of a death that ends the character,
	 * that's Reincarnate, unless it's the Limbo button's ({@link #intoLimbo}).
	 */
	public static void respawning(LocalPlayer player) {
		if (!intoLimbo && player.hasAttached(com.jaymospowers.core.wounds.Mortality.FINAL)) {
			reincarnating();
		}
	}

	/** Runs the death screen's Limbo respawn, which is not a reincarnation ({@link #respawning}). */
	public static void intoLimbo(Runnable respawn) {
		intoLimbo = true;
		try {
			respawn.run();
		} finally {
			intoLimbo = false;
		}
	}

	/** Whether the local player is down (not a ghost drifting out of their body): the HUD is only the downed screen. */
	public static boolean down() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && !player.isSpectator() && Downed.isDowned(player) && !OutOfBodyClient.drifting();
	}

	/** Whether a line is on the black (a death turned away, a turning, a wake) and the screen dark enough to read it alone. */
	public static boolean scene() {
		return line != null && black >= SCENE_DARK;
	}

	/** How black the screen is now (0-1): out cold, a death turned away, a life waiting for the new character. */
	static float darkness() {
		return CarriedEyes.active() ? CarriedEyes.darkness() : black;
	}

	/**
	 * An action-bar line arriving: while a line is on the black only the "hold sneak to come to" bar shows over it; anything
	 * else is held back (true) and the last of it shown once the black has lifted.
	 */
	public static boolean holdOverlay(net.minecraft.network.chat.Component message) {
		if (line == null || black <= 0.0F) {
			return false;
		}
		if (message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents said
			&& said.getKey().startsWith("message.jaymospowers.mortality.come_to")) {
			return false;
		}
		held = message;
		return true;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		blackBefore = black;
		// the last hold spent (LastHold): a thud of the heart and the screen's edge flushes once
		holdPulseBefore = holdPulse;
		holdPulse = Math.max(0.0F, holdPulse - HOLD_PULSE_FADE);
		Long spent = player == null ? null : player.getAttached(com.jaymospowers.core.wounds.LastHold.SPENT);
		if (spent != null && !spent.equals(holdSeen)) {
			holdPulse = 1.0F;
			holdPulseBefore = 1.0F;
			player.level().playLocalSound(player, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, HOLD_VOLUME, HOLD_PITCH);
		}
		holdSeen = spent;
		// ((0.20.94) and black while a life that ended waits for the new character: Mortality.REBORNING)
		boolean reborning = player != null && player.isAlive() && player.hasAttached(com.jaymospowers.core.wounds.Mortality.REBORNING);
		// (chosen to reincarnate: black until the server's word keeps it so, or it never comes)
		if (reborning) {
			chosen = 0;
		} else if (chosen > 0 && player != null && player.isAlive()) {
			chosen--;
		}
		// (out of their body, the black lifts: they look out of their ghost, OutOfBodyClient)
		boolean knocked = player != null && (player.hasAttached(Downed.KNOCKED) && !OutOfBodyClient.drifting() || reborning) || chosen > 0;
		String said = player == null ? null : reborning || chosen > 0 ? "message.jaymospowers.mortality.ended"
			: player.getAttached(com.jaymospowers.core.wounds.Mortality.WAKE_LINE);
		// (going into the light: the life over, the new one not yet begun)
		boolean lighting = reborning && player.hasAttached(com.jaymospowers.core.wounds.Mortality.FINAL);
		lightTicks = lighting ? lightTicks + 1 : 0;
		whiteBefore = white;
		white = lighting ? Math.clamp((lightTicks - com.jaymospowers.core.wounds.Mortality.LIGHT_HOLD_TICKS)
			/ (float) com.jaymospowers.core.wounds.Mortality.LIGHT_FADE_TICKS, 0.0F, 1.0F) : Math.max(0.0F, white - WHITE_OUT);
		if (said != null) {
			line = said;
		}
		// ((0.21.66) passing out to turn, the eyes close slowly: Mortality.TURN_TINT)
		boolean turning = player != null && player.hasAttached(com.jaymospowers.core.wounds.Mortality.TURN_TINT);
		black = knocked ? Math.min(1.0F, black + 1.0F / (turning ? TURN_CLOSE_TICKS : BLACK_IN_TICKS))
			: Math.max(0.0F, black - 1.0F / (line != null ? WAKE_OUT_TICKS : BLACK_OUT_TICKS));
		if (CarriedEyes.active()) {
			// (carried off out cold, the eyes come round on the shoulder: the black follows the lids, so nothing's left to lift)
			black = Math.min(black, CarriedEyes.darkness());
		}
		if (black <= 0.0F) {
			line = null;
			if (held != null) {
				net.minecraft.network.chat.Component show = held;
				held = null;
				minecraft.gui.hud.setOverlayMessage(show, false);
			}
		}
		if (scene() || down()) {
			// (and every zoned piece of ours: the body, the badge, the bars)
			com.jaymospowers.client.hud.HudZones.hideFor(100L);
		}
		beatSwellBefore = beatSwell;
		lidBefore = lid;
		if (player == null || !Downed.isDowned(player)) {
			lid = 0.0F;
			blinking = -1.0F;
			downTicks = 0;
			sinceBeat = 0.0F;
			beatSwell = 0.0F;
			return;
		}
		downTicks++;
		beatSwell = Math.max(0.0F, beatSwell - 0.12F);
		if (player.hasAttached(Downed.KNOCKED)) {
			lid = 0.0F;
			return;
		}
		blink(Downed.passedOut(player) ? -1.0F : Downed.strength(player));
		// (0.19.55) racing at first, slowing as they weaken, slowest out cold
		boolean out = Downed.passedOut(player);
		float strength = Downed.strength(player);
		float every = out ? BEAT_OUT : net.minecraft.util.Mth.lerp(strength, BEAT_SPENT, BEAT_STRONG);
		if (++sinceBeat >= every) {
			sinceBeat = 0.0F;
			beatSwell = 1.0F;
			float volume = out ? HEARTBEAT_VOLUME : net.minecraft.util.Mth.lerp(strength, BEAT_VOLUME_SPENT, BEAT_VOLUME_STRONG);
			float pitch = out ? HEARTBEAT_PITCH : net.minecraft.util.Mth.lerp(strength, HEARTBEAT_PITCH, 0.8F);
			player.level().playLocalSound(player, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, volume, pitch);
		}
	}

	/** (dw_blink) The blink's tick: slower, longer and fully shut as {@code strength} fades; none passed out (below 0). */
	private static void blink(float strength) {
		if (strength < 0.0F) {
			lid = 0.0F;
			blinking = -1.0F;
			return;
		}
		float weak = 1.0F - strength;
		float lasts = net.minecraft.util.Mth.lerp(weak, BLINK_TICKS_STRONG, BLINK_TICKS_SPENT);
		if (blinking >= 0.0F) {
			blinking++;
			if (blinking >= lasts) {
				blinking = -1.0F;
				lid = 0.0F;
				toBlink = net.minecraft.util.Mth.lerp(weak, BLINK_EVERY_STRONG, BLINK_EVERY_SPENT) * (0.7F + 0.6F * (float) Math.random());
				return;
			}
			// down fast, up slowly: shut by a third of the way through
			float t = blinking / lasts;
			float shut = t < 0.33F ? t / 0.33F : 1.0F - (t - 0.33F) / 0.67F;
			lid = shut * net.minecraft.util.Mth.lerp(weak, BLINK_DEPTH_STRONG, BLINK_DEPTH_SPENT);
		} else if (--toBlink <= 0.0F) {
			blinking = 0.0F;
		}
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		LocalPlayer player = Minecraft.getInstance().player;
		float pulse = holdPulseBefore + (holdPulse - holdPulseBefore) * delta.getGameTimeDeltaPartialTick(false);
		if (pulse > 0.0F) {
			ring(graphics, 0.0F, pulse, pulse);
		}
		DownFeel.render(graphics, delta.getGameTimeDeltaPartialTick(false));
		if (player != null && OutOfBodyClient.drifting()) {
			// a ghost's eyes: the world a little pale and blue, not the grey of the dying
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), GHOST_ALPHA << 24 | GHOST);
		} else if (player != null && Downed.isDowned(player)) {
			int alpha = Downed.passedOut(player) ? OUT_ALPHA : DOWN_ALPHA;
			alpha = alpha * Math.min(downTicks, FADE_IN_TICKS) / FADE_IN_TICKS;
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24 | GREY);
			if (!player.hasAttached(Downed.KNOCKED)) {
				float fade = Math.min(downTicks, FADE_IN_TICKS) / (float) FADE_IN_TICKS;
				float swell = beatSwellBefore + (beatSwell - beatSwellBefore) * delta.getGameTimeDeltaPartialTick(false);
				ring(graphics, Downed.strength(player), swell, fade);
				// (dw_blink) the eyes drooping shut and opening again
				float shut = lidBefore + (lid - lidBefore) * delta.getGameTimeDeltaPartialTick(false);
				if (shut > 0.0F) {
					lids(graphics, Math.min(0.99F, shut));
				}
			}
		}
	}

	/**
	 * (0.19.55) The bleeding-out ring: dark red, thickest at the edges and thinning inward, reaching further in and darker as
	 * {@code strength} fades, swelling a little on each heartbeat. Drawn as frames of bands, from the edge in.
	 */
	private static void ring(GuiGraphicsExtractor graphics, float strength, float swell, float fade) {
		ring(graphics, strength, swell, fade, RING);
	}

	/** (0.21.42) {@link #ring} in {@code rgb}. */
	private static void ring(GuiGraphicsExtractor graphics, float strength, float swell, float fade, int rgb) {
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		float weak = 1.0F - strength;
		float reach = Math.min(w, h) * net.minecraft.util.Mth.lerp(weak, RING_STRONG, RING_SPENT) * (1.0F + RING_PULSE * swell);
		float edge = net.minecraft.util.Mth.lerp(weak, RING_EDGE_STRONG, RING_EDGE_SPENT) * fade;
		float band = reach / RING_BANDS;
		for (int i = 0; i < RING_BANDS; i++) {
			float t = 1.0F - i / (float) RING_BANDS;
			int alpha = Math.round(edge * t * t);
			if (alpha <= 0) {
				continue;
			}
			int a = Math.round(i * band), b = Math.round((i + 1) * band);
			if (b <= a || a * 2 >= Math.min(w, h)) {
				continue;
			}
			int color = Math.min(255, alpha) << 24 | rgb;
			// one frame: the top and bottom strips full width, the sides between them
			graphics.fill(a, a, w - a, b, color);
			graphics.fill(a, h - b, w - a, h - a, color);
			graphics.fill(a, b, b, h - b, color);
			graphics.fill(w - b, b, w - a, h - b, color);
		}
	}

	/**
	 * (0.21.66) Andy: "make sure the eyes animate closed too". The black comes as eyelids: a lid down from the top and one up
	 * from the bottom, soft at their edges, meeting in the middle as {@code dark} reaches 1 (and parting again as it lifts),
	 * the rest of the screen dimming behind them.
	 */
	private static void lids(GuiGraphicsExtractor graphics, float dark) {
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		if (dark >= 1.0F) {
			graphics.fill(0, 0, w, h, 0xFF000000);
			return;
		}
		float eased = dark * dark * (3.0F - 2.0F * dark);
		// behind the lids, the world dims as they close
		graphics.fill(0, 0, w, h, Math.round(dark * dark * 200.0F) << 24);
		float lid = h / 2.0F * eased;
		float soft = h * LID_SOFT;
		int solid = Math.max(0, Math.round(lid - soft));
		if (solid > 0) {
			graphics.fill(0, 0, w, solid, 0xFF000000);
			graphics.fill(0, h - solid, w, h, 0xFF000000);
		}
		// the lid's edge, fading out over LID_SOFT of the screen
		int bands = 8;
		for (int i = 0; i < bands; i++) {
			int a = solid + Math.round(soft * i / bands), b = solid + Math.round(soft * (i + 1) / bands);
			if (b <= a || a >= h / 2) {
				continue;
			}
			int alpha = Math.round(255.0F * (1.0F - (i + 0.5F) / bands));
			graphics.fill(0, a, w, Math.min(b, h / 2), alpha << 24);
			graphics.fill(0, Math.max(h - b, h / 2), w, h - a, alpha << 24);
		}
	}

	/** (0.18.84) Out cold: black. */
	private static void renderBlack(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float dark = blackBefore + (black - blackBefore) * delta.getGameTimeDeltaPartialTick(false);
		if (WakeEyes.active()) {
			// (Andy's wake rule, h2) waking: the eyes' own flutter in place of the black's lift
			float shut = WakeEyes.lid(delta.getGameTimeDeltaPartialTick(false));
			if (shut > 0.0F) {
				lids(graphics, shut);
			}
		} else if (dark > 0.0F) {
			lids(graphics, dark);
		}
		// (0.21.42) dying mid-turn (Mortality.TURN_TINT): what they're becoming creeps in from the edges of the black, slowly
		// breathing, the colour of it
		LocalPlayer player = Minecraft.getInstance().player;
		Integer tint = player == null ? null : player.getAttached(com.jaymospowers.core.wounds.Mortality.TURN_TINT);
		if (tint != null && dark > 0.0F) {
			float t = (player.tickCount + delta.getGameTimeDeltaPartialTick(false)) / TURN_BREATH;
			float breath = 0.5F + 0.5F * net.minecraft.util.Mth.sin(t * net.minecraft.util.Mth.TWO_PI);
			ring(graphics, TURN_STRENGTH, breath, dark * TURN_GLOW, tint);
		}
		// going into the light: the white over the black
		float light = whiteBefore + (white - whiteBefore) * delta.getGameTimeDeltaPartialTick(false);
		if (light > 0.0F) {
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), Math.round(light * 255.0F) << 24 | WHITE);
		}
		// (0.20.94) what happened, large in the middle of it, to be read before the world comes back (and gone into the white)
		int alpha = Math.round(dark * (1.0F - light) * 255.0F);
		if (line != null && alpha > 8) {
			net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
			int width = Math.round(graphics.guiWidth() * LINE_WIDTH / LINE_SCALE);
			java.util.List<net.minecraft.util.FormattedCharSequence> rows = font.split(com.jaymospowers.core.wounds.Mortality.wakeText(player, line), width);
			graphics.pose().pushMatrix();
			graphics.pose().translate(graphics.guiWidth() / 2.0F, graphics.guiHeight() / 2.0F - rows.size() * font.lineHeight * LINE_SCALE / 2.0F);
			graphics.pose().scale(LINE_SCALE, LINE_SCALE);
			for (int i = 0; i < rows.size(); i++) {
				graphics.centeredText(font, rows.get(i), 0, i * font.lineHeight, alpha << 24 | 0xD8D8D8);
			}
			graphics.pose().popMatrix();
		}
	}
}
