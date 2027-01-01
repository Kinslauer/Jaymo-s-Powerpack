package nightcrew.mixin;
import com.mojang.blaze3d.platform.InputConstants;
import nightcrew.Driver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Keys the crew holds count as held for code that asks the keyboard directly. */
@Mixin(InputConstants.class)
public class InputMixin {
	@Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
	private static void nightcrew$held(int key, CallbackInfoReturnable<Boolean> cir) {
		if (Driver.HELD.contains(key)) cir.setReturnValue(true);
	}
}
