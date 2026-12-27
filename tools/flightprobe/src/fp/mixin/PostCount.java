package fp.mixin;
import fp.Post;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value = LevelChunk.class, priority = 2000)
abstract class PostCount {
	@Inject(method = "postProcessGeneration", at = @At("HEAD")) private void fp$head(CallbackInfo ci) { if (Boolean.getBoolean("fp.post")) Post.head((LevelChunk) (Object) this); }
	@Inject(method = "postProcessGeneration", at = @At("RETURN")) private void fp$tail(CallbackInfo ci) { if (Boolean.getBoolean("fp.post")) Post.tail(); }
}
