package com.jaymospowers.client.mixin;

import com.jaymospowers.client.blood.BloodSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractSliderButton;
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

/** The Blood amount (0 to 200%) and stain opacity (30 to 100%) sliders, the gore presets (Light, Cinematic, Brutal) and Streamer safe ({@link BloodSettings}) at the end of Video Settings. */
@Mixin(VideoSettingsScreen.class)
abstract class BloodVideoSettingsMixin extends OptionsSubScreen {
	BloodVideoSettingsMixin(Screen lastScreen, Options options, Component title) {
		super(lastScreen, options, title);
	}

	@Inject(method = "addOptions", at = @At("TAIL"))
	private void jaymospowers$bloodAmount(CallbackInfo ci) {
		if (this.list == null) {
			return;
		}
		// Andy's sliders: how much blood (0 to 200%, 0 is off) and how opaque its stains are (30 to 100%)
		PercentSlider amount = new PercentSlider("options.jaymospowers.blood", 0, BloodSettings.MOST, BloodSettings.percent(),
			BloodSettings::setPercent);
		amount.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.blood.tooltip")));
		this.list.addBig(amount);
		PercentSlider opacity = new PercentSlider("options.jaymospowers.blood_opacity", BloodSettings.OPACITY_LEAST, BloodSettings.OPACITY_MOST,
			BloodSettings.opacity(), BloodSettings::setOpacity);
		opacity.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.blood_opacity.tooltip")));
		this.list.addBig(opacity);
		// the gore presets: each sets the blood amount above (and the gore level)
		BloodSettings.Preset current = BloodSettings.preset();
		CycleButton<BloodSettings.Preset> presets = CycleButton.builder(BloodSettings.Preset::label,
				current != null ? current : BloodSettings.Preset.CINEMATIC)
			.withValues(BloodSettings.Preset.values())
			.create(Component.translatable("options.jaymospowers.gore"), (b, value) -> {
				BloodSettings.set(value);
				amount.set(value.amount.percent());
			});
		presets.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.gore.tooltip")));
		this.list.addBig(presets);
		CycleButton<Boolean> safe = CycleButton.onOffBuilder(BloodSettings.streamerSafe())
			.create(Component.translatable("options.jaymospowers.streamer_safe"), (b, value) -> BloodSettings.setStreamerSafe(value));
		safe.setTooltip(Tooltip.create(Component.translatable("options.jaymospowers.streamer_safe.tooltip")));
		this.list.addBig(safe);
	}

	/** A slider from {@code least} to {@code most} percent in steps of {@link BloodSettings#STEP}, "Off" at 0. */
	private static final class PercentSlider extends AbstractSliderButton {
		private final String key;
		private final int least, most;
		private final java.util.function.IntConsumer set;

		PercentSlider(String key, int least, int most, int now, java.util.function.IntConsumer set) {
			super(0, 0, 310, 20, Component.empty(), (now - least) / (double) (most - least));
			this.key = key;
			this.least = least;
			this.most = most;
			this.set = set;
			this.updateMessage();
		}

		private int percent() {
			int raw = (int) Math.round(this.least + this.value * (this.most - this.least));
			return Math.clamp(Math.round(raw / (float) BloodSettings.STEP) * BloodSettings.STEP, this.least, this.most);
		}

		/** Moves it to {@code percent} (a preset picked). */
		void set(int percent) {
			this.value = (percent - this.least) / (double) (this.most - this.least);
			this.updateMessage();
		}

		@Override
		protected void updateMessage() {
			int p = this.percent();
			this.setMessage(Component.translatable(this.key).append(": ")
				.append(p == 0 ? Component.translatable("options.jaymospowers.blood.off") : Component.literal(p + "%")));
		}

		@Override
		protected void applyValue() {
			this.set.accept(this.percent());
		}
	}
}
