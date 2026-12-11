package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.Frights;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.brain.tasks.SeekIndoorShelterTask;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (lag fix) A homeless MCA villager seeking shelter paths to up to ten houses at once, and MCA tries again 5 s after
 * finding none. In a new capital that was a fifth of the server's tick; a failed search now waits about a minute.
 * <p>
 * It doesn't look while Kingdoms already has the villager on its way somewhere: going in out of the night or the rain
 * ({@code TakeCover}), or running scared ({@link Frights#afraid}). That walk is set again every half second
 * ({@code Frights.flee}), so a house MCA found was given up within half a second, and looked for again a second or two later, all
 * night (the Deck, a war on in a big town at night: 26 of 188 samples of the busy server thread were these searches). Once the
 * walk is over MCA looks as before.
 */
@Mixin(SeekIndoorShelterTask.class)
abstract class McaShelterMixin {
	/** Ticks a failed shelter search waits before the next, plus up to {@link #RETRY_SPREAD} so villagers don't search together. */
	@Unique
	private static final int RETRY_TICKS = 1200, RETRY_SPREAD = 400;

	@Shadow
	private long nextAttemptTime;

	@Inject(method = "checkExtraStartConditions(Lnet/minecraft/server/level/ServerLevel;Lnet/conczin/mca/entity/VillagerEntityMCA;)Z", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$notWhileOnTheWay(ServerLevel level, VillagerEntityMCA villager, CallbackInfoReturnable<Boolean> cir) {
		if (Frights.afraid(villager.getUUID())) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "backOffFailedSearch", at = @At("TAIL"))
	private void jaymoskingdoms$waitLonger(ServerLevel level, CallbackInfo ci) {
		this.nextAttemptTime = Math.max(this.nextAttemptTime, level.getGameTime() + RETRY_TICKS + level.getRandom().nextInt(RETRY_SPREAD));
	}
}
