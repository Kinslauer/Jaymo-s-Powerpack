package com.jaymoskitchen.rest.mixin;

import com.jaymoskitchen.rest.LieDown;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * One resting on the floor by day ({@link LieDown}) isn't turned out by the daylight, and their sleep never deepens (no fade
 * to black, never "asleep long enough"), on either side.
 */
@Mixin(Player.class)
abstract class FloorRestMixin {
	@Shadow
	private int sleepCounter;

	@Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/BedRule;canSleep(Lnet/minecraft/world/level/Level;)Z"))
	private boolean jaymoskitchen$restByDay(BedRule rule, Level level) {
		return LieDown.resting((Player) (Object) this) || rule.canSleep(level);
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$restAwake(CallbackInfo ci) {
		if (LieDown.resting((Player) (Object) this)) {
			this.sleepCounter = 0;
		}
	}
}
