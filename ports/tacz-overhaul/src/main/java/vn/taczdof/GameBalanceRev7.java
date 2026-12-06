package vn.taczdof;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class GameBalanceRev7 {
   static final Map<String, GameBalanceRev7.Profile> BY_DATA = new HashMap<>();
   static final Map<String, GameBalanceRev7.Profile> BY_GUN = new HashMap<>();
   static final Set<String> LOGGED = Collections.synchronizedSet(new HashSet<>());

   static void log(String var0, String var1) {
      if (LOGGED.add(var0)) {
         System.out.println("[TaCZ Overhaul][REV7] " + var1);
      }
   }

   static Object call(Object var0, String var1) throws ReflectiveOperationException {
      return var0.getClass().getMethod(var1).invoke(var0);
   }

   static Object call(Object var0, String var1, Class<?> var2, Object var3) throws ReflectiveOperationException {
      return var0.getClass().getMethod(var1, var2).invoke(var0, var3);
   }

   static Field field(Object var0, String var1) throws ReflectiveOperationException {
      for (Class var2 = var0.getClass(); var2 != null; var2 = var2.getSuperclass()) {
         try {
            Field var3 = var2.getDeclaredField(var1);
            var3.setAccessible(true);
            return var3;
         } catch (NoSuchFieldException var4) {
         }
      }

      throw new NoSuchFieldException(var1);
   }

   public static boolean manualGun(Object var0) {
      GameBalanceRev7.Profile var1 = BY_GUN.get(String.valueOf(var0));
      return var1 != null && var1.manual;
   }

   public static boolean manualIndex(Object var0) {
      try {
         GameBalanceRev7.Profile var1 = BY_DATA.get(String.valueOf(call(call(var0, "getPojo"), "getData")));
         if (var1 != null && var1.manual) {
            Object var2 = call(var0, "getGunData");
            return "MANUAL_ACTION".equals(String.valueOf(call(var2, "getBolt")))
               && call(var2, "getScript") == null
               && "MAGAZINE".equals(String.valueOf(call(call(var2, "getReloadData"), "getType")));
         } else {
            return false;
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var3) {
         return false;
      }
   }

   public static void registerIndex(Object var0) {
      try {
         String var1 = String.valueOf(call(call(var0, "getPojo"), "getData"));
         GameBalanceRev7.Profile var2 = BY_DATA.get(var1);
         if (var2 == null || !(var2.speed > 0.0F)) {
            return;
         }

         Object var3 = call(var0, "getGunData");
         Object var4 = call(var3, "getBulletData");
         if (var4 == null) {
            return;
         }

         Field var5 = field(var4, "speed");
         var5.setFloat(var4, var2.speed);
         AbsoluteSpeedRev12.mark(var4);
         log("speed:" + var1, var1 + " native in-game speed=" + var2.speed);
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var6) {
         log("speed-error", var6.toString());
      }
   }

   public static void kick(Object var0, Object var1) {
      try {
         Object var2 = field(var0, "player").get(var0);
         if (var2 == null || var1 == null || call(var2, "getMainHandItem") != var1) {
            return;
         }

         Class var3 = Class.forName("net.minecraft.world.item.ItemStack");
         Class var4 = Class.forName("com.tacz.guns.api.item.IGun");
         Class var5 = Class.forName("net.minecraft.resources.Identifier");
         Object var6 = var4.getMethod("getIGunOrNull", var3).invoke(null, var1);
         if (var6 == null) {
            return;
         }

         Object var7 = var4.getMethod("getGunId", var3).invoke(var6, var1);
         GameBalanceRev7.Profile var8 = BY_GUN.get(String.valueOf(var7));
         if (var8 == null) {
            Object var9 = Class.forName("com.tacz.guns.api.TimelessAPI").getMethod("getCommonGunIndex", var5).invoke(null, var7);
            Object var10 = ((Optional)var9).orElse(null);
            if (var10 == null) {
               return;
            }

            var8 = BY_DATA.get(String.valueOf(call(call(var10, "getPojo"), "getData")));
            if (var8 == null) {
               var8 = new GameBalanceRev7.Profile(0.0F, 1.3F, 0.45F, false);
            }
         }

         float var27 = ((Number)call(var2, "getXRot")).floatValue();
         float var28 = ((Number)call(var2, "getYRot")).floatValue();
         if (!Float.isFinite(var27) || !Float.isFinite(var28)) {
            return;
         }

         ThreadLocalRandom var11 = ThreadLocalRandom.current();
         float var12 = var8.pitch * (0.85F + var11.nextFloat() * 0.3F);
         float var13 = var8.yaw * (var11.nextBoolean() ? 1 : -1) * (0.45F + var11.nextFloat() * 0.55F);
         float var14 = Math.max(-89.5F, Math.min(89.5F, var27 - var12));
         Method var15 = var2.getClass().getMethod("setXRot", float.class);
         Method var16 = var2.getClass().getMethod("setYRot", float.class);
         var15.invoke(var2, var14);
         var16.invoke(var2, var28 + var13);

         try {
            Class.forName("com.tacz.guns.client.event.CameraSetupEvent").getMethod("resetTimestamp").invoke(null);
         } catch (ReflectiveOperationException | LinkageError var25) {
         }

         try {
            Class var17 = Class.forName("com.github.exopandora.shouldersurfing.api.client.ShoulderSurfing");
            Class var18 = Class.forName("com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing");
            Class var19 = Class.forName("com.github.exopandora.shouldersurfing.api.client.IShoulderSurfingCamera");
            Object var20 = var17.getMethod("getInstance").invoke(null);
            if (Boolean.TRUE.equals(var18.getMethod("isShoulderSurfing").invoke(var20))) {
               Object var21 = var18.getMethod("getCamera").invoke(var20);
               float var22 = ((Number)var19.getMethod("getXRot").invoke(var21)).floatValue();
               float var23 = ((Number)var19.getMethod("getYRot").invoke(var21)).floatValue();
               var19.getMethod("setXRot", float.class).invoke(var21, Math.max(-89.5F, Math.min(89.5F, var22 - var12)));
               var19.getMethod("setYRot", float.class).invoke(var21, var23 + var13);
            }
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var24) {
         }

         log("kick:" + var7, "persistent game aim recoil " + var7 + " pitch=" + var8.pitch + " yaw=" + var8.yaw);
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var26) {
         log("kick-error", var26.toString());
      }
   }

   static {
      try (InputStream var0 = GameBalanceRev7.class.getResourceAsStream("/assets/taczoverhaul/game_profiles_rev7.tsv")) {
         if (var0 != null) {
            String var2;
            try (BufferedReader var1 = new BufferedReader(new InputStreamReader(var0, StandardCharsets.UTF_8))) {
               while ((var2 = var1.readLine()) != null) {
                  String[] var3 = var2.split("\t");
                  if (var3.length == 6) {
                     GameBalanceRev7.Profile var4 = new GameBalanceRev7.Profile(
                        Float.parseFloat(var3[2]), Float.parseFloat(var3[3]), Float.parseFloat(var3[4]), var3[5].equals("1")
                     );
                     BY_DATA.put(var3[1], var4);
                     if (!var3[0].equals("-")) {
                        BY_GUN.put(var3[0], var4);
                     }
                  }
               }
            }
         }
      } catch (IOException | RuntimeException var9) {
         log("load", var9.toString());
      }
   }

   record Profile(float speed, float pitch, float yaw, boolean manual) {
   }
}
