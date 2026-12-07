package vn.taczdof.extras;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public class ExtraPlugin implements IMixinConfigPlugin {
   private boolean skip;

   public void onLoad(String var1) {
      this.skip = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("tacztweaks");

      if (this.skip) {
         System.out.println("[TaCZ Overhaul] extras skipped; use TaCZ Tweaks or remove it for standalone extras.");
      }

      ExtraOptions.setActive(!this.skip);
   }

   public String getRefMapperConfig() {
      return null;
   }

   public boolean shouldApplyMixin(String var1, String var2) {
      return !this.skip;
   }

   public void acceptTargets(Set<String> var1, Set<String> var2) {
   }

   public List<String> getMixins() {
      return null;
   }

   public void preApply(String var1, ClassNode var2, String var3, IMixinInfo var4) {
   }

   public void postApply(String var1, ClassNode var2, String var3, IMixinInfo var4) {
   }
}
