package vn.taczdof.mixin;

import java.util.Map;
import com.google.gson.JsonElement;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vn.taczdof.mag.MagazineClient;

/** TaCZ reloaded its gun pack displays: magazine meshes built from the old ones are thrown away. */
@Mixin(targets = "com.tacz.guns.client.resource.manager.DisplayManager", remap = false)
public abstract class DisplayReloadMixin {
   @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("RETURN"), require = 0, remap = false)
   private void overhaul$reloaded(Map<Identifier, JsonElement> data, ResourceManager manager, ProfilerFiller profiler, CallbackInfo ci) {
      MagazineClient.displaysReloaded();
   }
}
