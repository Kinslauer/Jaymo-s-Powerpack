package com.jaymospowers.client.menu;

import com.jaymospowers.client.AimCrosshair;
import com.jaymospowers.client.CraftWheelSettings;
import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.GreatHelmView;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.PickupSettings;
import com.jaymospowers.client.PowerControls;
import com.jaymospowers.client.ScreenShake;
import com.jaymospowers.client.power.zfighter.pod.ShipView;
import com.jaymospowers.client.TextureLook;
import com.jaymospowers.client.UiLook;
import com.jaymospowers.client.blood.BloodSettings;
import com.jaymospowers.client.compat.AutoHudToggle;
import com.jaymospowers.client.hud.HudArrange;
import com.jaymospowers.client.hud.TipCard;
import com.jaymospowers.client.power.nanite.NanoScreen;
import com.jaymospowers.client.power.web.WebSymbioteSettingsScreen;
import com.jaymospowers.client.power.web.WebView;
import com.jaymospowers.client.power.web.WebZipMarker;
import com.jaymospowers.client.power.zfighter.ZFighterClientConfig;
import com.jaymospowers.client.power.zfighter.ZFighterImpactFramesClient;
import com.jaymospowers.client.rig.RigFlightFeel;
import com.jaymospowers.client.rig.RigImpact;
import com.jaymospowers.client.sound.SoundBrowserScreen;
import com.jaymospowers.client.sound.SoundTuning;
import com.jaymospowers.client.wounds.WoundColours;
import com.jaymospowers.core.Sitting;
import com.jaymospowers.fight.GrabPick;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.web.WebSymbiote;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * Powers' rows on the Settings page ({@link SettingsScreen}): every setting a player keeps for themselves, each one the same
 * switch its button, key or command already sets, so those keep working. Settings that are a page of their own (the HUD
 * layout, the sound browser, the symbiote's and the nanites' menus) are links to that page.
 */
final class SettingsCatalog {
	/** The screen shake strengths to step through (percent, as {@code /shake} takes them). */
	static final int[] SHAKE = {0, 25, 50, 75, 100, 150, 200};
	static final int[] SWAY = {0, 25, 50, 75, 100, 125, 150};
	/** The blood amount's and stain opacity's steps here (percent; Video Settings has them as sliders). */
	static final int[] BLOOD = {0, 25, 50, 75, 100, 125, 150, 175, 200};
	static final int[] OPACITY = {30, 40, 50, 60, 70, 80, 90, 100};
	/** The far sounds' loudness steps (percent). */
	static final int[] FAR = {0, 25, 50, 75, 100};
	/** The hit reaction strengths to step through: none, then the gore presets' own (Light, Cinematic, Brutal). */
	static final float[] REACTIONS = {0.0F, 0.6F, 1.0F, 1.4F};

	private SettingsCatalog() {
	}

	private static Component t(String key) {
		return Component.translatable("setting.jaymospowers." + key);
	}

	private static Component section(String id) {
		return Component.translatable("menu.jaymospowers.settings.section." + id);
	}

	private static List<Component> onOff() {
		return List.of(Component.translatable("menu.jaymospowers.settings.on"), Component.translatable("menu.jaymospowers.settings.off"));
	}

	private static final BooleanSupplier ALWAYS = () -> true;

	/** A switch that's on or off. */
	private static void toggle(String section, String key, BooleanSupplier on, Consumer<Boolean> set, BooleanSupplier shown, boolean nextStart) {
		MenuTabs.setting(section(section), t(key), t(key + ".tip"), SettingsCatalog::onOff, () -> on.getAsBoolean() ? 0 : 1,
			i -> set.accept(i == 0), shown, nextStart);
	}

	private static void toggle(String section, String key, BooleanSupplier on, Consumer<Boolean> set) {
		toggle(section, key, on, set, ALWAYS, false);
	}

	/** A switch with its own named choices, {@code key.<choice>}. */
	private static void choice(String section, String key, String[] choices, IntSupplier current, IntConsumer pick, BooleanSupplier shown,
		boolean nextStart) {
		List<Component> names = new ArrayList<>();
		for (String c : choices) {
			names.add(t(key + "." + c));
		}
		MenuTabs.setting(section(section), t(key), t(key + ".tip"), () -> names, current, pick, shown, nextStart);
	}

