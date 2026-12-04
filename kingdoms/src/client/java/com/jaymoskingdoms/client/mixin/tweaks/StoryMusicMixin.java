package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.NarratorSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy: "right click should stop music." While the story's music is stopped and a story screen is up
 * ({@link NarratorSetting#holdsMusic}), the game has no song for here, so none is picked (and no "now playing" toast
 * comes up for one that would only be cut off).
 */
@Mixin(Minecraft.class)
abstract class StoryMusicMixin {
	@Inject(method = "getSituationalMusic", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$storyQuiet(CallbackInfoReturnable<Music> cir) {
		if (NarratorSetting.holdsMusic()) {
			cir.setReturnValue(null);
		}
	}
}
