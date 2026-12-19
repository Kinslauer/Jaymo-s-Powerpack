package com.jaymospowers.client.mixin;

import com.jaymospowers.client.FilmPrefs;
import com.jaymospowers.client.WheelMode;
import java.util.List;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The Films: All / Only my own / None button ({@link FilmPrefs}) and the Wheels: Hold / Tap button ({@link WheelMode}) at the
 * end of Options, Accessibility, beside the game's own
 * (Andy's accessibility picks, 2026-12-19: our switches where every Minecraft player looks for them, as well as on the
 * Settings page).
 */
@Mixin(AccessibilityOptionsScreen.class)
abstract class FilmsAccessibilityMixin extends OptionsSubScreen {
	FilmsAccessibilityMixin(Screen lastScreen, Options options, Component title) {
		super(lastScreen, options, title);
	}

	@Inject(method = "addOptions", at = @At("TAIL"))
	private void jaymospowers$films(CallbackInfo ci) {
		if (this.list == null) {
			return;
		}
		CycleButton<FilmPrefs.Mode> button = CycleButton.<FilmPrefs.Mode>builder(m -> Component.translatable("setting.jaymospowers.films." + m.id()),
				FilmPrefs.mode())
			.withValues(List.of(FilmPrefs.Mode.values()))
			.create(Component.translatable("options.jaymospowers.films"), (b, value) -> FilmPrefs.setMode(value));
		button.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.films.tooltip")));
		this.list.addBig(button);
		CycleButton<Boolean> wheels = CycleButton.<Boolean>builder(
				tap -> Component.translatable(tap ? "setting.jaymospowers.wheels.tap" : "setting.jaymospowers.wheels.hold"), WheelMode.tap())
			.withValues(List.of(false, true))
			.create(Component.translatable("options.jaymospowers.wheels"), (b, value) -> WheelMode.setTap(value));
		wheels.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.wheels.tooltip")));
		this.list.addBig(wheels);
	}
}