	private static void link(String section, String key, Runnable open, BooleanSupplier shown) {
		MenuTabs.settingLink(section(section), t(key), t(key + ".tip"), open, shown);
	}

	private static LocalPlayer player() {
		return Minecraft.getInstance().player;
	}

	/** The menu look: 0 Reason (its retextures and dark screens), 1 Charcoal, 2 Vanilla light (both on the game's own textures). */
	static int screenLook() {
		return !TextureLook.vanilla() ? 0 : UiLook.dark() ? 1 : 2;
	}

	/** Picks a menu look: the texture look switches (and reloads) only when it changes; the screens follow from the next start. */
	static void setScreenLook(int look) {
		boolean vanilla = look > 0;
		if (vanilla) {
			UiLook.set(look == 1);
		}
		if (vanilla != TextureLook.vanilla()) {
			TextureLook.set(Minecraft.getInstance(), vanilla);
		}
	}

	/** The index in {@code steps} nearest {@code value}. */
	private static int nearest(float[] steps, float value) {
		int best = 0;
		for (int i = 1; i < steps.length; i++) {
			if (Math.abs(steps[i] - value) < Math.abs(steps[best] - value)) {
				best = i;
			}
		}
		return best;
	}

	static void init() {
		// ---- accessibility (Andy's pick b6, 2026-12-19): the same switches as in their own sections below, together at the
		// top so a player who needs them finds them; and the game's own Accessibility settings ----
		reducedMotion("access");
		flashes("access");
		shake("access");
		toggle("access", "impact_frames", ZFighterImpactFramesClient::enabled, ZFighterImpactFramesClient::set);
		colourBlind("access");
		// wheels held or tapped open, and which films take the camera (Andy's accessibility picks, 2026-12-19)
		choice("access", "wheels", new String[] {"hold", "tap"}, () -> com.jaymospowers.client.WheelMode.tap() ? 1 : 0,
			i -> com.jaymospowers.client.WheelMode.setTap(i == 1), ALWAYS, false);
		choice("access", "films", new String[] {"all", "own", "none"}, () -> com.jaymospowers.client.FilmPrefs.mode().ordinal(),
			i -> com.jaymospowers.client.FilmPrefs.setMode(com.jaymospowers.client.FilmPrefs.Mode.values()[i]), ALWAYS, false);
		toggle("access", "hints", TipCard::enabled, TipCard::setEnabled);
		link("access", "game_accessibility", SettingsCatalog::openGameAccessibility, ALWAYS);

		// ---- the look ----
		// (Andy's UI overhaul pick h2, 2026-12-30: the three menu looks in one row, beside the HUD style)
		choice("look", "screen_look", new String[] {"reason", "charcoal", "light"}, SettingsCatalog::screenLook, SettingsCatalog::setScreenLook,
			ALWAYS, true);
		choice("look", "hud_look", new String[] {"auto", "ours", "vanilla"}, com.jaymospowers.client.hud.HudLook::picked,
			com.jaymospowers.client.hud.HudLook::set, ALWAYS, true);
		choice("look", "menu_look", new String[] {"bar", "side"}, () -> MenuTabs.side() ? 1 : 0, i -> MenuTabs.setLook(i == 1), ALWAYS, false);
		toggle("look", "low_end", LowEndMode::on, on -> LowEndMode.set(Minecraft.getInstance(), on));

		// ---- camera and motion ----
		reducedMotion("motion");
		flashes("motion");
		toggle("motion", "screen_motion", com.jaymospowers.client.ui.ScreenMotion::on, com.jaymospowers.client.ui.ScreenMotion::set);
		shake("motion");
		shipSway("motion");
		toggle("motion", "web_lean", WebView::leans, WebView::setLeans);
		toggle("motion", "web_over", WebView::turnsOver, WebView::setTurnsOver);
		toggle("motion", "web_flips", WebView::flips, WebView::setFlips);
		choice("motion", "hit_reactions", new String[] {"none", "light", "normal", "strong"}, () -> nearest(REACTIONS, MotionSettings.reactionScale()),
			i -> MotionSettings.setReactionScale(REACTIONS[i]), ALWAYS, false);
		toggle("motion", "impact_frames", ZFighterImpactFramesClient::enabled, ZFighterImpactFramesClient::set);
		choice("motion", "boxing_blur", new String[] {"blur", "vignette"}, () -> com.jaymospowers.client.boxing.BoxingBlur.vignette() ? 1 : 0,
			i -> com.jaymospowers.client.boxing.BoxingBlur.setVignette(i == 1), ALWAYS, false);
		// which films take the camera (Andy's accessibility picks, 2026-12-19); also in Options, Accessibility
		choice("motion", "films", new String[] {"all", "own", "none"}, () -> com.jaymospowers.client.FilmPrefs.mode().ordinal(),
			i -> com.jaymospowers.client.FilmPrefs.setMode(com.jaymospowers.client.FilmPrefs.Mode.values()[i]), ALWAYS, false);
		toggle("motion", "move_camera", com.jaymospowers.client.MoveCamera::enabled, com.jaymospowers.client.MoveCamera::setEnabled);
		toggle("motion", "helm_view", GreatHelmView::on, GreatHelmView::set);

		// ---- blood ----
		// the three presets, and "custom" only while the blood and gore match none of them, so a click steps light,
		// cinematic, brutal and round again (from custom, on to light; a right click, back to brutal)
		MenuTabs.setting(section("blood"), t("gore"), t("gore.tip"), () -> {
			List<Component> out = new ArrayList<>();
			for (String c : new String[] {"light", "cinematic", "brutal"}) {
				out.add(t("gore." + c));
			}
			if (BloodSettings.preset() == null) {
				out.add(t("gore.custom"));
			}
			return out;
		}, () -> {
			BloodSettings.Preset preset = BloodSettings.preset();
			return preset == null ? BloodSettings.Preset.values().length : preset.ordinal();
		}, i -> BloodSettings.set(BloodSettings.Preset.values()[Math.min(i, BloodSettings.Preset.values().length - 1)]), ALWAYS, false);
		MenuTabs.setting(section("blood"), t("blood"), t("blood.tip"), () -> {
			List<Component> out = new ArrayList<>();
			for (int p : BLOOD) {
				out.add(p == 0 ? Component.translatable("menu.jaymospowers.settings.off") : Component.literal(p + "%"));
			}
			return out;
		}, () -> nearest(toFloats(BLOOD), BloodSettings.percent()), i -> BloodSettings.setPercent(BLOOD[i]), ALWAYS, false);
		MenuTabs.setting(section("blood"), t("blood_opacity"), t("blood_opacity.tip"), () -> {
			List<Component> out = new ArrayList<>();
			for (int p : OPACITY) {
				out.add(Component.literal(p + "%"));
			}
			return out;
		}, () -> nearest(toFloats(OPACITY), BloodSettings.opacity()), i -> BloodSettings.setOpacity(OPACITY[i]), ALWAYS, false);
		toggle("blood", "streamer_safe", BloodSettings::streamerSafe, BloodSettings::setStreamerSafe);
		colourBlind("blood");

		// ---- the HUD and hints ----
		toggle("hud", "hints", TipCard::enabled, TipCard::setEnabled);
		toggle("hud", "auto_hud", AutoHudToggle::on, AutoHudToggle::set, AutoHudToggle::available, false);
		String[] styles = new String[AimCrosshair.Style.values().length];
		for (AimCrosshair.Style s : AimCrosshair.Style.values()) {
			styles[s.ordinal()] = s.id();
		}
		choice("hud", "crosshair_weapon", styles, () -> AimCrosshair.style(true).ordinal(),
			i -> AimCrosshair.setStyle(true, AimCrosshair.Style.values()[i]), ALWAYS, false);
		choice("hud", "crosshair_hand", styles, () -> AimCrosshair.style(false).ordinal(),
			i -> AimCrosshair.setStyle(false, AimCrosshair.Style.values()[i]), ALWAYS, false);
		toggle("hud", "crosshair_zoom", AimCrosshair::zoomShrinks, AimCrosshair::setZoom);
		toggle("hud", "zfighter_numbers", () -> !ZFighterClientConfig.getHudHideNumbers(), on -> ZFighterClientConfig.setHudHideNumbers(!on));
		toggle("hud", "zip_marker", WebZipMarker::enabled, WebZipMarker::setEnabled);
		String[] controls = new String[PowerControls.Mode.values().length];
		for (PowerControls.Mode m : PowerControls.Mode.values()) {
			controls[m.ordinal()] = m.id();
		}
		choice("hud", "power_controls", controls, () -> PowerControls.mode().ordinal(), i -> PowerControls.setMode(PowerControls.Mode.values()[i]), ALWAYS,
			false);
		link("hud", "arrange_hud", HudArrange::open, () -> player() != null);

		// ---- fighting ----
		choice("fighting", "grab", new String[] {"grapple", "carry"}, () -> player() == null ? 0 : GrabPick.of(player()), i -> {
			if (ClientPlayNetworking.canSend(GrabPick.Pick.TYPE)) {
				ClientPlayNetworking.send(new GrabPick.Pick(i));
			}
		}, () -> player() != null && ClientPlayNetworking.canSend(GrabPick.Pick.TYPE), false);

		// ---- moving ----
		MenuTabs.setting(section("moving"), t("fall_pose"), t("fall_pose.tip"), () -> {
			List<Component> out = new ArrayList<>();
			out.add(Component.translatable("setting.jaymospowers.fall_pose.random"));
			for (int i = 0; i < Sitting.FALL_POSES; i++) {
				out.add(Component.translatable("setting.jaymospowers.fall_pose." + i));
			}
			return out;
		}, () -> {
			LocalPlayer player = player();
			Integer pick = player == null ? null : player.getAttached(Sitting.FALL_POSE);
			return pick == null || pick < 0 || pick >= Sitting.FALL_POSES ? 0 : pick + 1;
		}, i -> {
			if (ClientPlayNetworking.canSend(Sitting.FallPick.TYPE)) {
				ClientPlayNetworking.send(new Sitting.FallPick(i - 1));
			}
		}, () -> player() != null && ClientPlayNetworking.canSend(Sitting.FallPick.TYPE), false);
		choice("moving", "flight_mode", new String[] {"combat", "travel"}, () -> ZFighterClientConfig.getFlightTravelMode() ? 1 : 0,
			i -> ZFighterClientConfig.setFlightTravelMode(i == 1), ALWAYS, false);
		toggle("moving", "flight_lock", ZFighterClientConfig::getFlightModeLocked, ZFighterClientConfig::setFlightModeLocked);
		toggle("moving", "rig_take_off", RigFlightFeel::jetStart, on -> {
			if (on != RigFlightFeel.jetStart()) {
				RigFlightFeel.toggleJetStart();
			}
		});
		toggle("moving", "pickup", PickupSettings::rightClick, PickupSettings::setRightClick, PickupSettings::available, false);
		toggle("moving", "craft_wheel", CraftWheelSettings::on, CraftWheelSettings::set, CraftWheelSettings::available, false);

		// ---- sound ----
		toggle("sound", "thinning", SoundTuning::thinning, SoundTuning::setThinning);
		MenuTabs.setting(section("sound"), t("far_sounds"), t("far_sounds.tip"), () -> {
			List<Component> out = new ArrayList<>();
			for (int p : FAR) {
				out.add(p == 0 ? Component.translatable("menu.jaymospowers.settings.off") : Component.literal(p + "%"));
			}
			return out;
		}, () -> nearest(toFloats(FAR), SoundTuning.far() * 100.0F), i -> SoundTuning.setFar(FAR[i] / 100.0F), ALWAYS, false);
		toggle("sound", "slow_beat", RigImpact::slowBeat, on -> {
			if (on != RigImpact.slowBeat()) {
				RigImpact.toggleSlowBeat();
			}
		});
		link("sound", "sounds", () -> Minecraft.getInstance().gui.setScreen(new SoundBrowserScreen(null)), ALWAYS);

		// ---- powers' own pages ----
		link("powers", "symbiote", () -> WebSymbioteSettingsScreen.open(new SettingsScreen()),
			() -> player() != null && WebSymbiote.isBonded(player()));
		link("powers", "nanites", () -> Minecraft.getInstance().gui.setScreen(new NanoScreen(null)),
			() -> player() != null && NanoAttachments.get(player()).absorbed());

		// ---- testing: /unlockall as buttons, for ops and a single player world's owner, as the command is (Andy's picks, 2026-12-17) ----
		BooleanSupplier op = () -> player() != null && (Minecraft.getInstance().hasSingleplayerServer()
			|| player().permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER));
		choice("testing", "unlock_all", new String[] {"go"}, () -> 0, i -> command("unlockall"), op, false);
		choice("testing", "unlock_all_undo", new String[] {"go"}, () -> 0, i -> command("unlockall undo"), op, false);
		// /maxworld (Kingdoms): the world at its top tier with nothing held back, and its undo
		BooleanSupplier kingdomsOp = () -> op.getAsBoolean() && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
		choice("testing", "max_world", new String[] {"go"}, () -> 0, i -> command("maxworld"), kingdomsOp, false);
		choice("testing", "max_world_undo", new String[] {"go"}, () -> 0, i -> command("maxworld undo"), kingdomsOp, false);
	}

	private static void reducedMotion(String section) {
		toggle(section, "reduced_motion", MotionSettings::reduced, MotionSettings::setReduced);
	}

	/** The Flashes setting (Andy's pick b1, 2026-12-19): Full, Soft or Off ({@link FlashSettings}). */
	private static void flashes(String section) {
		choice(section, "flashes", new String[] {"full", "soft", "off"}, FlashSettings::mode, FlashSettings::setMode, ALWAYS, false);
	}

	private static void shake(String section) {
		MenuTabs.setting(section(section), t("shake"), t("shake.tip"), () -> {
			List<Component> out = new ArrayList<>();
			for (int p : SHAKE) {
				out.add(p == 0 ? Component.translatable("menu.jaymospowers.settings.off") : Component.literal(p + "%"));
			}
			return out;
		}, () -> nearest(toFloats(SHAKE), ScreenShake.percent()), i -> ScreenShake.setPercent(SHAKE[i]), ALWAYS, false);
	}

	/** How much the view leans and shakes while you fly a ship (Andy, 2026-12-26: "a slider for how much", down to none). */
	private static void shipSway(String section) {
		MenuTabs.setting(section(section), t("ship_sway"), t("ship_sway.tip"), () -> {
			List<Component> out = new ArrayList<>();
			for (int p : SWAY) {
				out.add(p == 0 ? Component.translatable("menu.jaymospowers.settings.off") : Component.literal(p + "%"));
			}
			return out;
		}, () -> nearest(toFloats(SWAY), ShipView.percent()), i -> ShipView.setPercent(SWAY[i]), ALWAYS, false);
	}

	/** Colour-blind colours (Andy's pick b4, 2026-12-19): the wounds panel's and the fight's, one switch ({@link WoundColours}). */
	private static void colourBlind(String section) {
		toggle(section, "wound_colours", WoundColours::on, on -> {
			if (on != WoundColours.on()) {
				WoundColours.toggle();
			}
		});
	}

	/** The game's own Accessibility settings (subtitles, text backgrounds, the narrator), back to this page after. */
	private static void openGameAccessibility() {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen(new SettingsScreen(), minecraft.options));
	}

	/** Sends {@code command} as the player (the server checks who may). */
	private static void command(String command) {
		LocalPlayer player = player();
		if (player != null) {
			player.connection.sendCommand(command);
		}
	}

	private static float[] toFloats(int[] ints) {
		float[] out = new float[ints.length];
		for (int i = 0; i < ints.length; i++) {
			out[i] = ints[i];
		}
		return out;
	}
}
