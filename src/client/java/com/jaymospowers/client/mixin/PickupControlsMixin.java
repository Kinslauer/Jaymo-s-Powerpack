package com.jaymospowers.client.mixin;

import com.jaymospowers.client.PickupSettings;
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

/** The Right-click pickup: On / Off button ({@link PickupSettings}) at the end of Controls. */
@Mixin(ControlsScreen.class)
abstract class PickupControlsMixin extends OptionsSubScreen {
	PickupControlsMixin(Screen lastScreen, Options options, Component title) {
		super(lastScreen, options, title);
	}

	@Inject(method = "addOptions", at = @At("TAIL"))
	private void jaymospowers$rightClickPickup(CallbackInfo ci) {
		if (this.list == null || !PickupSettings.available()) {
			return;
		}
		CycleButton<Boolean> button = CycleButton.onOffBuilder(PickupSettings.rightClick())
			.create(Component.translatable("options.jaymospowers.pickup"), (b, value) -> PickupSettings.setRightClick(value));
		button.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.pickup.tooltip")));
		this.list.addBig(button);
	}
}
