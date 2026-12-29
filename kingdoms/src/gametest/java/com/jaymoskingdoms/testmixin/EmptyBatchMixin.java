package com.jaymoskingdoms.testmixin;

import com.jaymoskingdoms.Leftovers;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every batch begins with nothing left of the one before. The game only takes away what is inside a test's own box as it
 * passes, so a finished test's realm stood on around the tests after it, with its people and every player never sent home.
 * On a realm's land a newcomer who arrives in a crowd is moved off ({@code OffRoofs}), which broke up a pack of three
 * Tideborn; and a guard went to tend another test's downed. As the batches come in another order each run, tests failed now
 * and then for no fault of their own.
 */
@Mixin(GameTestRunner.class)
abstract class EmptyBatchMixin {
	@Shadow
	@Final
	private MinecraftServer server;

	@Inject(method = "runBatch", at = @At("HEAD"))
	private void jaymoskingdoms$nothingLeft(int batch, CallbackInfo ci) {
		Leftovers.everything(this.server);
	}
}
