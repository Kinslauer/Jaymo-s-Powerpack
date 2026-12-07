package vn.taczdof.limb;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.client.animation.ObjectAnimationSoundChannel;
import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.sound.GunSoundInstance;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class InspectGuard199 {
   private static Player owner;
   private static ItemStack stack;
   private static int slot;
   private static AnimationController controller;
   private static ObjectAnimationRunner runner;
   private static int track;
   private static final Set<GunSoundInstance> sounds = Collections.newSetFromMap(new IdentityHashMap<>());
   private static final Set<ObjectAnimationRunner> cancelled = Collections.newSetFromMap(new WeakHashMap<>());
   private static final ThreadLocal<Boolean> soundScope = new ThreadLocal<>();

   private static Player player() {
      return Minecraft.getInstance().player;
   }

   private static boolean same(Player var0) {
      return var0 != null && var0 == owner && var0.isAlive() && var0.getInventory().getSelectedSlot() == slot && var0.getMainHandItem() == stack;
   }

   private static boolean clip(String var0) {
      if (var0 == null) {
         return false;
      }

      var0 = var0.toLowerCase(Locale.ROOT);
      return (var0.contains("inspect") || var0.contains("unjam")) && !var0.contains("retreat") && !var0.contains("cancel");
   }

   private static ObjectAnimationRunner current(AnimationController var0, int var1) {
      ObjectAnimationRunner var2 = var0.getAnimation(var1);
      return var2 != null && var2.isTransitioning() ? var2.getTransitionTo() : var2;
   }

   private static boolean running(ObjectAnimationRunner var0) {
      return var0 != null && (var0.isRunning() || var0.isTransitioning());
   }

   private static boolean incomplete(ObjectAnimationRunner var0) {
      return var0 != null && var0.getProgressNs() < (long)(var0.getAnimation().getMaxEndTimeS() * 1.0E9);
   }

   public static boolean locked() {
      Player var0 = player();
      return GunJamClientRev173.held != null
         && GunJamClientRev173.holding(var0)
         && !GunJamClientRev173.ended
         && (GunJamClientRev173.runner != null || GunJamClientRev173.age - GunJamClientRev173.armedAt <= 4);
   }

   public static boolean alreadyUnjamming() {
      return locked() && GunJamClientRev173.runner != null;
   }

   private static void cancel() {
      if (runner != null) {
         cancelled.add(runner);
      }

      for (GunSoundInstance var1 : sounds) {
         try {
            var1.setStop();
         } catch (RuntimeException | LinkageError var3) {
         }
      }

      sounds.clear();
      owner = null;
      stack = null;
      runner = null;
      controller = null;
   }

   private static void start(Player var0) {
      owner = var0;
      stack = var0.getMainHandItem();
      slot = var0.getInventory().getSelectedSlot();
   }

   public static void beforeInspectSound(Entity var0) {
      Player var1 = player();
      if (var0 == var1 && var1 != null) {
         cancel();
         start(var1);
      }
   }

   public static void captureInspect(Entity var0, GunSoundInstance var1) {
      if (var0 == player() && same(player()) && var1 != null) {
         sounds.add(var1);
      }
   }

   public static void observe(Object var0, int var1, String var2) {
      if (var0 instanceof AnimationController var3) {
         Player var4 = player();
         if (var4 != null) {
            ObjectAnimationRunner var5 = current(var3, var1);
            if (controller == var3 && track == var1 && runner != null && var5 != runner) {
               if (incomplete(runner)) {
                  cancel();
               } else {
                  runner = null;
                  controller = null;
               }
            }

            if (clip(var2) && var5 != null && clip(var5.getAnimation().name)) {
               if (GunJamClientRev173.controller(var4.getMainHandItem()) == var3) {
                  if (!same(var4)) {
                     cancel();
                     start(var4);
                  }

                  if (runner != null && runner != var5) {
                     cancel();
                     start(var4);
                  }

                  controller = var3;
                  track = var1;
                  runner = var5;
                  cancelled.remove(var5);
               }
            }
         }
      }
   }

   public static void switched() {
      Player var0 = player();
      if (owner != null && !same(var0)) {
         cancel();
      }

      if (GunJamClientRev173.held != null && !GunJamClientRev173.holding(var0) && !GunJamClientRev173.ended) {
         GunJamClientRev173.clear(true);
      }
   }

   public static void tick(Player var0) {
      if (var0 == player()) {
         switched();
         if (runner != null && controller != null && current(controller, track) != runner) {
            if (incomplete(runner)) {
               cancel();
            } else {
               runner = null;
               controller = null;
            }
         }
      }
   }

   public static boolean shoot() {
      switched();
      if (locked()) {
         return true;
      }

      Player var0 = player();
      if (same(var0) && stack != null && !GunJamRev173.jammed(stack)) {
         ItemStack var1 = stack;
         boolean var2 = running(runner);
         cancel();
         if (var2) {
            try {
               GunDisplayInstance var3 = (GunDisplayInstance)TimelessAPI.getGunDisplay(var1).orElse(null);
               if (var3 != null) {
                  LuaAnimationStateMachine var4 = var3.getAnimationStateMachine();
                  if (var4 != null && var4.isInitialized()) {
                     var4.trigger("inspect_retreat");
                  }
               }
            } catch (RuntimeException | LinkageError var5) {
            }
         }
      }

      return false;
   }

   public static boolean cancelByInspect() {
      Player var0 = player();
      if (!locked() && same(var0) && running(runner) && !GunJamRev173.jammed(stack)) {
         shoot();
         return true;
      } else {
         return false;
      }
   }

   public static void captureKeyframe(GunSoundInstance var0) {
      if (Boolean.TRUE.equals(soundScope.get()) && var0 != null) {
         sounds.add(var0);
      }
   }

   public static void play(Object var0, ObjectAnimationSoundChannel var1, double var2, double var4, Entity var6, int var7, float var8, float var9) {
      if (!(var0 instanceof ObjectAnimationRunner var10 && clip(var10.getAnimation().name) && var6 == player())) {
         var1.playSound(var2, var4, var6, var7, var8, var9);
      } else if (!cancelled.contains(var10)) {
         if (var10 == runner && same(player())) {
            Boolean var11 = soundScope.get();
            soundScope.set(true);

            try {
               var1.playSound(var2, var4, var6, var7, var8, var9);
            } finally {
               if (var11 == null) {
                  soundScope.remove();
               } else {
                  soundScope.set(var11);
               }
            }
         } else {
            if (var10 == runner) {
               cancel();
            }
         }
      }
   }
}
