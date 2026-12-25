package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.scenes.VoiceEars;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Kingdoms' rows on Jaymo's Powers' Settings page (Andy, 2026-12-10: "add a settings tab to the H menu with all our
 * configs"), added by reflection ({@code MenuTabs.setting}) so Kingdoms never compiles against Powers. Each is the same
 * switch its own button or command sets, so those keep working.
 */
final class KingdomsSettings {
	private KingdomsSettings() {
	}

	private static Component t(String key) {
		return Component.translatable("setting.jaymoskingdoms." + key);
	}

	private static Supplier<List<Component>> choices(String key, String... names) {
		List<Component> out = new java.util.ArrayList<>();
		for (String n : names) {
			out.add(t(key + "." + n));
		}
		return () -> out;
	}

	private static Supplier<List<Component>> onOff() {
		List<Component> out = List.of(Component.translatable("menu.jaymospowers.settings.on"), Component.translatable("menu.jaymospowers.settings.off"));
		return () -> out;
	}

	static void register() {
		Method setting;
		try {
			setting = Class.forName(MenuCompat.MENU).getMethod("setting", Component.class, Component.class, Component.class, Supplier.class,
				IntSupplier.class, IntConsumer.class, BooleanSupplier.class, boolean.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			// an older Powers without the Settings page: the buttons and commands still work
			return;
		}
		Component section = t("section");
		toggle(setting, section, "darkvision", () -> !DarkvisionSetting.off(), on -> {
			if (on == DarkvisionSetting.off()) {
				DarkvisionSetting.flip();
			}
		}, () -> com.jaymoskingdoms.Darkvision.has(Minecraft.getInstance().player));
		add(setting, section, "narrator", choices("narrator", "speaking", "squelched"), () -> NarratorSetting.squelched() ? 1 : 0, i -> {
			if ((i == 1) != NarratorSetting.squelched()) {
				NarratorSetting.flip();
			}
		}, () -> true);
		add(setting, section, "story_music", choices("story_music", "playing", "stopped"), () -> NarratorSetting.musicStopped() ? 1 : 0, i -> {
			if ((i == 1) != NarratorSetting.musicStopped()) {
				NarratorSetting.flipMusic();
			}
		}, () -> true);
		toggle(setting, section, "microphone", VoiceEars::enabled, VoiceEars::setEnabled, VoiceEars::possible);
		toggle(setting, section, "cuddle_shot", CuddleClient::shotOn, CuddleClient::setShot, () -> true);
		toggle(setting, section, "cuddle_hearts", CuddleClient::heartsOn, CuddleClient::setHearts, () -> true);
		// (Andy's accessibility pick i4, 2026-12-19) under Powers' HUD and hints, and its Accessibility section too
		for (String under : new String[] {"access", "hud"}) {
			Component powers = Component.translatable("menu.jaymospowers.settings.section." + under);
			add(setting, powers, "speech_size", choices("speech_size", "normal", "large", "larger"), SpeechSettings::size, SpeechSettings::setSize,
				() -> true);
			add(setting, powers, "reading_time", choices("reading_time", "normal", "slower", "slowest"), SpeechSettings::reading,
				SpeechSettings::setReading, () -> true);
		}
		// (Andy's crouch overlay picks c8 and t1, 2026-12-22)
		Component hud = Component.translatable("menu.jaymospowers.settings.section.hud");
		toggle(setting, hud, "stealth_ring", StealthHudSettings::ring, StealthHudSettings::setRing, () -> true);
		add(setting, hud, "stealth_ring_size", choices("stealth_ring_size", "small", "normal", "large"), StealthHudSettings::ringSize,
			StealthHudSettings::setRingSize, StealthHudSettings::ring);
		add(setting, hud, "stealth_eye_size", choices("stealth_eye_size", "normal", "large", "largest"), StealthHudSettings::eyeSize,
			StealthHudSettings::setEyeSize, () -> true);
		// (Andy's pick s1, 2026-12-25) the hail's prompts and the talk's answers
		add(setting, hud, "talk_size", choices("talk_size", "small", "normal", "large"), TalkSettings::size, TalkSettings::setSize, () -> true);
	}

	private static void toggle(Method setting, Component section, String key, BooleanSupplier on, Consumer<Boolean> set, BooleanSupplier shown) {
		add(setting, section, key, onOff(), () -> on.getAsBoolean() ? 0 : 1, i -> set.accept(i == 0), shown);
	}

	private static void add(Method setting, Component section, String key, Supplier<List<Component>> choices, IntSupplier current, IntConsumer pick,
		BooleanSupplier shown) {
		try {
			setting.invoke(null, section, t(key), t(key + ".tip"), choices, current, pick, shown, false);
		} catch (ReflectiveOperationException | LinkageError e) {
			// left off the page; its button or command still sets it
		}
	}
}
