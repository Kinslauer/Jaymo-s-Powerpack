package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.core.Crawl;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A crawling player lies flat (the swimming pose, as vanilla crawling under a low ceiling uses), and so does one in a
 * freerun slide or in a dodge roll under a low gap.
 */
@Mixin(Player.class)
abstract class FreerunPoseMixin {
	@Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$freerunLow(CallbackInfo ci) {
		Player self = (Player)(Object)this;
		if (Crawl.crawling(self) && Crawl.canCrawl(self)
			|| (com.jaymoskitchen.pw.freerun.Slide.sliding(self) || com.jaymoskitchen.pw.stamina.Dodge.rollingLow(self))
				&& !self.isSleeping() && !self.isPassenger() && !self.isFallFlying()) {
			self.setPose(Pose.SWIMMING);
			ci.cancel();
		}
	}
}
