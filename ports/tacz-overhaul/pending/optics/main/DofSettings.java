package vn.taczdof;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

public final class DofSettings {
   public boolean enabled = true;
   public float lowOpacity = 0.25F;
   public float highOpacity = 0.94F;
   public float scopeRadius = 0.168F;
   public float edgeFeather = 0.006F;
   public float lowEdgeWidth = 0.2F;
   public float zoomThreshold = 2.0F;
   public float lowBlurPixels = 2.4F;
   public float highBlurPixels = 7.0F;
   public boolean fakePipEnabled = true;
   public boolean unzoomOutside = true;
   public float pipCenterX = 0.0F;
   public float pipCenterY = -0.02F;
   public float renderScale = 0.45F;
   public int renderInterval = 2;
   public float fakePipZoom = 1.16F;
   public boolean autoPipZoom = true;
   public float autoPipScale = 0.75F;
   public float maxPipZoom = 2.75F;
   public float fakePipBlend = 1.0F;
   public float fakePipRadius = 0.17F;
   public float fakePipFeather = 0.007F;
   public float fakePipEdgeDarkening = 0.08F;
   public float pipZoomMultiplier = 1.0F;
   public float lensMaxZoom = 20.0F;
   public float pipSharpness = 0.55F;
   public boolean pipHQ = true;
   public boolean autoLensTracking = false;
   public float pipActivationStart = 0.48F;
   public float pipActivationFull = 0.78F;
   public float pipOverscan = 0.02F;
   public float pipInset = 0.015F;
   private static DofSettings instance;

   public static synchronized DofSettings get(File var0) {
      if (instance == null) {
         instance = new DofSettings();
         File var1 = new File(var0, "config/taczoverhaul-client.properties");
         instance.load(var1);
      }

      return instance;
   }

