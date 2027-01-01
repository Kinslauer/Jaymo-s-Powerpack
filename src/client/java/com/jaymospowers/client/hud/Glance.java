package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.compat.AutoHudToggle;
import com.mojang.blaze3d.platform.InputConstants;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * HUD-less play's Glance key (Andy's UI overhaul picks, 2026-12-30: d3 "hold a key to see every number", g1 "hold Caps
 * Lock", n1 and n2). While it's held every number fades in, in its usual place, over {@link HudStyle#FADE_MS}: the quiet
 * pieces of the zones ({@link HudZones#QUIET}), the body block ({@link BodyBlock}), the effect icons, Auto HUD's own bars
 * and hotbar (its peek), Jade's whole panel and Ember's Atlas's coordinate lines, plus a line under the awareness eye with
 * where you are and your coordinates. Let go and they fade out. Time doesn't stop: it's a look, not a menu.
 * <p>
 * HUD-less play itself ({@link #hudless}) is on while Auto HUD is (the Settings page's "Hide the HUD until it matters",
 * {@code /autohud}); without Auto HUD it's on. Kingdoms and Kitchen read both through the object share
 * ({@code jaymos:hudless}, {@code jaymos:glance}); Kitchen alone (Vanilla+) has no Glance, so nothing there waits
 * (Andy's pick p3).
 */
public final class Glance {
	/** The Glance key (Caps Lock), or null before {@link #init}. */
	public static @Nullable KeyMapping KEY;
	/** Auto HUD keeps a bar up this long after it changes (ticks): Andy's pick d3, 3 s (Auto HUD's own default is 2 s). */
	static final int REVEAL_TICKS = 60;
	/** Auto HUD's own default reveal time (ticks): only that is raised to {@link #REVEAL_TICKS}, never a player's own pick. */
	static final int AUTO_HUD_DEFAULT_TICKS = 40;
	/** Glance's numbers are drawn a little dimmed (Andy's pick n2), so a fight behind them stays readable. */
	static final float DIM = 0.85F;
	/** The where-you-are line's row in the top zone (under the awareness eye). */
	static final int PLACE_ROW = 40;
	private static final String PLACE_PIECE = "jaymospowers:glance_place";

	private static boolean held;
	/** When {@link #held} last flipped (ms). */
	private static long flipped;
	private static boolean peeking;
	/** Whether HUD-less play is on, read once a tick (Auto HUD is asked by reflection). */
	private static boolean hudless = true;
	private static @Nullable MethodHandle peek;
	private static boolean looked;
	/** Whether a screen was open last tick: Auto HUD's own settings put its watch on effects back ({@link #quietEffects}). */
	private static boolean inScreen;

	private Glance() {
	}

	public static void init() {
		KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.glance", InputConstants.KEY_CAPSLOCK,
			JaymosPowersClient.CATEGORY));
		FabricLoader.getInstance().getObjectShare().put("jaymos:hudless", (BooleanSupplier)Glance::hudless);
		FabricLoader.getInstance().getObjectShare().put("jaymos:glance", (DoubleSupplier)Glance::fade);
		ClientTickEvents.END_CLIENT_TICK.register(Glance::tick);
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
			revealTime();
			quietEffects();
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, JaymosPowers.id("glance_place"), Glance::drawPlace);
		// the effect icons wait for Glance (pick e2); the ones that change how you play show on the body block
		HudElementRegistry.replaceElement(VanillaHudElements.MOB_EFFECTS, old -> (graphics, delta) -> {
			if (!hudless || fade() > 0.0F) {
				old.extractRenderState(graphics, delta);
			}
		});
	}

	/** Whether HUD-less play is on: the quiet pieces wait for Glance or a change. */
	public static boolean hudless() {
		return hudless;
	}

	/** Whether the Glance key is held now. */
	public static boolean held() {
		return held;
	}

	/** How far in Glance is: 0 (not held, or faded out) to 1 (held and faded in). */
	public static float fade() {
		long ms = System.currentTimeMillis() - flipped;
		return HudStyle.fade(ms, held);
	}

	/** How far down the top right corner the effect icons reach just now (gui px; 0 with none shown): vanilla's two rows, good over bad. */
	static int effectsFoot(LocalPlayer player) {
		float seen = hudless ? fade() : 1.0F;
		if (seen <= 0.0F) {
			return 0;
		}
		int foot = 0;
		for (net.minecraft.world.effect.MobEffectInstance effect : player.getActiveEffects()) {
			if (effect.showIcon()) {
				foot = Math.max(foot, effect.getEffect().value().isBeneficial() ? 25 : 51);
			}
		}
		return Math.round(foot * seen);
	}

	private static void tick(Minecraft minecraft) {
		hudless = !AutoHudToggle.available() || AutoHudToggle.on();
		if (minecraft.gui.screen() != null) {
			inScreen = true;
		} else if (inScreen) {
			inScreen = false;
			quietEffects();
		}
		LocalPlayer player = minecraft.player;
		boolean now = KEY != null && KEY.isDown() && player != null && minecraft.gui.screen() == null;
		if (now != held) {
			// (let go mid-fade: it fades out from where it got to)
			long ms = System.currentTimeMillis();
			float at = fade();
			held = now;
			flipped = ms - Math.round(HudStyle.FADE_MS * (now ? fadeTimeFor(at) : fadeTimeFor(1.0F - at)));
		}
		if (held) {
			peek(true);
			peeking = true;
		} else if (peeking) {
			peek(false);
			peeking = false;
		}
	}

	/** The share of the fade's time (0-1) that eases to {@code at}: the eased curve's inverse. */
	private static float fadeTimeFor(float at) {
		return 1.0F - (float)Math.sqrt(Math.max(0.0F, 1.0F - Math.max(0.0F, Math.min(1.0F, at))));
	}

	/** Auto HUD's peek: every bar and the hotbar up while true; back to hiding as usual once false. */
	private static void peek(boolean on) {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("autohud")) {
				try {
					peek = MethodHandles.publicLookup().findStatic(Class.forName("mod.crend.autohud.hud.Hud"), "peekHud",
						MethodType.methodType(void.class, boolean.class));
				} catch (ReflectiveOperationException | RuntimeException e) {
					JaymosPowers.LOGGER.warn("Auto HUD's peek wasn't found; Glance won't bring its bars up", e);
				}
			}
		}
		if (peek != null) {
			try {
				peek.invoke(on);
			} catch (Throwable e) {
				// not set up yet (no world): next tick
			}
		}
	}

	/** Auto HUD's reveal time goes from its own default (2 s) to 3 s, Andy's pick d3; a player's own pick stays. */
	private static void revealTime() {
		if (!FabricLoader.getInstance().isModLoaded("autohud")) {
			return;
		}
		try {
			Object config = Class.forName("mod.crend.autohud.AutoHud").getMethod("config").invoke(null);
			java.lang.reflect.Field ticks = config.getClass().getField("ticksRevealed");
			if (ticks.getInt(config) == AUTO_HUD_DEFAULT_TICKS) {
				ticks.setInt(config, REVEAL_TICKS);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Auto HUD's reveal time wasn't found; it keeps its own", e);
		}
	}

	/**
	 * Auto HUD sees every running effect as a change each tick (its time left went down), and a change keeps whatever bars
	 * are up, up: with any effect on you the hotbar and bars never went away again after Glance or a hit. The effect icons
	 * wait for Glance anyway (pick e2), which reveals every part itself, so Auto HUD stops watching effects. Asked again whenever a screen shuts:
	 * saving Auto HUD's settings reads its own choice back in.
	 */
	private static void quietEffects() {
		if (!FabricLoader.getInstance().isModLoaded("autohud")) {
			return;
		}
		try {
			Object effects = Class.forName("mod.crend.autohud.hud.element.HudElements").getField("STATUS_EFFECTS").get(null);
			Object config = effects.getClass().getField("config").get(effects);
			config.getClass().getField("onChange").setBoolean(config, false);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Auto HUD's effect icons weren't found; an effect may keep its bars up", e);
		}
	}

	/** Under the awareness eye while Glance is held: where you are and your coordinates (pick n1). */
	private static void drawPlace(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		float fade = fade();
		if (player == null || minecraft.level == null || fade <= 0.0F || !hudless) {
			return;
		}
		BlockPos pos = player.blockPosition();
		Component place = minecraft.level.getBiome(pos).unwrapKey()
			.map(key -> (Component)Component.translatable(net.minecraft.util.Util.makeDescriptionId("biome", key.identifier())))
			.orElse(Component.empty());
		Component line = Component.translatable("hud.jaymospowers.glance.place", place, pos.getX(), pos.getY(), pos.getZ());
		Font font = minecraft.font;
		int w = font.width(line) + 8, h = 13;
		int[] at = HudZones.place(HudZones.TOP, PLACE_PIECE, PLACE_ROW, w, h);
		if (at == null) {
			return;
		}
		int y = at[1] + HudStyle.slide(fade);
		float alpha = fade * DIM;
		HudStyle.plate(graphics, at[0], y, w, h, HudStyle.alpha(HudStyle.PLATE_SOFT, alpha), 0);
		HudStyle.centred(graphics, font, line, at[0] + w / 2, y + 3, HudStyle.alpha(HudStyle.TEXT, alpha));
	}

	static Identifier id(String path) {
		return JaymosPowers.id(path);
	}
}
