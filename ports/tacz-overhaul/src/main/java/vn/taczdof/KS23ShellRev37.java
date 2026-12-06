package vn.taczdof;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.List;

public final class KS23ShellRev37 {
   private static Object cached;
   private static Object lastDisplay;
   private static boolean warned;

   private KS23ShellRev37() {
   }

   public static Object[] resolve(String var0, Object var1, Object var2, Object var3) {
      if ("suffuse:ks23m".equals(var0) && var1 != null) {
         try {
            Object var4 = var1.getClass().getMethod("getModelTexture").invoke(var1);
            if (var4 == null) {
               return new Object[]{var2, var3};
            }

            if (cached == null || lastDisplay != var1) {
               ClassLoader var5 = var1.getClass().getClassLoader();
               Class var6 = Class.forName("com.google.gson.GsonBuilder", true, var5);
               Class var7 = Class.forName("com.tacz.guns.client.resource.pojo.model.BedrockModelPOJO", true, var5);
               Class var8 = Class.forName("com.tacz.guns.client.resource.pojo.model.CubesItem", true, var5);
               Class var9 = Class.forName(var8.getName() + "$Deserializer", true, var5);
               Class var10 = Class.forName("com.tacz.guns.client.resource.pojo.model.BedrockVersion", true, var5);
               Class var11 = Class.forName("com.tacz.guns.client.model.BedrockAmmoModel", true, var5);
               Object var12 = var6.getConstructor().newInstance();
               var6.getMethod("registerTypeAdapter", Type.class, Object.class).invoke(var12, var8, var9.getConstructor().newInstance());
               Object var13 = var6.getMethod("create").invoke(var12);

               try (InputStream var14 = KS23ShellRev37.class.getResourceAsStream("/ks23m_ejected.geo.json")) {
                  if (var14 == null) {
                     throw new IOException("missing KS23M shell geometry");
                  }

                  String var15 = new String(var14.readAllBytes(), StandardCharsets.UTF_8);
                  Object var16 = var13.getClass().getMethod("fromJson", String.class, Class.class).invoke(var13, var15, var7);
                  Object var17 = var11.getConstructor(var7, var10).newInstance(var16, var10.getField("NEW").get(null));
                  if (!(var11.getMethod("getShouldRender").invoke(var17) instanceof List var18 && var18.size() == 2)) {
                     throw new IllegalStateException("KS23M shell roots");
                  }

                  cached = var17;
                  lastDisplay = var1;
               }
            }

            return new Object[]{cached, var4};
         } catch (ReflectiveOperationException | IOException | RuntimeException | LinkageError var22) {
            if (!warned) {
               warned = true;
               System.err.println("[TaCZ Overhaul] KS23M native shell unavailable: " + var22);
            }

            return new Object[]{var2, var3};
         }
      } else {
         return new Object[]{var2, var3};
      }
   }
}
