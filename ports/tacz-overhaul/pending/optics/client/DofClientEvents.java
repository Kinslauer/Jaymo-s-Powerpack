package vn.taczdof;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.lwjgl.opengl.GL30;

public final class DofClientEvents {
   private static final Identifier CHAIN_ID = Identifier.fromNamespaceAndPath("taczoverhaul", "shaders/post/scope_dof.json");
   private static PostChain chain;
   private static EffectInstance effect;
   private static RenderTarget output;
   private static RenderTarget mainTarget;
   private static ResourceManager manager;
   private static int lastW = -1;
   private static int lastH = -1;
   private static boolean broken;
   private static int renderedFrames;
   private static int seenStages;
   private static int aimFrames;
   private static float lastAim;
   private static float lastZoom;

   public static int seenStages() {
      return seenStages;
   }

   public static int aimFrames() {
      return aimFrames;
   }

   public static float lastAim() {
      return lastAim;
   }

   public static float lastZoom() {
      return lastZoom;
   }

   private DofClientEvents() {
   }

   public static boolean isBroken() {
      return broken;
   }

   public static boolean isPipBroken() {
      return broken;
   }

   public static boolean isSecondPass() {
      return false;
   }

   public static int renderedFrames() {
      return renderedFrames;
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void afterWorld(RenderLevelStageEvent var0) {
      if (!LateCaptureRev195.queue(var0)) {
         if (WarfieldLateHand.selectStage(var0.getStage(), Stage.AFTER_LEVEL, Stage.AFTER_ENTITIES)) {
            if (FrameCaptureRev185.claim(DualOpticRev157.frame())) {
               NativeLensPip.clearSnapshotRev23();
               lastAim = 0.0F;
               seenStages++;
               if (!broken) {
                  Minecraft var10000 = Minecraft.getInstance();
                  PipLifecycleRev152.frameContext(var10000);
                  Minecraft var1 = var10000;
                  if (var1.player != null && var1.screen == null) {
                     DofSettings var2 = DofSettings.get(var1.gameDirectory);
                     if (var2.enabled || var2.fakePipEnabled) {
                        ItemStack var3 = var1.player.getMainHandItem();
                        if (var3.getItem() instanceof IGun var4) {
                           float var30 = var0.getPartialTick();
                           float var6 = PipLifecycleRev152.earlyAim(
                              DofLogic.clamp(IClientPlayerGunOperator.fromLocalPlayer(var1.player).getClientAimingProgress(var30)),
                              IClientPlayerGunOperator.fromLocalPlayer(var1.player).getClientAimingProgress(1.0F),
                              var1.player,
                              var3,
                              var2,
                              var4
                           );
                           lastAim = var6;
                           if (!(var6 < 5.0E-5F)) {
                              aimFrames++;
                              float var7 = SmoothScrollZoom.zoom(var4, var3);
                              if (!Float.isFinite(var7) || var7 <= 0.0F) {
                                 var7 = 1.0F;
                              }

                              lastZoom = var7;
                              float var10001 = var2.zoomThreshold;
                              LensTimingRev48.configure(var2.fakePipEnabled & var2.unzoomOutside);
                              boolean var8 = ThermalDofBridge.magnified(var7, var10001, var4, var3);
                              ScopeProfiles.Profile var9 = var8 ? ScopeProfiles.existing(ScopeProfiles.key(var4, var3), var1.gameDirectory, var2) : null;
                              float var10 = var9 != null ? var9.start : var2.pipActivationStart;
                              float var11 = var9 != null ? var9.end : var2.pipActivationFull;
                              var10 = Math.max(var10 - 0.06F, 0.04F);
                              var11 -= 0.06F;
                              float var12 = var8 && var2.fakePipEnabled ? ThermalDofBridge.syntheticPipBlend(var6, var10, var11) : 0.0F;
                              boolean var13 = PipLifecycleRev152.effectiveActive(var12 > 4.0E-5F);
                              RenderTarget var14 = var1.getMainRenderTarget();
                              float var15 = var2.unzoomOutside ? DofLogic.pipZoom(var7, var2) : 1.0F;
                              PipLifecycleRev152.capture(
                                 var14, var13, var15, var12 * var2.fakePipBlend, var2.pipSharpness, var4, var3, var6, var7, var2.fakePipEnabled, var2
                              );
                              if (WarfieldPipBridge.active()) {
                                 ShaderLowDof.apply(var8, var6, var2, WarfieldLateHand.dofLate());
                              } else {
                                 boolean var16 = var8 && var13 && NativeLensPip.nativeActive();
                                 int var17 = var14.viewWidth;
                                 int var18 = var14.viewHeight;
                                 if (var17 > 0 && var18 > 0) {
                                    try {
                                       ResourceManager var19 = var1.getResourceManager();
                                       if (chain == null || var14 != mainTarget || manager != var19 || var17 != lastW || var18 != lastH) {
                                          create(var1, var14, var19, var17, var18);
                                       }

                                       if (effect != null && output != null) {
                                          set("ScopeMode", var8 ? 1.0F : 0.0F);
                                          set("ScopeRadius", var2.scopeRadius);
                                          set("EdgeFeather", var2.edgeFeather);
                                          set("LowEdgeWidth", var2.lowEdgeWidth);
                                          set("BlurPixels", var2.enabled ? (var8 ? var2.highBlurPixels : var2.lowBlurPixels) : 0.0F);
                                          set("BlurOpacity", var2.enabled ? LowDofStrength.opacity(var6, var8, var2) : 0.0F);
                                          set("ScopeNativeStencil", var16 ? 1.0F : 0.0F);
                                          set("PipEnabled", 0.0F);
                                          set("PipBlend", var12 * var2.fakePipBlend);
                                          set("PipZoom", var15);
                                          float var20 = var9 != null ? var9.radius : var2.fakePipRadius;
                                          float var21 = var9 != null ? var9.inset : var2.pipInset;
                                          float var22 = ScopeProfiles.bound(var20 - var21, 0.075F, 0.19F);
                                          float var23 = DofLogic.smoothRange(var6, var10, Math.max(0.98F, var11));
                                          float var24 = ScopeProfiles.bound(var22 * var23, 4.0E-5F, 0.19F);
                                          set("PipRadius", var24);
                                          set("PipFeather", Math.min(var2.fakePipFeather, Math.max(0.002F, var24 * 0.16F)));
                                          set("PipCenterX", var9 != null ? var9.centerX : var2.pipCenterX);
                                          set("PipCenterY", var9 != null ? var9.centerY : var2.pipCenterY);
                                          set("PipEdgeDarkening", var2.fakePipEdgeDarkening);
                                          set("PipSharpness", var2.pipSharpness);
                                          set("PipHQ", var2.pipHQ ? 1.0F : 0.0F);
                                          chain.process(var30);
                                          GL30.glBindFramebuffer(36008, output.frameBufferId);
                                          GL30.glBindFramebuffer(36009, var14.frameBufferId);
                                          GL30.glBlitFramebuffer(0, 0, output.viewWidth, output.viewHeight, 0, 0, var17, var18, 16384, 9729);
                                          LowDofStrength.report(var6, var8, var2, "vanilla");
                                          renderedFrames++;
                                          return;
                                       }
                                    } catch (Exception | LinkageError var28) {
                                       System.err.println("[TaCZ Overhaul] World-color pass failed; disabling effect to protect native scope: " + var28);
                                       var28.printStackTrace();
                                       broken = true;
                                       dispose();
                                       return;
                                    } finally {
                                       var14.bindWrite(true);
                                       RenderSystem.enableDepthTest();
                                       RenderSystem.depthMask(true);
                                       RenderSystem.colorMask(true, true, true, true);
                                       GL30.glBindFramebuffer(36008, var14.frameBufferId);
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static void create(Minecraft var0, RenderTarget var1, ResourceManager var2, int var3, int var4) throws Exception {
      dispose();
      TextureManager var5 = var0.getTextureManager();
      PostChain var6 = new PostChain(var5, var2, var1, CHAIN_ID);

      try {
         var6.resize(var3, var4);
         Field var7 = PostChain.class.getDeclaredField("passes");
         var7.setAccessible(true);
         List var8 = (List)var7.get(var6);
         if (var8.size() != 1) {
            throw new IOException("Expected one color-only post pass");
         }

         EffectInstance var9 = ((PostPass)var8.get(0)).getEffect();
         RenderTarget var10 = var6.getTempTarget("swap");
         if (var9 != null && var10 != null) {
            chain = var6;
            effect = var9;
            output = var10;
            mainTarget = var1;
            manager = var2;
            lastW = var3;
            lastH = var4;
         } else {
            throw new IOException("Missing post shader or swap target");
         }
      } catch (Exception | LinkageError var12) {
         try {
            var6.close();
         } catch (Exception var11) {
         }

         throw var12;
      }
   }

   private static void set(String var0, float var1) {
      Uniform var2 = effect.getUniform(var0);
      if (var2 != null) {
         var2.set(var1);
      }
   }

   private static void dispose() {
      if (chain != null) {
         try {
            chain.close();
         } catch (Exception var1) {
         }
      }

      chain = null;
      effect = null;
      output = null;
      mainTarget = null;
      manager = null;
      lastH = -1;
      lastW = -1;
   }

   public static void resetShaderPipeline() {
      broken = false;
   }
}
