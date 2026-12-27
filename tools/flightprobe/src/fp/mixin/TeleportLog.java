package fp.mixin;
import fp.Fix;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ServerGamePacketListenerImpl.class)
abstract class TeleportLog {
	@Inject(method = "teleport", at = @At("HEAD"))
	private void fp$log(CallbackInfo ci) {
		if (Fix.tele++ % 400 == 5) { StringBuilder b = new StringBuilder("[fp] teleported by"); var s = new Throwable().getStackTrace(); for (int i = 1; i < Math.min(16, s.length); i++) b.append(" < ").append(s[i].getClassName().replaceAll(".*\\.", "")).append('.').append(s[i].getMethodName()); System.out.println(b); }
	}
}
