package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.night.vampires.NpcVampires;
import net.minecraft.world.entity.raid.Raid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Andy, on the Night Bleeder villagers not joining raids: "why not?". A Bleeder villager who came in a raid's last waves is
 * one of its raiders left, and its health is on the raid's bar: the raid isn't won, and the next wave doesn't come, while
 * it stands ({@link NpcVampires#raidCount}).
 */
@Mixin(Raid.class)
abstract class RaidVampireMixin {
	@Inject(method = "getTotalRaidersAlive", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$bleedersLeft(CallbackInfoReturnable<Integer> cir) {
		int more = NpcVampires.raidCount((Raid)(Object)this);
		if (more > 0) {
			cir.setReturnValue(cir.getReturnValueI() + more);
		}
	}

	@Inject(method = "getHealthOfLivingRaiders", at = @At("RETURN"), cancellable = true)
	private void jaymoskingdoms$bleedersHealth(CallbackInfoReturnable<Float> cir) {
		float more = NpcVampires.raidHealth((Raid)(Object)this);
		if (more > 0.0F) {
			cir.setReturnValue(cir.getReturnValueF() + more);
		}
	}
}
