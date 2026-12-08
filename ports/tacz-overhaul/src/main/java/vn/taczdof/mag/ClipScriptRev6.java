package vn.taczdof.mag;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaValue;
import vn.taczdof.ExtrasRev104;

public final class ClipScriptRev6 {
   private static final String ROOT = "/assets/taczoverhaul/rev6/";

   private static String text(Reader var0) throws IOException {
      StringBuilder var1 = new StringBuilder();
      char[] var2 = new char[8192];

      int var3;
      while ((var3 = var0.read(var2)) != -1) {
         var1.append(var2, 0, var3);
      }

      return var1.toString();
   }

   private static String norm(String var0) {
      return var0.replace("\r\n", "\n").replace("\r", "\n").replaceFirst("^\ufeff", "");
   }

   private static String resource(String var0) throws IOException {
      try (InputStream var1 = ClipScriptRev6.class.getResourceAsStream("/assets/taczoverhaul/rev6/" + var0)) {
         if (var1 == null) {
            throw new FileNotFoundException(var0);
         } else {
            return norm(new String(var1.readAllBytes(), StandardCharsets.UTF_8));
         }
      }
   }

   public static String patch(String var0, String var1) throws IOException {
      String var2 = switch (var0) {
         case "tacz_kar98_state_machine" -> "kar98";
         case "cib_type38_state_machine" -> "type38";
         default -> null;
      };
      if (var2 == null) {
         return var1;
      }

      String var7 = norm(var1);
      String var8 = resource(var2 + "_patched.lua");
      if (!var7.equals(resource(var2 + "_original.lua")) && !var7.equals(resource(var2 + "_1511.lua")) && !var7.equals(var8)) {
         String var5 = var2.equals("kar98") ? "and isNoAmmo(context)) then" : "if (isGunNoAmmo) then";
         String var6 = var2.equals("kar98")
            ? "and isNoAmmo(context) and overhaul_clip_available(context)) then"
            : "if (isGunNoAmmo and context:getAmmoCount() <= 0 and overhaul_clip_available(context)) then";
         if (var7.contains(var5) && var7.indexOf(var5) == var7.lastIndexOf(var5)) {
            var7 = var7.replace(var5, var6);
         }

         if (var7.contains("overhaul_clip_available(context)) then")) {
            if (!var7.contains("local function overhaul_clip_available(context)")) {
               var7 = "local function overhaul_clip_available(context)\n    local ok,result=pcall(function() return context:overhaulHasClip() end)\n    return ok and result == true\nend\n"
                  + var7;
            }

            return var7.replace("if not ok then return true end", "if not ok then return false end");
         } else {
            System.out.println("[TaCZ Overhaul][CLIP_SCRIPT_REV6] unrecognized layout: " + var0 + "; unchanged");
            return var1;
         }
      } else {
         return var8;
      }
   }

   public static LuaValue load(Globals var0, Reader var1, String var2) throws IOException {
      if (!ExtrasRev104.magazine()) {
         return var0.load(var1, var2);
      }

      if (!shouldPatch(var2)) {
         return var0.load(var1, var2);
      }

      String var3 = text(var1);
      String var4 = patchAny(var2, var3);
      return var0.load(new StringReader(var4), var2);
   }

   private static boolean shouldPatch(String var0) {
      if (var0 == null) {
         return false;
      } else if (var0.equals("tacz_kar98_state_machine")) {
         return true;
      } else {
         return var0.equals("cib_type38_state_machine") ? true : var0.contains("python_logic");
      }
   }

   private static String patchPython(String var0) {
      String var1 = norm(var0);
      if (var1.contains("function M.start_reload(api)") && var1.contains("api:cacheScriptData(cache)\nend")) {
         var1 = var1.replace("api:cacheScriptData(cache)\nend", "api:cacheScriptData(cache)\n    return true\nend");
         System.out.println("[TaCZ Overhaul][CLIP_SCRIPT_REV6] patched classicr:python_logic start_reload -> return true");
      }

      return var1;
   }

   private static String patchAny(String var0, String var1) throws IOException {
      return var0 != null && var0.contains("python_logic") ? patchPython(var1) : patch(var0, var1);
   }
}