   void load(File var1) {
      Properties var2 = new Properties();
      if (var1.isFile()) {
         try (FileInputStream var3 = new FileInputStream(var1)) {
            var2.load(var3);
         } catch (IOException var9) {
            System.err.println("[TaCZ Overhaul] Could not read config: " + var9);
         }
      }

      this.enabled = Boolean.parseBoolean(var2.getProperty("enabled", String.valueOf(this.enabled)));
      this.lowOpacity = value(var2, "lowOpacity", this.lowOpacity, 0.0F, 1.0F);
      this.highOpacity = value(var2, "highOpacity", this.highOpacity, 0.0F, 1.0F);
      this.scopeRadius = value(var2, "scopeRadius", this.scopeRadius, 0.08F, 0.65F);
      this.edgeFeather = value(var2, "edgeFeather", this.edgeFeather, 0.005F, 0.18F);
      this.lowEdgeWidth = value(var2, "lowEdgeWidth", this.lowEdgeWidth, 0.04F, 0.48F);
      this.zoomThreshold = value(var2, "zoomThreshold", this.zoomThreshold, 1.2F, 20.0F);
      this.lowBlurPixels = value(var2, "lowBlurPixels", this.lowBlurPixels, 0.0F, 20.0F);
      this.highBlurPixels = value(var2, "highBlurPixels", this.highBlurPixels, 0.0F, 60.0F);
      this.fakePipEnabled = Boolean.parseBoolean(var2.getProperty("fakePipEnabled", String.valueOf(this.fakePipEnabled)));
      this.unzoomOutside = Boolean.parseBoolean(var2.getProperty("unzoomOutside", String.valueOf(this.unzoomOutside)));
      this.renderScale = value(var2, "renderScale", this.renderScale, 0.25F, 1.0F);
      this.pipCenterX = value(var2, "pipCenterX", this.pipCenterX, -0.25F, 0.25F);
      this.pipCenterY = value(var2, "pipCenterY", this.pipCenterY, -0.25F, 0.25F);
      this.renderInterval = Math.round(value(var2, "renderInterval", this.renderInterval, 1.0F, 4.0F));
      this.fakePipZoom = value(var2, "fakePipZoom", this.fakePipZoom, 1.0F, 3.0F);
      this.autoPipZoom = Boolean.parseBoolean(var2.getProperty("autoPipZoom", String.valueOf(this.autoPipZoom)));
      this.autoPipScale = value(var2, "autoPipScale", this.autoPipScale, 0.0F, 2.0F);
      this.maxPipZoom = value(var2, "maxPipZoom", this.maxPipZoom, 1.0F, 3.0F);
      this.pipZoomMultiplier = value(var2, "pipZoomMultiplier", this.pipZoomMultiplier, 0.25F, 2.0F);
      this.lensMaxZoom = value(var2, "lensMaxZoom", this.lensMaxZoom, 1.0F, 24.0F);
      this.pipSharpness = value(var2, "pipSharpness", this.pipSharpness, 0.0F, 1.25F);
      this.pipHQ = Boolean.parseBoolean(var2.getProperty("pipHQ", String.valueOf(this.pipHQ)));
      this.autoLensTracking = false;
      this.fakePipBlend = value(var2, "fakePipBlend", this.fakePipBlend, 0.0F, 1.0F);
      this.fakePipRadius = value(var2, "fakePipRadius", this.fakePipRadius, 0.08F, 0.65F);
      this.fakePipFeather = value(var2, "fakePipFeather", this.fakePipFeather, 0.005F, 0.1F);
      this.fakePipEdgeDarkening = value(var2, "fakePipEdgeDarkening", this.fakePipEdgeDarkening, 0.0F, 0.8F);
      this.pipActivationStart = value(var2, "pipActivationStart", this.pipActivationStart, 0.1F, 0.995F);
      this.pipActivationFull = value(var2, "pipActivationFull", this.pipActivationFull, 0.5F, 1.0F);
      this.pipOverscan = value(var2, "pipOverscan", this.pipOverscan, 0.0F, 0.08F);
      this.pipInset = value(var2, "pipInset", this.pipInset, 0.0F, 0.08F);
      int var10 = 0;

      try {
         var10 = Integer.parseInt(var2.getProperty("configVersion", "0"));
      } catch (NumberFormatException var6) {
      }

      if (var10 < 135) {
         if (Math.abs(this.pipActivationStart - 0.92F) < 1.0E-4F) {
            this.pipActivationStart = 0.68F;
         }

         if (Math.abs(this.pipActivationFull - 0.985F) < 1.0E-4F) {
            this.pipActivationFull = 0.9F;
         }

         if (Math.abs(this.fakePipRadius - 0.215F) < 1.0E-4F) {
            this.fakePipRadius = 0.225F;
         }

         if (Math.abs(this.fakePipFeather - 0.017F) < 1.0E-4F) {
            this.fakePipFeather = 0.007F;
         }

         if (Math.abs(this.fakePipEdgeDarkening - 0.18F) < 1.0E-4F) {
            this.fakePipEdgeDarkening = 0.08F;
         }
      }

      if (var10 < 136) {
         if (Math.abs(this.fakePipRadius - 0.225F) < 1.0E-4F) {
            this.fakePipRadius = 0.185F;
         }

         if (Math.abs(this.scopeRadius - 0.235F) < 1.0E-4F) {
            this.scopeRadius = 0.168F;
         }

         if (Math.abs(this.edgeFeather - 0.035F) < 1.0E-4F) {
            this.edgeFeather = 0.006F;
         }

         if (Math.abs(this.pipCenterY) < 1.0E-4F) {
            this.pipCenterY = -0.04F;
         }

         if (Math.abs(this.pipInset - 0.014F) < 1.0E-4F) {
            this.pipInset = 0.012F;
         }
      }

      if (var10 < 137 && Math.abs(this.pipActivationStart - 0.68F) < 1.0E-4F && Math.abs(this.pipActivationFull - 0.9F) < 1.0E-4F) {
         this.pipActivationStart = 0.48F;
         this.pipActivationFull = 0.78F;
      }

      if (var10 < 139) {
         if (Math.abs(this.fakePipRadius - 0.185F) < 1.0E-4F) {
            this.fakePipRadius = 0.17F;
         }

         if (Math.abs(this.pipCenterY + 0.04F) < 1.0E-4F) {
            this.pipCenterY = -0.02F;
         }

         if (Math.abs(this.pipInset - 0.012F) < 1.0E-4F) {
            this.pipInset = 0.015F;
         }

         this.autoLensTracking = false;
      }

      if (!var1.isFile() || var10 < 139) {
         this.save(var1);
      }
   }

