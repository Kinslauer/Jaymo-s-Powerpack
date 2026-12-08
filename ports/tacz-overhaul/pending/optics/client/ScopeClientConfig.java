package vn.taczdof;

import net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory;
import net.minecraftforge.fml.ModLoadingContext;

public final class ScopeClientConfig {
   private ScopeClientConfig() {
   }

   public static void register() {
      ModLoadingContext.get().registerExtensionPoint(ConfigScreenFactory.class, () -> new ConfigScreenFactory((var0, var1) -> new DofConfigScreen(var1)));
   }
}
