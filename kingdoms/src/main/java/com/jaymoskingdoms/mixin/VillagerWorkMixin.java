package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.fight.pathing.Doorways;
import com.jaymoskingdoms.GroveKeeper;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.Workers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.5.21) A villager at work for a settlement (with MCA) works instead of minding its brain ({@link Workers#step}). Every
 * villager's hair grows here too ({@link com.jaymoskingdoms.HairGrowth}).
 */
@Mixin(Villager.class)
abstract class VillagerWorkMixin {
	@Inject(method = "customServerAiStep", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$work(ServerLevel level, CallbackInfo ci) {
		// their hair grows (HairGrowth), looked at once a minute
		com.jaymoskingdoms.HairGrowth.villagerTick(level, (Villager)(Object)this);
		Villager villager = (Villager)(Object)this;
		if (GroveKeeper.step(level, villager)) {
			Doorways.tick(level, villager, true);
			ci.cancel();
			return;
		}
		if ((Object)this instanceof Worker w) {
			boolean working = Workers.step(level, w);
			// (0.7.198) their brain opens doors and gates on their way; while it waits, we do ({@link Doorways})
			Doorways.tick(level, w.mob(), working);
			if (working) {
				ci.cancel();
			}
		} else if (com.jaymoskingdoms.FightToSafety.brainStep(villager)) {
			// (no MCA) running, and caught or its way shut: it fights its way out (FightToSafety)
			ci.cancel();
		} else if (com.jaymoskingdoms.world.woodland.LogHauls.brainStep(villager)) {
			// (no MCA) carrying a felled log home, or lending a hand with one: LogHauls walks them
			ci.cancel();
		} else if (com.jaymoskingdoms.FightPit.brainStep((Villager)(Object)this)) {
			// (no MCA) a fighter on the den's card: the bout's footwork in place of its brain
			ci.cancel();
		}
	}
}