   private static float value(Properties var0, String var1, float var2, float var3, float var4) {
      try {
         float var5 = Float.parseFloat(var0.getProperty(var1, String.valueOf(var2)));
         return Float.isFinite(var5) ? Math.min(var4, Math.max(var3, var5)) : var2;
      } catch (RuntimeException var6) {
         return var2;
      }
   }

   public synchronized void saveNow(File var1) {
      this.save(new File(var1, "config/taczoverhaul-client.properties"));
   }

   void save(File var1) {
      Properties var2 = new Properties();
      var2.setProperty("configVersion", "139");
      var2.setProperty("fakePipEnabled", String.valueOf(this.fakePipEnabled));
      var2.setProperty("unzoomOutside", String.valueOf(this.unzoomOutside));
      var2.setProperty("renderScale", String.valueOf(this.renderScale));
      var2.setProperty("pipCenterX", String.valueOf(this.pipCenterX));
      var2.setProperty("pipCenterY", String.valueOf(this.pipCenterY));
      var2.setProperty("renderInterval", String.valueOf(this.renderInterval));
      var2.setProperty("fakePipZoom", String.valueOf(this.fakePipZoom));
      var2.setProperty("autoPipZoom", String.valueOf(this.autoPipZoom));
      var2.setProperty("autoPipScale", String.valueOf(this.autoPipScale));
      var2.setProperty("maxPipZoom", String.valueOf(this.maxPipZoom));
      var2.setProperty("pipZoomMultiplier", String.valueOf(this.pipZoomMultiplier));
      var2.setProperty("lensMaxZoom", String.valueOf(this.lensMaxZoom));
      var2.setProperty("pipSharpness", String.valueOf(this.pipSharpness));
      var2.setProperty("pipHQ", String.valueOf(this.pipHQ));
      var2.setProperty("autoLensTracking", String.valueOf(this.autoLensTracking));
      var2.setProperty("fakePipBlend", String.valueOf(this.fakePipBlend));
      var2.setProperty("fakePipRadius", String.valueOf(this.fakePipRadius));
      var2.setProperty("fakePipFeather", String.valueOf(this.fakePipFeather));
      var2.setProperty("fakePipEdgeDarkening", String.valueOf(this.fakePipEdgeDarkening));
      var2.setProperty("pipActivationStart", String.valueOf(this.pipActivationStart));
      var2.setProperty("pipActivationFull", String.valueOf(this.pipActivationFull));
      var2.setProperty("pipOverscan", String.valueOf(this.pipOverscan));
      var2.setProperty("enabled", String.valueOf(this.enabled));
      var2.setProperty("lowOpacity", String.valueOf(this.lowOpacity));
      var2.setProperty("highOpacity", String.valueOf(this.highOpacity));
      var2.setProperty("scopeRadius", String.valueOf(this.scopeRadius));
      var2.setProperty("edgeFeather", String.valueOf(this.edgeFeather));
      var2.setProperty("lowEdgeWidth", String.valueOf(this.lowEdgeWidth));
      var2.setProperty("zoomThreshold", String.valueOf(this.zoomThreshold));
      var2.setProperty("lowBlurPixels", String.valueOf(this.lowBlurPixels));
      var2.setProperty("highBlurPixels", String.valueOf(this.highBlurPixels));
      File var3 = var1.getParentFile();
      if (var3 == null || var3.exists() || var3.mkdirs()) {
         try (FileOutputStream var4 = new FileOutputStream(var1)) {
            var2.store(var4, "TaCZ Overhaul - client visual settings; changes apply immediately when saved in game");
         } catch (IOException var9) {
            System.err.println("[TaCZ Overhaul] Could not save config: " + var9);
         }
      }
   }
}
