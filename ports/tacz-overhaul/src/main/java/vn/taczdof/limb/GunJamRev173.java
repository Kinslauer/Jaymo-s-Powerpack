package vn.taczdof.limb;

import vn.taczdof.port.StackTag;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.item.IGun;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import cn.sh1rocu.tacz.api.event.PlayerTickEvent;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class GunJamRev173 {
   static final String TAG = "TaCZOverhaulJam173";
   static final Map<Player, GunJamRev173.Session> SESSIONS = new WeakHashMap<>();
   static final Random rng = new Random();
   static boolean ready;

   public static void init() {
      if (!ready) {
         PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
         ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (request, context) -> accept(context.player(), request));
         Jams.init();
         PlayerTickEvent.END.register(event -> {
            if (!event.getEntity().level().isClientSide()) {
               serverTick(event.getEntity());
               Jams.serverTick(event.getEntity());
            }
         });
         com.tacz.guns.api.event.common.GunShootEvent.CALLBACK.register(GunJamRev173::shoot);
         GunFireEvent.CALLBACK.register(GunJamRev173::fire);
         GunReloadEvent.CALLBACK.register(GunJamRev173::reload);
         ready = true;
      }
   }

   static String id(ItemStack var0) {
      try {
         IGun var1 = IGun.getIGunOrNull(var0);
         return var1 == null ? "" : var1.getGunId(var0).toString();
      } catch (RuntimeException | LinkageError var2) {
         return "";
      }
   }

   /** Whether the gun can jam: every TaCZ gun but the pack's old-world ones ({@link Jams#eligible}). */
   static boolean eligible(ItemStack var0) {
      return Jams.eligible(var0);
   }

   public static boolean jammed(ItemStack var0) {
      try {
         return Jams.kind(var0) != Jams.NONE && !WeaponConditionRev172.external(var0);
      } catch (RuntimeException | LinkageError var2) {
         return false;
      }
   }

   static void setJam(ItemStack var0, boolean var1) {
      StackTag.putInt(var0, "TaCZOverhaulJam173", var1 ? 1 : 0);
   }

   static synchronized GunJamRev173.Session observe(Player var0) {
      ItemStack var1 = var0.getMainHandItem();
      GunJamRev173.Session var2 = SESSIONS.computeIfAbsent(var0, var0x -> new GunJamRev173.Session());
      String var3 = id(var1);
      if (var2.stack != var1 || !var3.equals(var2.id)) {
         var2.stack = var1;
         var2.id = var3;
         var2.supported = false;
         var2.started = -1;
         var2.lease = 0;
         var2.token = 0;
         var2.clip = var2.activeClip = -1;
      }

      return var2;
   }

   /**
    * Overhaul's own unjam by inspecting, which the pack no longer uses (Andy's gun jam picks, 2026-12-18: R clears a jam,
    * {@link Jams}; T only inspects). Requests from it are ignored.
    */
   static synchronized void accept(Player var0, GunJamRev173.Request var1) {
      if (false && var0.isAlive()) {
         GunJamRev173.Session var2 = observe(var0);
         ItemStack var3 = var2.stack;
         if (var2.id.hashCode() == var1.gunHash && eligible(var3)) {
            if (true) {
               switch (var1.op) {
                  case 0:
                     int var4 = var1.token - 1;
                     if (InspectTime181.allowed(var2.id, var4)) {
                        var2.supported = true;
                        var2.clip = var4;
                        var2.lease = var2.age + 100;
                     }
                     break;
                  case 1:
                     if (jammed(var3) && var2.supported && var2.age <= var2.lease && var2.started < 0 && var1.token != 0) {
                        var2.started = var2.age;
                        var2.token = var1.token;
                        var2.activeClip = var2.clip;
                     }
                     break;
                  case 2:
                     if (jammed(var3)
                        && var2.started >= 0
                        && var2.token == var1.token
                        && InspectTime181.allowed(var2.id, var2.activeClip)
                        && var2.age - var2.started >= InspectTime181.ticks(var2.activeClip)) {
                        setJam(var3, false);
                        var2.started = -1;
                        var2.token = 0;
                        var2.activeClip = -1;
                     }
                     break;
                  case 3:
                     if (var2.token == var1.token) {
                        var2.started = -1;
                        var2.token = 0;
                        var2.activeClip = -1;
                     }
               }
            }
         }
      }
   }

   /** The unjam request for {@code var1}'s gun (sent by the client: GunJamClientRev173). */
   public static GunJamRev173.Request request(int var0, ItemStack var1, int var2) {
      return new GunJamRev173.Request(var0, id(var1).hashCode(), var2);
   }

   static synchronized void serverTick(Player var0) {
      GunJamRev173.Session var1 = observe(var0);
      var1.age++;
      if (!var0.isAlive() || var1.started >= 0 && var1.age - var1.started > 3840) {
         var1.started = -1;
         var1.token = 0;
      }

      if (var1.age > var1.lease) {
         var1.supported = false;
      }
   }

   /** A player's shot: the gun may jam ({@link Jams#afterShot}). */
   static synchronized void afterShot(LivingEntity var0, ItemStack var1) {
      if (ready && var0 instanceof Player) {
         Jams.afterShot(var0, var1);
      }
   }

   /** Told on the client when its player pulls the trigger on a jammed gun: the dry click (JamsClient). */
   public static volatile java.util.function.@org.jspecify.annotations.Nullable Consumer<LivingEntity> DRY;

   public static void shoot(GunShootEvent var0) {
      if (jammed(var0.getGunItemStack())) {
         var0.setCanceled(true);
         java.util.function.Consumer<LivingEntity> dry = DRY;
         if (dry != null && var0.getLogicalSide().isClient()) {
            dry.accept(var0.getShooter());
         }
      }
   }

   public static void fire(GunFireEvent var0) {
      if (jammed(var0.getGunItemStack())) {
         var0.setCanceled(true);
      }
   }

   public static void reload(GunReloadEvent var0) {
      if (jammed(var0.getGunItemStack())) {
         var0.setCanceled(true);
      }
   }

   public record Request(int op, int gunHash, int token) implements CustomPacketPayload {
      public static final Type<Request> TYPE = new Type<>(Identifier.parse("taczoverhaul:unjam173"));
      public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
         ByteBufCodecs.INT, Request::op, ByteBufCodecs.INT, Request::gunHash, ByteBufCodecs.INT, Request::token, Request::new);

      @Override
      public Type<Request> type() {
         return TYPE;
      }
   }

   static final class Session {
      ItemStack stack;
      String id = "";
      int age;
      int lease;
      int started = -1;
      int token;
      boolean supported;
      int clip = -1;
      int activeClip = -1;
   }
}
