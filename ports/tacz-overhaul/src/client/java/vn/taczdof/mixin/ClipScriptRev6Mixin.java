package vn.taczdof.mixin;

import java.io.IOException;
import java.io.Reader;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vn.taczdof.mag.ClipScriptRev6;

@Mixin(targets = "com.tacz.guns.resource.manager.ScriptManager$2", remap = false)
public abstract class ClipScriptRev6Mixin {
   @Redirect(
      method = "get()Lorg/luaj/vm2/LuaTable;",
      at = @At(value = "INVOKE", target = "Lorg/luaj/vm2/Globals;load(Ljava/io/Reader;Ljava/lang/String;)Lorg/luaj/vm2/LuaValue;", remap = false),
      remap = false,
      require = 0
   )
   private LuaValue overhaul$loadClipScriptRev6(Globals var1, Reader var2, String var3) throws IOException {
      return ClipScriptRev6.load(var1, var2, var3);
   }
}
