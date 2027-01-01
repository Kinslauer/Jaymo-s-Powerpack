package nightcrew.mixin;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** The game window always counts as the one in front, so the game never pauses itself. */
@Mixin(Window.class)
public class WindowMixin {
	@Inject(method = "isFocused", at = @At("HEAD"), cancellable = true)
	private void nightcrew$focused(CallbackInfoReturnable<Boolean> cir) { cir.setReturnValue(true); }
	@Inject(method = "isIconified", at = @At("HEAD"), cancellable = true)
	private void nightcrew$open(CallbackInfoReturnable<Boolean> cir) { cir.setReturnValue(false); }
}
