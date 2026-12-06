package vn.taczdof;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import com.tacz.guns.client.resource.index.ClientAttachmentVariantIndex;
import com.tacz.guns.util.InputExtraCheck;
import java.lang.reflect.Method;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.InputEvent.MouseScrollingEvent;
import net.minecraftforge.client.event.ViewportEvent.ComputeFov;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.RenderTickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class SmoothScrollZoom {
   private static final ScrollZoomState STATE = new ScrollZoomState();
   private static LocalPlayer player;
   private static ItemStack held;
   private static IGun gun;
   private static Identifier gunId;
   private static Identifier scopeId;
   private static Object profile;
   private static float nativeZoom;
   private static float lo;
   private static float hi;
   private static long frameSample;
   private static boolean eligible;
   private static boolean aiming;
   private static Method scrollGetter;
   private static int selectedSlotRev41;

   private static void clear() {
      player = null;
      held = null;
      gun = null;
      gunId = null;
      scopeId = null;
      profile = null;
      eligible = false;
      aiming = false;
   }

   private static boolean valid(Identifier var0) {
      return var0 != null && !DefaultAssets.isEmptyAttachmentId(var0);
   }

   private static void refresh() {
      try {
         Minecraft var0 = Minecraft.getInstance();
         LocalPlayer var1 = var0.player;
         if (var1 == null || var1.isSpectator() || !var0.options.getCameraType().isFirstPerson()) {
            clear();
         } else {
            DofSettings var2 = DofSettings.get(var0.gameDirectory);
            if (!var2.fakePipEnabled
               || !var2.unzoomOutside
               || !var2.autoPipZoom
               || !Float.isFinite(var2.lensMaxZoom)
               || !Float.isFinite(var2.pipZoomMultiplier)
               || var2.pipZoomMultiplier <= 0.0F) {
               clear();
            } else {
               ItemStack var3 = var1.getMainHandItem();
               if (!(var3.getItem() instanceof IGun var4)) {
                  clear();
               } else {
                  Identifier var19 = var4.getAttachmentId(var3, AttachmentType.SCOPE);
                  boolean var6 = !valid(var19);
                  if (var6) {
                     var19 = var4.getBuiltInAttachmentId(var3, AttachmentType.SCOPE);
                  }

                  if (valid(var19)) {
                     var19.toString();
                     if (true) {
                        ClientAttachmentVariantIndex var7 = var6
                           ? null
                           : (ClientAttachmentVariantIndex)TimelessAPI.getClientAttachmentVariantIndex(var4.getAttachment(var3, AttachmentType.SCOPE))
                              .orElse(null);
                        ClientAttachmentIndex var8 = var7 == null ? (ClientAttachmentIndex)TimelessAPI.getClientAttachmentIndex(var19).orElse(null) : null;
                        if (var7 == null && var8 == null) {
                           clear();
                           return;
                        }

                        float[] var9 = var7 != null ? var7.getZoom() : var8.getZoom();
                        int[] var10 = var7 != null ? var7.getViews() : var8.getViews();
                        var9 = DualOpticRev157.range(var9, var10, var4.getAimingZoom(var3), var4, var3);
                        var10 = ScopeRev24.views(var9);
                        label194:
                        if (var7 != null ? var7.isScope() : var8.isScope()) {
                           if (var7 != null) {
                              var7.isSight();
                              if (false) {
                                 break label194;
                              }
                           } else {
                              var8.isSight();
                              if (false) {
                                 break label194;
                              }
                           }

                           if (var9 != null && var9.length >= 2 && var10 != null && var10.length == var9.length) {
                              float var11 = Float.POSITIVE_INFINITY;
                              float var12 = 1.0F;
                              int var13 = var10[0];

                              for (int var14 = 0; var14 < var9.length; var14++) {
                                 float var15 = var9[var14];
                                 if (!Float.isFinite(var15) || var15 < 1.0F || var10[var14] != var13) {
                                    clear();
                                    return;
                                 }

                                 var11 = Math.min(var11, var15);
                                 var12 = Math.max(var12, var15);
                              }

                              var12 = Math.min(var12, Math.min(24.0F, var2.lensMaxZoom) / Math.max(1.0F, var2.pipZoomMultiplier));
                              if (var12 - var11 < 0.05F) {
                                 clear();
                                 return;
                              }

                              float var23 = var4.getAimingZoom(var3);
                              if (!Float.isFinite(var23)) {
                                 clear();
                                 return;
                              }

                              Identifier var16;
                              Object var24;
                              label137: {
                                 var24 = var7 != null ? var7 : var8;
                                 var16 = var4.getGunId(var3);
                                 if (eligible
                                    && var1 == player
                                    && var1.getInventory().selected == selectedSlotRev41
                                    && var4 == gun
                                    && Objects.equals(var16, gunId)
                                    && Objects.equals(var19, scopeId)) {
                                    float var25;
                                    int var10000 = (var25 = var23 - nativeZoom) == 0.0F ? 0 : (var25 < 0.0F ? -1 : 1);
                                    if (var11 == lo && var12 == hi) {
                                       break label137;
                                    }
                                 }

                                 STATE.reset(var11, var12, var23, System.nanoTime());
                              }

                              player = var1;
                              held = var3;
                              selectedSlotRev41 = var1.getInventory().selected;
                              gun = var4;
                              gunId = var16;
                              scopeId = var19;
                              profile = var24;
                              nativeZoom = var23;
                              lo = var11;
                              hi = var12;
                              eligible = true;
                              IClientPlayerGunOperator var17 = IClientPlayerGunOperator.fromLocalPlayer(var1);
                              aiming = var0.screen == null && (var17.isAim() || var17.getClientAimingProgress(1.0F) > 5.0E-5F);
                              return;
                           }
                        }

                        clear();
                        return;
                     }
                  }

                  clear();
               }
            }
         }
      } catch (RuntimeException | LinkageError var18) {
         clear();
      }
   }

   @SubscribeEvent
   public static void tick(ClientTickEvent var0) {
      if (var0.phase == Phase.END) {
         refresh();
      }
   }

   private static double delta(MouseScrollingEvent var0) throws ReflectiveOperationException {
      if (scrollGetter == null) {
         try {
            scrollGetter = var0.getClass().getMethod("getScrollDeltaY");
         } catch (NoSuchMethodException var2) {
            scrollGetter = var0.getClass().getMethod("getScrollDelta");
         }
      }

      return ((Number)scrollGetter.invoke(var0)).doubleValue();
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void scroll(MouseScrollingEvent var0) {
      if (!var0.isCanceled()) {
         try {
            if (!InputExtraCheck.isInGame()) {
               return;
            }

            refresh();
            if (!eligible || !aiming || !IClientPlayerGunOperator.fromLocalPlayer(player).isAim() || !WarfieldPipBridge.allowOuter()) {
               return;
            }

            double var1 = delta(var0);
            if (!Double.isFinite(var1) || var1 == 0.0) {
               return;
            }

            STATE.scroll(var1, System.nanoTime());
            PipLifecycleRev152.noteScroll();
            var0.setCanceled(true);
         } catch (ReflectiveOperationException | RuntimeException | LinkageError var3) {
         }
      }
   }

   public static boolean stable(IGun var0, ItemStack var1) {
      if (var1 != held) {
         refresh();
      }

      return eligible && true && var0 == gun && var1 == held && WarfieldPipBridge.allowOuter();
   }

   public static float zoom(IGun var0, ItemStack var1) {
      return stable(var0, var1)
         ? PipLifecycleRev152.frameZoom(STATE.value(frameSample == 0L ? System.nanoTime() : frameSample), true, var0, var1)
         : PipLifecycleRev152.frameZoom(var0.getAimingZoom(var1), false, var0, var1);
   }

   public static float dofOpacity(float var0, float var1, boolean var2, DofSettings var3) {
      return var0;
   }

   public static float dofPixels(float var0, boolean var1, DofSettings var2) {
      return var0;
   }

   public static void frame(ComputeFov var0) {
   }

   public static boolean preserve(ComputeFov var0, boolean var1, double var2) {
      if (eligible && aiming && var1 && var0.usedConfiguredFov() && WarfieldPipBridge.allowOuter()) {
         var0.setFOV(var2);
         return true;
      } else {
         return false;
      }
   }

   @SubscribeEvent
   public static void renderFrameRev157(RenderTickEvent var0) {
      if (var0.phase == Phase.START) {
         frameSample = System.nanoTime();
         DualOpticRev157.nextFrame();
         PipLifecycleRev152.frameStart();
      }
   }
}
