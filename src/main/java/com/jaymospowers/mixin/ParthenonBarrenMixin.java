package com.jaymospowers.mixin;

import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Late in the {@link Parthenon}'s hold of a world nothing there grows: its chunks get no random ticks. */
@Mixin(ServerLevel.class)
abstract class ParthenonBarrenMixin {
	@ModifyVariable(method = "tickChunk", at = @At("HEAD"), argsOnly = true)
	private int jaymospowers$barren(int tickSpeed) {
		return tickSpeed > 0 && Parthenon.barren((ServerLevel) (Object) this) ? 0 : tickSpeed;
	}
}
