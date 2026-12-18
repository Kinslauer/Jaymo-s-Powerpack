package vn.taczdof.limb;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import com.tacz.guns.client.resource.GunDisplayInstance;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class GunJamClientRev173 {
   static Player owner;
   static ItemStack held;
   static int slot;
   static int token;
   static int sequence;
   static int age;
   static int armedAt;
   static int deadline;
   static int nextFinish;
   static int nextHello;
   static AnimationController controller;
   static ObjectAnimationRunner runner;
   static int track;
   static boolean ended;

   static AnimationController controller(ItemStack var0) {
      GunDisplayInstance var1 = (GunDisplayInstance)TimelessAPI.getGunDisplay(var0).orElse(null);
      if (var1 == null) {
         return null;
      }

      LuaAnimationStateMachine var2 = var1.getAnimationStateMachine();
      return var2 == null ? null : var2.getAnimationController();
   }

   static void clear(boolean var0) {
      if (var0 && token != 0) {
         ClientPlayNetworking.send(GunJamRev173.request(3, held, token));
      }

      held = null;
      owner = null;
      controller = null;
      runner = null;
      token = 0;
      ended = false;
   }

   static boolean holding(Player var0) {
      return var0 != null && var0 == owner && var0.isAlive() && var0.getInventory().getSelectedSlot() == slot && var0.getMainHandItem() == held && GunJamRev173.jammed(held);
   }

   /**
    * Overhaul's unjam by inspecting. The pack clears jams with R instead (Andy's gun jam picks, 2026-12-18: {@link Jams},
    * the client's side in {@code JamsClient}), so Inspect on a jammed gun just inspects.
    */
   public static boolean inspect() {
      if (true) {
         return false;
      }
      LocalPlayer var0 = Minecraft.getInstance().player;
      if (var0 == null) {
         return false;
      }

      if (held != null && holding(var0) && runner != null) {
         return true;
      }

      clear(true);
      ItemStack var1 = var0.getMainHandItem();
      if (GunJamRev173.jammed(var1) && GunJamRev173.eligible(var1)) {
         AnimationController var2 = controller(var1);
         if (var2 == null) {
            return false;
         }

         owner = var0;
         held = var1;
         controller = var2;
         slot = var0.getInventory().getSelectedSlot();
         armedAt = age;
         GunJamRev173.id(var1);
         return false;
      } else {
         return false;
      }
   }

   public static void played(Object var0, int var1, String var2) {
      if (var0 == controller && held != null) {
         if (runner != null) {
            if (var1 == track && !ended && current() != runner) {
               clear(true);
            }
         } else if (var2 != null && NativeUnjam192.matches(var2.toLowerCase(Locale.ROOT), held) && holding(Minecraft.getInstance().player)) {
            track = var1;
            ObjectAnimationRunner var3 = current();
            if (var3 != null && var2.equals(var3.getAnimation().name)) {
               int var4 = InspectTime181.encode(var3.getAnimation().getMaxEndTimeS());
               if (var4 >= 0) {
                  runner = var3;
                  deadline = age + InspectTime181.ticks(var4) + 240;
                  if (++sequence == 0) {
                     sequence++;
                  }

                  token = sequence;
                  ClientPlayNetworking.send(GunJamRev173.request(0, held, var4 + 1));
                  ClientPlayNetworking.send(GunJamRev173.request(1, held, token));
               }
            }
         }
      }
   }

   static ObjectAnimationRunner current() {
      ObjectAnimationRunner var0 = controller.getAnimation(track);
      return var0 != null && var0.isTransitioning() ? var0.getTransitionTo() : var0;
   }

   public static void naturalEnd(Object var0) {
      if (var0 == runner
         && runner != null
         && !ended
         && runner.isRunning()
         && !runner.isTransitioning()
         && current() == runner
         && holding(Minecraft.getInstance().player)) {
         ended = true;
         nextFinish = age;
      }
   }

   public static void tick(Player var0) {
      InspectGuard199.tick(var0);
      if (var0 == Minecraft.getInstance().player) {
         age++;
         if (held != null) {
            if (holding(var0) && controller(held) == controller && (runner == null ? age - armedAt <= 4 : age <= deadline)) {
               if (runner != null) {
                  if (ended) {
                     if (age >= nextFinish) {
                        ClientPlayNetworking.send(GunJamRev173.request(2, held, token));
                        nextFinish = age + 3;
                     }
                  } else if (current() != runner || !runner.isRunning()) {
                     clear(true);
                  }
               }
            } else {
               clear(true);
            }
         } else if (false && age >= nextHello) {
            nextHello = age + 20;
            ItemStack var1 = var0.getMainHandItem();
            if (GunJamRev173.eligible(var1)) {
               AnimationController var2 = controller(var1);
               if (var2 != null && (var2.containPrototype("inspect") || var2.containPrototype("inspect_empty") || var2.containPrototype("inspect_01"))) {
                  ClientPlayNetworking.send(GunJamRev173.request(0, var1, 10002));
               }
            }
         }
      }
   }

   public static String selectClip192(Object var0, String var1) {
      return NativeUnjam192.select(var0, var1, held, controller, runner);
   }
}
