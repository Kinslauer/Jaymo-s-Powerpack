package fp.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import fp.Fix;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(ServerPlayer.class)
abstract class TickHold {
	@WrapOperation(method = "doTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;tick()V"))
	private void fp$hold(ServerPlayer self, Operation<Void> original) {
		if (Fix.ON && !Fix.made(self.level(), self.getBoundingBox())) { Fix.skipped++; return; }
		original.call(self);
	}
}
