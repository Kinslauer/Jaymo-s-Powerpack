package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.HeartPops;
import java.util.UUID;
import net.conczin.mca.entity.ai.Memories;
import net.conczin.mca.entity.ai.brain.VillagerBrain;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Andy (2026-12-01), more indication for heart increases: each change in hearts is shown to the player ({@link HeartPops}). */
@Mixin(Memories.class)
abstract class McaHeartPopMixin {
	@Shadow
	@Final
	private UUID playerUUID;
	@Shadow
	@Final
	private VillagerBrain<?> brain;

	/** (after {@code McaWarmthMixin} has had its say: {@code by} is what was actually added) */
	@Inject(method = "modHearts", at = @At("RETURN"))
	private void jaymoskingdoms$pop(int by, CallbackInfo ci) {
		HeartPops.shifted(((McaBrainAccessor)this.brain).jaymoskingdoms$entity(), this.playerUUID, by);
		// ((Andy's pick c1) what a talk came to, for the next thing they say)
		com.jaymoskingdoms.AfterTalks.hearts(((McaBrainAccessor)this.brain).jaymoskingdoms$entity(), this.playerUUID, by);
	}
}
