package vn.taczdof.mag;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.animation.AnimationController;
import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.client.animation.statemachine.LuaAnimationStateMachine;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.client.resource.GunDisplayInstance;
import java.util.Locale;
import net.minecraft.world.entity.LivingEntity;
import vn.taczdof.ExtrasRev104;

public final class ClientReloadLockRev16 {
   public static boolean locked(LivingEntity var0) {
      if (!ExtrasRev104.magazine()) {
         return false;
      }

      try {
         ReloadState var1 = IGunOperator.fromLivingEntity(var0).getSynReloadState();
         if (var1 != null && var1.getStateType().isReloading()) {
            return true;
         }

         GunDisplayInstance var2 = (GunDisplayInstance)TimelessAPI.getGunDisplay(var0.getMainHandItem()).orElse(null);
         if (var2 == null) {
            return false;
         }

         LuaAnimationStateMachine var3 = var2.getAnimationStateMachine();
         if (var3 == null || !var3.isInitialized()) {
            return false;
         }

         AnimationController var4 = var3.getAnimationController();
         if (var4 == null) {
            return false;
         }

         Iterable var5 = var4.getUpdatingTrackArray();
         if (var5 == null) {
            return false;
         }

         for (Object var7o : var5) {
            Integer var7 = (Integer)var7o;
            if (var7 != null) {
               ObjectAnimationRunner var8 = var4.getAnimation(var7);
               if (var8 != null) {
                  if ((var8.isRunning() && !var8.isHolding() && !var8.isStopped() || var8.isTransitioning()) && isReload(var8)) {
                     return true;
                  }

                  if (var8.isTransitioning() && isReload(var8.getTransitionTo())) {
                     return true;
                  }
               }
            }
         }
      } catch (RuntimeException | LinkageError var9) {
      }

      return false;
   }

   private static boolean isReload(ObjectAnimationRunner var0) {
      if (var0 != null && var0.getAnimation() != null) {
         String var1 = var0.getAnimation().name;
         return Rev30Hooks.visualReloadLock(var1 != null && var1.toLowerCase(Locale.ROOT).contains("reload"), var0);
      } else {
         return Rev30Hooks.visualReloadLock(false, var0);
      }
   }
}
