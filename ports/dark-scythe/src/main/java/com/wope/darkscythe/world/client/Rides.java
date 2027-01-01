package com.wope.darkscythe.world.client;

import com.wope.darkscythe.world.DeathWorld;
import com.wope.darkscythe.world.Giant;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/** Sitting on the giant: the attack is the giant's, and the eye stands back far enough to see them both. */
public final class Rides {
   private static final float FAR = 13.0F;
   private static int wait;
   private static float back;
   private static float backO;

   private Rides() {
   }

   private static Giant on() {
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null && mc.player.getVehicle() instanceof Giant g ? g : null;
   }

   public static boolean rides() {
      return on() != null;
   }

   /** The one who rides attacks. True: the giant does it for them. */
   public static boolean strikes() {
      if (on() == null) {
         return false;
      }

      if (wait <= 0) {
         wait = 3;
         DeathWorld.strikes();
      }

      return true;
   }

   public static void tick() {
      if (wait > 0) {
         wait--;
      }

      backO = back;
      back = back + ((on() != null ? 1 : 0) - back) * 0.09F;
      if (back < 0.003F) {
         back = 0.0F;
      }
   }

   /** How much farther back the camera goes. */
   public static float farther(float pt) {
      return back <= 0.0F ? 0.0F : FAR * Mth.lerp(pt, backO, back);
   }
}
