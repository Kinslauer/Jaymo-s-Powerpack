package vn.taczdof;

import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import java.util.Objects;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class ScopeBreathRev38 {
   private static ScopeBreathRev38.State state = new ScopeBreathRev38.State(System.nanoTime());
   private static Object owner;
   private static Object previousGun;
   private static String previousScope;
   private static int previousSlot = -1;
   private static boolean warned;

   public static void tick(Object var0) {
      try {
         Minecraft var1 = Minecraft.getInstance();
         LocalPlayer var2 = var1.player;
         if (var2 == null) {
            BreathAudioRev39.stop(var1);
            return;
         }

         if (var0 != var2) {
            return;
         }

         if (owner != var2) {
            BreathAudioRev39.stop(var1);
            owner = var2;
            previousGun = null;
            previousScope = null;
            previousSlot = -1;
            state = new ScopeBreathRev38.State(System.nanoTime());
         }

         long var3 = var1.getWindow().getWindow();
         boolean var5 = GLFW.glfwGetKey(var3, 340) == 1 || GLFW.glfwGetKey(var3, 344) == 1;
         ItemStack var6 = var2.getMainHandItem();
         int var7 = var2.getInventory().selected;
         IGun var8 = var6 != null && var6.getItem() instanceof IGun var9 ? var9 : null;
         Identifier var17 = var8 == null ? null : var8.getGunId(var6);
         String var18 = var8 == null ? null : ScopeEligibility.scopeName(var8, var6);
         if (var7 != previousSlot || !Objects.equals(var17, previousGun) || !Objects.equals(var18, previousScope)) {
            BreathAudioRev39.stop(var1);
            previousSlot = var7;
            previousGun = var17;
            previousScope = var18;
            state.stop();
            if (state.holding) {
               state.holding = false;
               state.recovery = Math.max(state.recovery, 60);
               state.held = 0;
               state.releaseRequired = var5;
            }
         }

         boolean var11 = false;
         float var12 = 1.0F;
         if (var1.screen == null && !var2.isSpectator() && var1.options.getCameraType().isFirstPerson() && var6 != null && var6.getItem() instanceof IGun var13) {
            IClientPlayerGunOperator var20 = IClientPlayerGunOperator.fromLocalPlayer(var2);
            if (var20.isAim() && (state.holding || var20.getClientAimingProgress(1.0F) >= 0.9F) && !ScopeEligibility.scopeName(var13, var6).isEmpty()) {
               var12 = SmoothScrollZoom.zoom(var13, var6);
               var11 = Float.isFinite(var12) && var12 >= 3.999F;
            }
         }

         boolean var19 = state.holding;
         int var21 = state.held;
         double[] var15 = state.step(var11, var5, var12);
         BreathAudioRev39.update(var1, var11, var19, state.holding, var21);
         if (var15[0] != 0.0 || var15[1] != 0.0) {
            AimRecoilRev13.rotate(var2, -var15[0], -var15[1]);
         }
      } catch (ReflectiveOperationException | RuntimeException | LinkageError var16) {
         BreathAudioRev39.stop(Minecraft.getInstance());
         state.stop();
         state.holding = false;
         state.held = 0;
         if (!warned) {
            warned = true;
            System.err.println("[TaCZ Overhaul][BREATH_REV38] disabled for this update: " + var16);
         }
      }
   }

   public static boolean lateEligible(boolean var0, DofSettings var1) {
      var0 = PipLifecycleRev152.magnifiedStage(var0);
      return var0 && var1 != null && var1.fakePipEnabled
         ? GlassLightingRev193.markPack(DynamicShaderCompat.warfieldPackRev193())
         : ShaderLowDof.lateEligible(var0, var1);
   }

   static final class State {
      private final Random rng;
      int held;
      int recovery;
      int shake;
      int directionTicks;
      boolean holding;
      boolean releaseRequired;
      double vx;
      double vy;
      double tx;
      double ty;
      double shakeScale;

      State(long var1) {
         this.rng = new Random(var1);
      }

      void stop() {
         this.vx = this.vy = this.tx = this.ty = 0.0;
         this.directionTicks = 0;
      }

      double[] step(boolean var1, boolean var2, float var3) {
         if (var2 && this.recovery > 0) {
            this.releaseRequired = true;
         }

         if (!var2) {
            this.releaseRequired = false;
         }

         if (this.recovery > 0) {
            this.recovery--;
         }

         if (this.holding && (!var1 || !var2 || this.held >= 140)) {
            boolean var4 = this.held >= 140;
            this.shakeScale = var4 ? 1.0 : Math.min(0.55, this.held / 140.0);
            this.shake = var1 && this.held >= 8 ? 18 : 0;
            this.recovery = Math.max(this.recovery, var4 ? 60 : Math.min(40, this.held / 3));
            this.recovery = Math.max(this.recovery, 60);
            if (var4) {
               this.releaseRequired = var2;
            }

            this.holding = false;
            this.held = 0;
         }

         if (!var1) {
            this.stop();
            this.shake = 0;
            return new double[]{0.0, 0.0};
         }

         if (!this.holding && var2 && !this.releaseRequired && this.recovery == 0 && this.shake == 0) {
            this.holding = true;
            this.held = 0;
         }

         if (this.holding) {
            this.held++;
            this.vx = this.vy = 0.0;
            return new double[]{0.0, 0.0};
         }

         if (this.directionTicks-- <= 0) {
            double var14 = this.rng.nextDouble() * Math.PI * 2.0;
            double var6 = 0.28 + this.rng.nextDouble() * 0.17;
            this.tx = Math.cos(var14) * var6;
            this.ty = Math.sin(var14) * var6;
            this.directionTicks = 25 + this.rng.nextInt(31);
         }

         double var15 = 1.0 - Math.exp(-0.11904761904761905);
         this.vx = this.vx + (this.tx - this.vx) * var15;
         this.vy = this.vy + (this.ty - this.vy) * var15;
         double var16 = this.vx;
         double var8 = this.vy;
         if (this.shake > 0) {
            double var10 = (18 - this.shake) * 0.05;
            double var12 = Math.sin(Math.PI * var10 / 0.9);
            var16 += this.shakeScale * var12 * 0.85 * Math.sin(var10 * 24.0);
            var8 += this.shakeScale * var12 * 0.65 * Math.sin(var10 * 19.0 + 0.7);
            this.shake--;
         }

         double var17 = 4.0 / Math.max(4.0, var3);
         return new double[]{var8 * 0.05 * var17, var16 * 0.05 * var17};
      }
   }
}
