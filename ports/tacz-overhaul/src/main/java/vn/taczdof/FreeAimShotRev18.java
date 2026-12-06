package vn.taczdof;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

public final class FreeAimShotRev18 {
   private static volatile FreeAimShotRev18.View world;
   private static volatile FreeAimShotRev18.View hand;
   private static volatile FreeAimShotRev18.Aim last;
   private static volatile FreeAimShotRev18.Lens lens;
   private static volatile boolean scopeReady;
   private static final long FRESH = 250000000L;

   /** On the server: the aim each player sent with their last shot, and the game tick it came in. */
   private static final Map<ServerPlayer, float[]> RECEIVED = new WeakHashMap<>();

   private FreeAimShotRev18() {
   }

   /**
    * TaCZ: Refabricated's shoot packet is a record with a fixed codec, so the free aim can't ride inside it as it did on
    * Forge. The client sends it as its own packet just before the shot (FreeAimSendRev18Mixin); packets on one
    * connection arrive in order, so the shot that follows uses it (FreeAimPacketRev18Mixin) and clears it.
    */
   public static void register() {
      PayloadTypeRegistry.serverboundPlay().register(AimPayload.TYPE, AimPayload.CODEC);
      ServerPlayNetworking.registerGlobalReceiver(AimPayload.TYPE, (payload, context) -> {
         synchronized (RECEIVED) {
            RECEIVED.put(context.player(), new float[]{payload.yaw(), payload.pitch()});
         }
      });
   }

   public record AimPayload(float yaw, float pitch) implements CustomPacketPayload {
      public static final Type<AimPayload> TYPE = new Type<>(Identifier.parse("taczoverhaul:free_aim"));
      public static final StreamCodec<RegistryFriendlyByteBuf, AimPayload> CODEC = StreamCodec.composite(
         ByteBufCodecs.FLOAT, AimPayload::yaw, ByteBufCodecs.FLOAT, AimPayload::pitch, AimPayload::new);

      @Override
      public Type<AimPayload> type() {
         return TYPE;
      }
   }

   public static void clear() {
      last = null;
      lens = null;
      scopeReady = false;
   }

   public static void fov(boolean var0, double var1) {
      if (Double.isFinite(var1) && !(var1 < 1.0) && !(var1 > 175.0)) {
         FreeAimShotRev18.View var3 = new FreeAimShotRev18.View(var1, System.nanoTime());
         if (var0) {
            world = var3;
         } else {
            hand = var3;
         }
      }
   }

   static float clamp(float var0, float var1) {
      return Float.isFinite(var0) ? Math.max(-var1, Math.min(var1, var0)) : 0.0F;
   }

   static float[] project(float var0, float var1, double var2) {
      double var4 = Math.toRadians(var0);
      double var6 = Math.toRadians(var1);
      if (!Double.isFinite(var2) || var2 <= 0.0) {
         var2 = 1.0;
      }

      double var8 = Math.sin(var4) * Math.cos(var6) * var2;
      double var10 = Math.cos(var4) * Math.cos(var6);
      double var12 = -Math.sin(var6) * var2;
      return new float[]{
         clamp((float)Math.toDegrees(Math.atan2(var8, var10)), 24.0F), clamp((float)Math.toDegrees(Math.atan2(-var12, Math.hypot(var8, var10))), 16.0F)
      };
   }

   public static void capture(Object var0, Object var1, float var2, float var3) {
      capture(var0, var1, var2, var3, 0.0F);
   }

   public static void capture(Object var0, Object var1, float var2, float var3, float var4) {
      scopeReady = Float.isFinite(var4) && var4 >= 0.85F;
      lens = null;
      long var5 = System.nanoTime();
      FreeAimShotRev18.View var7 = world;
      FreeAimShotRev18.View var8 = hand;
      double var9 = 1.0;
      if (var7 != null && var8 != null && var5 - var7.time < 250000000L && var5 - var8.time < 250000000L) {
         var9 = Math.tan(Math.toRadians(var7.fov) * 0.5) / Math.tan(Math.toRadians(var8.fov) * 0.5);
      }

      float[] var11 = project(clamp(var2, 12.0F), clamp(var3, 8.0F), var9);
      last = new FreeAimShotRev18.Aim(var0, var1, var11[0], var11[1], var5);
   }

   static float[] screenRay(float var0, float var1, double var2, double var4) {
      double var6 = Math.tan(Math.toRadians(var2) * 0.5);
      double var8 = (2.0F * var0 - 1.0F) * var6 * var4;
      double var10 = (2.0F * var1 - 1.0F) * var6;
      return new float[]{(float)Math.toDegrees(Math.atan2(var8, 1.0)), (float)Math.toDegrees(Math.atan2(-var10, Math.hypot(var8, 1.0)))};
   }

   public static boolean scopeReady() {
      return scopeReady && last != null && System.nanoTime() - last.time < 250000000L;
   }

