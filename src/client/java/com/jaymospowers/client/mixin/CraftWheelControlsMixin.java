package com.jaymospowers.client.mixin;

import com.jaymospowers.client.CraftWheelSettings;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Crafting wheel: On / Off button ({@link CraftWheelSettings}) at the end of Controls. */
@Mixin(ControlsScreen.class)
abstract class CraftWheelControlsMixin extends OptionsSubScreen {
	CraftWheelControlsMixin(Screen lastScreen, Options options, Component title) {
		super(lastScreen, options, title);
	}

	@Inject(method = "addOptions", at = @At("TAIL"))
	private void jaymospowers$craftWheel(CallbackInfo ci) {
		if (this.list == null || !CraftWheelSettings.available()) {
			return;
		}
		CycleButton<Boolean> button = CycleButton.onOffBuilder(CraftWheelSettings.on())
			.create(Component.translatable("options.jaymospowers.craft_wheel"), (b, value) -> CraftWheelSettings.set(value));
		button.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.craft_wheel.tooltip")));
		this.list.addBig(button);
	}
}
