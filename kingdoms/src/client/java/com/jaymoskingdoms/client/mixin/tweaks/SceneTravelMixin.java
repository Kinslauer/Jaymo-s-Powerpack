package com.jaymoskingdoms.client.mixin.tweaks;

import com.jaymoskingdoms.client.scenes.StageClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a cutscene acts you out ({@link StageClient}), your body goes where the scene takes it, not where your keys would. */
@Mixin(value = Player.class, priority = 900)
abstract class SceneTravelMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$sceneTravel(Vec3 input, CallbackInfo ci) {
		Minecraft minecraft = Minecraft.getInstance();
		if ((Object)this == minecraft.player && StageClient.moves(minecraft.player)) {
			StageClient.travel(minecraft.player);
			ci.cancel();
		}
	}
}
