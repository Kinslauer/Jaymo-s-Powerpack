package fp.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(net.minecraft.server.network.ServerGamePacketListenerImpl.class)
public abstract class WhoTeleports {
	@Unique private static int fp$n;
	@Inject(method = "teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V", at = @At("HEAD"))
	private void fp$who(net.minecraft.world.entity.PositionMoveRotation to, java.util.Set<?> rel, CallbackInfo ci) {
		if (++fp$n < 4 || fp$n % 2000 == 0) { StringBuilder b = new StringBuilder("[fp] teleport " + fp$n + " to " + to.position()); var t = new Throwable().getStackTrace(); for (int i = 1; i < Math.min(14, t.length); i++) b.append(" < ").append(t[i].getClassName().replaceAll(".*\\.", "")).append('.').append(t[i].getMethodName()).append(':').append(t[i].getLineNumber()); System.out.println(b); }
	}
}
