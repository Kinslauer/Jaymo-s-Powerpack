package fp.mixin;
import fp.Marks;
import net.minecraft.world.level.levelgen.feature.DiskFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(DiskFeature.class)
abstract class DiskWho {
	@Inject(method = "placeColumn", at = @At("HEAD")) private void fp$col(CallbackInfoReturnable<Boolean> ci) { if (Marks.ON) Marks.disk(this); }
}
