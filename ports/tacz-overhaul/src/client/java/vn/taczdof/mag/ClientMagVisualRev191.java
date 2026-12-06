package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimation;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.resource.GunDisplayInstance;
import vn.taczdof.port.GunTime;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Map.Entry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import vn.taczdof.ExtrasRev104;

public final class ClientMagVisualRev191 {
   private static LocalPlayer owner;
   private static ItemStack original;
   private static Object gunId;
   private static Object displayId;
   private static int slot;
   private static int oldLevel;
   private static int newLevel;
   private static long started;
   private static boolean observed;
   private static boolean oldAbsent;
   private static boolean animationSeen;
   private static ObjectAnimationRunner activeRunner;
   private static final ThreadLocal<Integer> OVERRIDE = new ThreadLocal<>();
   private static final Map<String, Double> CUES = load("/assets/taczoverhaul/eject_cues_rev18.tsv");
   private static final Map<String, Double> SWAPS = load("/assets/taczoverhaul/mag_visual_rev192.tsv");

   private static Map<String, Double> load(String var0) {
      HashMap var1 = new HashMap();

      try (InputStream var2 = ClientMagVisualRev191.class.getResourceAsStream(var0)) {
         if (var2 == null) {
            return var1;
         }

         String var4;
         try (BufferedReader var3 = new BufferedReader(new InputStreamReader(var2, StandardCharsets.UTF_8))) {
            while ((var4 = var3.readLine()) != null) {
               String[] var5 = var4.split("\\t");
               if (var5.length >= 3) {
                  try {
                     var1.put(var5[0] + "|" + var5[1], Double.parseDouble(var5[2]));
                  } catch (NumberFormatException var9) {
                  }
               }
            }
         }
      } catch (IOException var12) {
      }

      return var1;
   }

   private static void reset() {
      owner = null;
      original = null;
      gunId = null;
      displayId = null;
      observed = false;
      animationSeen = false;
      activeRunner = null;
   }

   public static void onSend(int var0) {
      try {
         reset();
         if (!ExtrasRev104.magazine()) {
            return;
         }

         LocalPlayer var1 = Minecraft.getInstance().player;
         if (var1 == null) {
            return;
         }

         ItemStack var2 = var1.getMainHandItem();
         IGun var3 = IGun.getIGunOrNull(var2);
         MagData var4 = MagData.read(var1.getInventory().getItem(var0));
         if (var3 == null || var4 == null || var4.isClip() || !MagVisualRev191.valid(var4.variant())) {
            return;
         }

         MagData var5 = MagControls.loaded180(var2);
         oldLevel = var5 != null ? var5.variant() : MagVisualRev191.installed(var2, 0);
         newLevel = var4.variant();
         if (!MagVisualRev191.valid(oldLevel) || oldLevel == newLevel) {
            return;
         }

         owner = var1;
         original = var2;
         gunId = var3.getGunId(var2);
         displayId = var3.getGunDisplayId(var2);
         slot = var1.getInventory().getSelectedSlot();
         started = GunTime.nowMillis();
         oldAbsent = MagControls.absent(var2);
      } catch (RuntimeException | LinkageError var6) {
         reset();
      }
   }

   private static boolean matches(ItemStack var0) {
      if (owner == null) {
         return false;
      }

      try {
         LocalPlayer var1 = Minecraft.getInstance().player;
         if (ExtrasRev104.magazine() && var1 != null && var1 == owner && var1.isAlive() && var1.getInventory().getSelectedSlot() == slot) {
            ItemStack var2 = var1.getMainHandItem();
            IGun var3 = IGun.getIGunOrNull(var2);
            if (var3 == null || !Objects.equals(gunId, var3.getGunId(var2)) || !Objects.equals(displayId, var3.getGunDisplayId(var2))) {
               reset();
               return false;
            }

            if (var0 != var2 && var0 != original) {
               return false;
            }

            long var4 = GunTime.nowMillis() - started;
            if (var4 >= 0L && var4 <= 30000L) {
               boolean var6 = ClientReloadLockRev16.locked(var1);
               if (var6) {
                  observed = true;
               }

               ObjectAnimationRunner var7 = running(var2);
               if (var7 != null) {
                  activeRunner = var7;
                  animationSeen = true;
               } else if (animationSeen || !var6 && (observed || var4 > 1200L)) {
                  reset();
                  return false;
               }

               return true;
            } else {
               reset();
               return false;
            }
         } else {
            reset();
            return false;
         }
      } catch (RuntimeException | LinkageError var8) {
         reset();
         return false;
      }
   }

   private static ObjectAnimationRunner running(ItemStack var0) {
      try {
         GunDisplayInstance var1 = (GunDisplayInstance)TimelessAPI.getGunDisplay(var0).orElse(null);
         if (var1 == null) {
            return null;
         }

         LuaAnimationStateMachine var2 = var1.getAnimationStateMachine();
         if (var2 == null || !var2.isInitialized()) {
            return null;
         }

         AnimationController var3 = var2.getAnimationController();
         if (var3 == null) {
            return null;
         }

         Iterable var4 = var3.getUpdatingTrackArray();
         if (var4 == null) {
            ArrayList var5 = new ArrayList();

            for (int var6 = 0; var6 < 32; var6++) {
               var5.add(var6);
            }

            var4 = var5;
         }

         for (Object var10o : var4) {
            Integer var10 = (Integer)var10o;
            if (var10 != null) {
               ObjectAnimationRunner var7 = var3.getAnimation(var10);
               if (var7 != null) {
                  if (var7.isTransitioning() && reload(var7.getTransitionTo())) {
                     return var7.getTransitionTo();
                  }

                  if (reload(var7) && var7.isRunning() && !var7.isStopped() && !var7.isHolding()) {
                     return var7;
                  }
               }
            }
         }
      } catch (RuntimeException | LinkageError var8) {
      }

      return null;
   }

