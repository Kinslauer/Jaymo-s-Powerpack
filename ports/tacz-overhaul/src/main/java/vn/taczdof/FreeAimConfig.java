package vn.taczdof;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class FreeAimConfig {
   private FreeAimConfig() {
   }

   private static Class<?> cls() throws Exception {
      return Class.forName("vn.taczdof.FreeAim");
   }

   private static void ensure() throws Exception {
      Class var0 = cls();
      Field var1 = var0.getDeclaredField("loaded");
      var1.setAccessible(true);
      if (!var1.getBoolean(null)) {
         Class var2 = Class.forName("net.minecraft.client.Minecraft");
         Object var3 = var2.getMethod("getInstance").invoke(null);
         Method var4 = var0.getDeclaredMethod("load", var2);
         var4.setAccessible(true);
         var4.invoke(null, var3);
      }
   }

   public static boolean enabled() {
      try {
         ensure();
         Field var0 = cls().getDeclaredField("enabled");
         var0.setAccessible(true);
         return var0.getBoolean(null);
      } catch (Throwable var1) {
         return true;
      }
   }

   public static void toggle() {
      try {
         ensure();
         Class var0 = cls();
         Field var1 = var0.getDeclaredField("enabled");
         var1.setAccessible(true);
         boolean var2 = !var1.getBoolean(null);
         var1.setBoolean(null, var2);
         Class var3 = Class.forName("net.minecraft.client.Minecraft");
         Object var4 = var3.getMethod("getInstance").invoke(null);
         File var5 = (File)var3.getField("gameDirectory").get(var4);
         Path var6 = var5.toPath().resolve("config/taczoverhaul-freeaim.properties");
         Properties var7 = new Properties();
         if (Files.isRegularFile(var6)) {
            try (InputStream var8 = Files.newInputStream(var6)) {
               var7.load(var8);
            }
         }

         var7.setProperty("enabled", Boolean.toString(var2));
         Files.createDirectories(var6.getParent());

         try (OutputStream var17 = Files.newOutputStream(var6)) {
            var7.store(var17, "TaCZ Overhaul visual free aim");
         }

         try {
            Method var18 = var0.getDeclaredMethod("reset");
            var18.setAccessible(true);
            var18.invoke(null);
         } catch (Throwable var13) {
         }
      } catch (Throwable var16) {
         var16.printStackTrace();
      }
   }
}