   public static void opticalCenter(float var0, float var1, double var2) {
      if (scopeReady()) {
         long var4 = System.nanoTime();
         FreeAimShotRev18.Aim var6 = last;
         FreeAimShotRev18.View var7 = world;
         if (var6 != null
            && var7 != null
            && var4 - var6.time <= 250000000L
            && var4 - var7.time <= 250000000L
            && Float.isFinite(var0)
            && Float.isFinite(var1)
            && Double.isFinite(var2)
            && !(var2 < 0.4)
            && !(var2 > 5.0)
            && !(var0 < 0.03)
            && !(var0 > 0.97)
            && !(var1 < 0.03)
            && !(var1 > 0.97)) {
            float[] var8 = screenRay(var0, var1, var7.fov, var2);
            if (!(Math.abs(var8[0]) > 24.0F) && !(Math.abs(var8[1]) > 16.0F)) {
               last = new FreeAimShotRev18.Aim(var6.player, var6.stack, var8[0], var8[1], var6.time);
               lens = new FreeAimShotRev18.Lens(var0, var1, var4);
            }
         }
      }
   }

   public static float[] lensOffset(int var0, int var1, float var2) {
      long var3 = System.nanoTime();
      if (scopeReady() && var0 > 0 && var1 > 0 && Float.isFinite(var2) && !(var2 < 1.0F)) {
         FreeAimShotRev18.Lens var5 = lens;
         FreeAimShotRev18.Aim var6 = last;
         FreeAimShotRev18.View var7 = world;
         if (var6 != null && var7 != null && var3 - var6.time <= 250000000L && var3 - var7.time <= 250000000L) {
            double var8;
            double var10;
            if (var5 != null && var3 - var5.time < 250000000L) {
               var8 = var5.u;
               var10 = var5.v;
            } else {
               double var12 = Math.toRadians(var6.yaw);
               double var14 = Math.toRadians(var6.pitch);
               double var16 = Math.tan(Math.toRadians(var7.fov) * 0.5);
               var8 = 0.5 + 0.5 * Math.tan(var12) / (var16 * ((double)var0 / var1));
               var10 = 0.5 - 0.5 * Math.tan(var14) / (var16 * Math.cos(var12));
            }

            float var18 = 1.0F - 1.0F / var2;
            return new float[]{(float)Math.max(-0.45, Math.min(0.45, (var8 - 0.5) * var18)), (float)Math.max(-0.45, Math.min(0.45, (var10 - 0.5) * var18))};
         } else {
            return new float[]{0.0F, 0.0F};
         }
      } else {
         return new float[]{0.0F, 0.0F};
      }
   }

   /** The free aim to send with the shot {@code var1} is about to fire (client). */
   public static AimPayload attach(LivingEntity var1) {
      FreeAimShotRev18.Aim var3 = last;
      return var3 != null && var3.player == var1 && var1 != null && var3.stack == var1.getMainHandItem() && System.nanoTime() - var3.time < 250000000L
         ? new AimPayload(var3.yaw, var3.pitch)
         : new AimPayload(0.0F, 0.0F);
   }

   static float[] compose(float var0, float var1, float var2, float var3) {
      double var4 = Math.toRadians(clamp(var2, 24.0F));
      double var6 = Math.toRadians(clamp(var3, 16.0F));
      double var8 = Math.toRadians(clamp(var0, 90.0F));
      double var10 = Math.sin(var4) * Math.cos(var6);
      double var12 = Math.cos(var4) * Math.cos(var6);
      double var14 = -Math.sin(var6);
      double var16 = Math.cos(var8) * var12 + Math.sin(var8) * var14;
      double var18 = Math.sin(var8) * var12 - Math.cos(var8) * var14;
      return new float[]{(float)Math.toDegrees(Math.atan2(var18, Math.hypot(var10, var16))), var1 + (float)Math.toDegrees(Math.atan2(var10, var16))};
   }

   public static ShootResult shoot(IGunOperator var0, Supplier<Float> var1, Supplier<Float> var2, long var3, float var5, ServerPlayer var6) {
      float[] var7;
      synchronized (RECEIVED) {
         var7 = RECEIVED.remove(var6);
      }
      if (var7 != null) {
         float var8 = clamp(var7[0], 24.0F);
         float var9 = clamp(var7[1], 16.0F);
         return var8 == 0.0F && var9 == 0.0F
            ? var0.shoot(var1, var2, var3, var5)
            : var0.shoot(() -> compose((Float)var1.get(), 0.0F, var8, var9)[0], () -> compose((Float)var1.get(), (Float)var2.get(), var8, var9)[1], var3, var5);
      } else {
         return var0.shoot(var1, var2, var3, var5);
      }
   }

   private record Aim(Object player, Object stack, float yaw, float pitch, long time) {
   }

   private record Lens(float u, float v, long time) {
   }

   private record View(double fov, long time) {
   }
}
