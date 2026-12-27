package fp.mixin;
import fp.Marks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value = ProtoChunk.class, priority = 2000)
abstract class MarkWho {
	@Inject(method = "markPosForPostProcessing", at = @At("HEAD")) private void fp$mark(BlockPos pos, CallbackInfo ci) { if (Marks.ON) Marks.mark((ChunkAccess) (Object) this, pos); }
}
