package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.client.footing.GeoFootingSetting;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Smooth creatures: On / Off button ({@link GeoFootingSetting}) at the end of Video Settings. */
@Mixin(VideoSettingsScreen.class)
abstract class GeoFootingVideoSettingsMixin extends OptionsSubScreen {
	GeoFootingVideoSettingsMixin(Screen lastScreen, Options options, Component title) {
		super(lastScreen, options, title);
	}

	@Inject(method = "addOptions", at = @At("TAIL"))
	private void jaymoskitchen$creatures(CallbackInfo ci) {
		if (this.list == null) {
			return;
		}
		CycleButton<Boolean> button = CycleButton.onOffBuilder(GeoFootingSetting.on())
			.create(Component.translatable("options.jaymoskitchen.creatures"), (b, value) -> GeoFootingSetting.set(value));
		button.setTooltip(Tooltip.create(Component.translatable("options.jaymoskitchen.creatures.tooltip")));
		this.list.addBig(button);
	}
}
