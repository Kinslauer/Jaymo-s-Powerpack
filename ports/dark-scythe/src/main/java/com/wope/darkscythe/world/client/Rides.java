package com.wope.darkscythe.world.client;

import com.mojang.logging.LogUtils;
import com.wope.darkscythe.world.DeathWorld;
import com.wope.darkscythe.world.Giant;
import java.lang.reflect.Method;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

public final class Rides {
   private static final double FAR = 13.0;
   private static Method zoom;
   private static Method move;
   private static boolean lost;
   private static int wait;
   private static float back;
   private static float backO;

   private Rides() {
   }

   private static Giant on() {
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null && mc.player.getVehicle() instanceof Giant g ? g : null;
   }
   public static void key(InteractionKeyMappingTriggered e) {
      if (e.isAttack() && on() != null) {
         e.setCanceled(true);
         e.setSwingHand(false);
         if (wait <= 0) {
            wait = 3;
            DeathWorld.strikes();
         }
      }
   }
   public static void tick(ClientTickEvent e) {
      if (e.phase == Phase.END) {
         if (wait > 0) {
            wait--;
         }

         backO = back;
         back = back + ((on() != null ? 1 : 0) - back) * 0.09F;
         if (back < 0.003F) {
            back = 0.0F;
         }
      }
   }
   public static void camera(ComputeCameraAngles e) {
      Camera c = e.getCamera();
      if (!(back <= 0.0F) && !lost && c.isDetached()) {
         try {
            if (zoom == null) {
               zoom = ObfuscationReflectionHelper.findMethod(Camera.class, "getMaxZoom", new Class[]{double.class});
               move = ObfuscationReflectionHelper.findMethod(Camera.class, "move", new Class[]{double.class, double.class, double.class});
            }

            double more = 13.0 * Mth.lerp((float)e.getPartialTick(), backO, back);
            double free = (Double)zoom.invoke(c, more);
            move.invoke(c, -free, 0.0, 0.0);
         } catch (Exception var6) {
            lost = true;
            LogUtils.getLogger().warn("The camera does not go farther back", var6);
         }
      }
   }
}