   private static boolean reload(ObjectAnimationRunner var0) {
      return var0 != null
         && var0.getAnimation() != null
         && var0.getAnimation().name != null
         && var0.getAnimation().name.toLowerCase(Locale.ROOT).contains("reload");
   }

   public static int level(ItemStack var0, int var1) {
      return matches(var0) ? newLevel : MagVisualRev191.installed(var0, var1);
   }

   public static int modelLevel(ItemStack var0, int var1) {
      Integer var2 = OVERRIDE.get();
      if (var2 != null) {
         return var2;
      }

      if (!matches(var0)) {
         return MagVisualRev191.installed(var0, var1);
      }

      if (oldAbsent) {
         return newLevel;
      }

      if (activeRunner == null) {
         return oldLevel;
      }

      ObjectAnimation var3 = activeRunner.getAnimation();
      double var4 = var3.getMaxEndTimeS();
      double var6 = activeRunner.getProgressNs() / 1.0E9;
      double var8 = SWAPS.getOrDefault(displayId + "|" + var3.name, SWAPS.getOrDefault(gunId + "|" + var3.name, -1.0));
      if (var8 == -2.0) {
         return oldLevel;
      }

      if (var8 < 0.0) {
         double var10 = CUES.getOrDefault(displayId + "|" + oldLevel, CUES.getOrDefault(gunId + "|" + oldLevel, -1.0));
         var8 = var10 > 0.0 ? Math.min(var4 * 0.67, Math.max(var4 * 0.38, var10 + 0.15)) : var4 * 0.42;
      }

      return var6 >= var8 ? newLevel : oldLevel;
   }

   public static Object wrapAdditional(Object var0, Object var1, Object var2, ItemStack var3) {
      if (var0 != null && matches(var3) && activeRunner != null) {
         try {
            ObjectAnimation var4 = activeRunner.getAnimation();
            double var5 = SWAPS.getOrDefault(displayId + "|" + var4.name, SWAPS.getOrDefault(gunId + "|" + var4.name, -1.0));
            int var7 = var5 == -2.0 ? newLevel : oldLevel;
            boolean var8 = oldAbsent && var5 != -2.0;
            Class[] var9 = var0.getClass().getInterfaces();
            return var9.length == 0 ? var0 : Proxy.newProxyInstance(var0.getClass().getClassLoader(), var9, (var5x, var6, var7x) -> {
               IdentityHashMap<Object, Boolean> var8x = new IdentityHashMap<>();
               Integer var9x = OVERRIDE.get();

               try {
                  if (var8 && var6.getName().equals("render")) {
                     return null;
                  }

                  OVERRIDE.set(var7);
                  Object var10x = findField(var1, "magazineNode");
                  setParts(var10x, var7, var8x);
                  setParts(var2, var7, var8x);
                  var6.setAccessible(true);
                  return var6.invoke(var0, var7x);
               } catch (InvocationTargetException var25) {
                  throw var25.getCause();
               } finally {
                  for (Entry<Object, Boolean> var17 : var8x.entrySet()) {
                     try {
                        var17.getKey().getClass().getField("visible").setBoolean(var17.getKey(), (Boolean)var17.getValue());
                     } catch (ReflectiveOperationException var24) {
                     }
                  }

                  if (var9x == null) {
                     OVERRIDE.remove();
                  } else {
                     OVERRIDE.set(var9x);
                  }
               }
            });
         } catch (RuntimeException | LinkageError var10) {
            return var0;
         }
      } else {
         return var0;
      }
   }

   private static Object findField(Object var0, String var1) {
      if (var0 == null) {
         return null;
      }

      for (Class var2 = var0.getClass(); var2 != null; var2 = var2.getSuperclass()) {
         try {
            Field var3 = var2.getDeclaredField(var1);
            var3.setAccessible(true);
            return var3.get(var0);
         } catch (ReflectiveOperationException var4) {
         }
      }

      return null;
   }

   private static void setParts(Object var0, int var1, IdentityHashMap<Object, Boolean> var2) {
      if (var0 != null) {
         try {
            Class var3 = var0.getClass();
            Object var4 = findField(var0, "name");
            int var5 = "mag_standard".equals(var4)
               ? 0
               : ("mag_extended_1".equals(var4) ? 1 : ("mag_extended_2".equals(var4) ? 2 : ("mag_extended_3".equals(var4) ? 3 : -1)));
            if (var5 >= 0) {
               Field var6 = var3.getField("visible");
               var2.putIfAbsent(var0, var6.getBoolean(var0));
               var6.setBoolean(var0, var5 == var1);
            }

            Object var11 = findField(var0, "children");
            if (var11 instanceof Iterable) {
               for (Object var9 : (Iterable)var11) {
                  setParts(var9, var1, var2);
               }
            }
         } catch (ReflectiveOperationException | RuntimeException var10) {
         }
      }
   }
}
