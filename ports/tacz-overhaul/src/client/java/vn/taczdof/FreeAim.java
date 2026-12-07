package vn.taczdof;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.animation.screen.RefitTransform;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class FreeAim {
   private static final FreeAimState STATE = new FreeAimState();
   private static LocalPlayer lastPlayer;
   private static Identifier lastGun;
   private static float lastYaw;
   private static float lastPitch;
   private static long lastNanos;
   private static boolean loaded;
   private static boolean enabled = true;
   private static boolean failed;
   private static float gain = 0.55F;
   private static float maxYaw = 7.0F;
   private static float maxPitch = 4.0F;
   private static float response = 24.0F;
   private static float adsScale = 1.0F;

   private static float val(Properties var0, String var1, float var2, float var3, float var4) {
      try {
         float var5 = Float.parseFloat(var0.getProperty(var1, ""));
         return Float.isFinite(var5) ? Math.max(var3, Math.min(var4, var5)) : var2;
      } catch (RuntimeException var6) {
         return var2;
      }
   }

   private static void load(Minecraft var0) {
      loaded = true;
      Path var1 = var0.gameDirectory.toPath().resolve("config/taczoverhaul-freeaim.properties");
      Properties var2 = new Properties();

      try {
         if (Files.isRegularFile(var1)) {
            try (InputStream var3 = Files.newInputStream(var1)) {
               var2.load(var3);
            }
         } else {
            Files.createDirectories(var1.getParent());
            var2.setProperty("enabled", "true");
            var2.setProperty("maxYawDegrees", "7.0");
            var2.setProperty("maxPitchDegrees", "4.0");
            var2.setProperty("mouseGain", "0.55");
            var2.setProperty("response", "24.0");
            var2.setProperty("adsScale", "1.0");

            try (OutputStream var11 = Files.newOutputStream(var1, StandardOpenOption.CREATE_NEW)) {
               var2.store(var11, "TaCZ Overhaul visual free aim; restart to apply changes");
            }
         }

         enabled = Boolean.parseBoolean(var2.getProperty("enabled", "true"));
         gain = val(var2, "mouseGain", 0.55F, 0.05F, 1.0F);
         maxYaw = val(var2, "maxYawDegrees", 7.0F, 1.0F, 12.0F);
         maxPitch = val(var2, "maxPitchDegrees", 4.0F, 1.0F, 8.0F);
         response = val(var2, "response", 24.0F, 4.0F, 60.0F);
         val(var2, "adsScale", 1.0F, 0.0F, 1.0F);
         adsScale = 1.0F;
      } catch (IOException | RuntimeException var10) {
         System.err.println("[TaCZ Overhaul] FreeAim config unavailable: " + var10);
      }
   }

   private static void reset() {
      FreeAimShotRev18.clear();
      STATE.reset();
      AdsMovementRev50.reset();
      lastPlayer = null;
      lastGun = null;
      lastNanos = 0L;
   }

   public static void apply(LocalPlayer var0, ItemStack var1, PoseStack var2, float var3) {
      if (!failed) {
         try {
            Minecraft var4 = Minecraft.getInstance();
            if (var4 == null) {
               return;
            }

            if (!loaded) {
               load(var4);
            }

            if (!enabled || var0 != var4.player || var4.gui.screen() != null || !var4.options.getCameraType().isFirstPerson()) {
               reset();
               return;
            }

            IGun var5 = IGun.getIGunOrNull(var1);
            if (var5 == null) {
               reset();
               return;
            }

            Identifier var6 = var5.getGunId(var1);
            IClientPlayerGunOperator var7 = IClientPlayerGunOperator.fromLocalPlayer(var0);
            float var8 = var7.getClientAimingProgress(var3);
            boolean var9 = var7.isAim();
            boolean var10 = RefitTransform.getOpeningProgress() > 0.001F;
            float var11 = var0.getYRot();
            float var12 = var0.getXRot();
            long var13 = System.nanoTime();
            if (!Float.isFinite(var11) || !Float.isFinite(var12) || !Float.isFinite(var8)) {
               reset();
               return;
            }

            if (lastPlayer != var0 || !Objects.equals(lastGun, var6) || lastNanos == 0L || var13 - lastNanos > 250000000L) {
               FreeAimState var31 = STATE;
               FreeAimShotRev18.clear();
               var31.reset();
               AdsMovementRev50.reset();
               lastPlayer = var0;
               lastGun = var6;
               lastYaw = var11;
               lastPitch = var12;
               lastNanos = var13;
               return;
            }

            float var15 = (float)(var13 - lastNanos) * 1.0E-9F;
            float var16 = FreeAimState.wrap(var11 - lastYaw);
            float var17 = var12 - lastPitch;
            lastYaw = var11;
            lastPitch = var12;
            lastNanos = var13;
            if (var10 || var8 >= 2.0F) {
               FreeAimState var30 = STATE;
               FreeAimShotRev18.clear();
               var30.reset();
               AdsMovementRev50.reset();
               return;
            }

            if (!var9 && !(var8 > 0.001F)) {
               boolean var29 = false;
            } else {
               boolean var10000 = true;
            }

            STATE.update(var16, var17, var15, gain, maxYaw, maxPitch, response, false);
            float var19 = 1.0F - Math.max(0.0F, Math.min(1.0F, var8 / 1.0F));
            var19 = var19 * var19 * (3.0F - 2.0F * var19) * (1.0F - adsScale) + adsScale;
            float var20 = STATE.yaw() * var19;
            float var21 = STATE.pitch() * var19;
            AdsMovementRev50.sample(var0, var8, var11, var15);
            var20 += AdsMovementRev50.yaw();
            var21 += AdsMovementRev50.pitch();
            float var22 = ScopeViewRev22.zoom(var5, var1, var8);
            var20 = ScopeViewRev22.limit(var20, var8, var22, false);
            var21 = ScopeViewRev22.limit(var21, var8, var22, true);
            FreeAimShotRev18.capture(var0, var1, var20, var21, var8);
            if (Math.abs(var20) > 0.001F) {
               var2.rotate(Axis.YP.rotationDegrees(-var20));
            }

            if (Math.abs(var21) > 0.001F) {
               var2.rotate(Axis.XP.rotationDegrees(-var21));
            }
         } catch (RuntimeException | LinkageError var23) {
            failed = true;
            reset();
            System.err.println("[TaCZ Overhaul] FreeAim disabled: " + var23);
         }
      }
   }
}
