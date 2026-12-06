package vn.taczdof.mixin;

import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import taczoverhaul.PersistentToggle;
import vn.persistentballistics.ImpactSettings;
import vn.persistentballistics.MaterialPass;

@Mixin(targets = "com.tacz.guns.entity.EntityKineticBullet", remap = false)
public abstract class PersistentMaterialMixin {
   @Shadow(remap = false)
   private boolean explosion;
   @Shadow(remap = false)
   private boolean igniteBlock;
   @Shadow(remap = false)
   private float damageModifier;
   @Unique
   private Vec3 overhaul$exit;
   @Unique
   private int overhaul$passes;
   @Unique
   private int overhaul$spent;
   @Unique
   private int overhaul$tier;

   @Inject(method = "onHitBlock", at = @At("HEAD"), remap = false, require = 1)
   private void overhaul$start(BlockHitResult var1, Vec3 var2, Vec3 var3, CallbackInfo var4) {
      MaterialPass.clearHit();
   }

   @Inject(
      method = "onHitBlock",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/entity/EntityKineticBullet;discard()V", ordinal = 1),
      cancellable = true,
      remap = false,
      require = 1
   )
   private void overhaul$material(BlockHitResult var1, Vec3 var2, Vec3 var3, CallbackInfo var4) {
      EntityKineticBullet var5 = (EntityKineticBullet)(Object)this;
      if (!this.explosion
         && !this.igniteBlock
         && !var5.isRemoved()
         && var5.level() instanceof ServerLevel var6
         && ImpactSettings.PENETRATION
         && PersistentToggle.enabled()) {
         try {
            MaterialPass.Decision var9 = MaterialPass.choose(var6, var1, var5.getDeltaMovement(), var5, this.overhaul$tier, this.overhaul$spent, this.overhaul$passes);
            if (var9 == null) {
               return;
            }

            this.overhaul$exit = var9.exit();
            this.overhaul$tier = var9.tier();
            this.overhaul$spent = this.overhaul$spent + var9.cost();
            this.overhaul$passes++;
            var4.cancel();
         } catch (RuntimeException | LinkageError var8) {
            this.overhaul$exit = null;
            MaterialPass.clearHit();
            MaterialPass.trace("hook error: " + var8);
         }
      } else {
         MaterialPass.clearHit();
      }
   }

   @Inject(method = "onHitBlock", at = @At(value = "RETURN", ordinal = 1), remap = false, require = 0)
   private void overhaul$eventCancelled(BlockHitResult var1, Vec3 var2, Vec3 var3, CallbackInfo var4) {
      MaterialPass.clearHit();
      MaterialPass.trace("original AmmoHitBlockEvent cancelled; respecting other mod");
   }

   @Inject(
      method = "tick",
      at = @At(value = "INVOKE", target = "Lcom/tacz/guns/entity/EntityKineticBullet;onBulletTick()V", shift = Shift.AFTER),
      cancellable = true,
      remap = false,
      require = 1
   )
   private void overhaul$advance(CallbackInfo var1) {
      if (this.overhaul$exit != null) {
         EntityKineticBullet var2 = (EntityKineticBullet)(Object)this;
         Vec3 var3 = this.overhaul$exit;
         this.overhaul$exit = null;
         if (!var2.isRemoved()) {
            Vec3 var4 = var2.getDeltaMovement();
            var2.setPos(var3.x, var3.y, var3.z);
            var2.setDeltaMovement(new Vec3(var4.x * 0.65, var4.y * 0.65, var4.z * 0.65));
            this.damageModifier *= 0.65F;
            var1.cancel();
         }
      }
   }
}
