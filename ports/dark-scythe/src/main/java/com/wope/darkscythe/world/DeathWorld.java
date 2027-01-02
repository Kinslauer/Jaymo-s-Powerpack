package com.wope.darkscythe.world;

import com.wope.armorrebalance.core.Wire;
import com.wope.armorrebalance.core.skill.Cast;
import com.wope.armorrebalance.world.Foe;
import com.wope.darkscythe.Deeds;
import com.wope.darkscythe.core.Core;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The dead one calls: the skeletons that rise, and the giant. */
public final class DeathWorld {
   public static final EntityType<Risen> RISEN = servant("risen", Risen::new, 0.6F, 1.85F, 3);
   public static final EntityType<Giant> GIANT = servant("giant", Giant::new, 2.2F, 8.6F, 1);

   private DeathWorld() {
   }

   /** Never saved: {@code Servant} sees to that, as the game lets nobody ride a kind that says so here. */
   private static <T extends Servant> EntityType<T> servant(String name, EntityType.EntityFactory<T> of, float wide, float high, int often) {
      ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Core.rl(name));
      return Registry.register(
         BuiltInRegistries.ENTITY_TYPE,
         key,
         EntityType.Builder.of(of, MobCategory.MISC)
            .sized(wide, high)
            .clientTrackingRange(10)
            .updateInterval(often)
            .noSummon()
            .noLootTable()
            .fireImmune()
            .build(key)
      );
   }

   public static void start() {
      FabricDefaultAttributeRegistry.register(RISEN, Foe.numbers(24.0, 5.0, 0.3, 6.0));
      FabricDefaultAttributeRegistry.register(GIANT, Giant.numbers());
      Deeds.calls = new Deeds.Calls() {
         @Override
         public void raises(Cast c, Vec3 at) {
            Risen.raise(c.player, at);
         }

         @Override
         public boolean giant(Cast c) {
            return Giant.call(c.player);
         }

         @Override
         public boolean hour(Cast c) {
            Giant g = Giant.hers(c.player);
            return g != null && g.hour(c);
         }

         @Override
         public boolean tall(LivingEntity p) {
            return p.getVehicle() instanceof Giant;
         }
      };
   }

   public static void talks(Wire wire) {
      wire.toServer(Strikes.TYPE, (m, b) -> {
      }, b -> new Strikes(), (m, p) -> strikes(p));
   }

   /** The one who rides the giant tells it to strike. */
   public static void strikes() {
      Wire.server(new Strikes());
   }

   public static void strikes(ServerPlayer p) {
      if (p.getVehicle() instanceof Giant g) {
         g.ordered(p);
      }
   }

   public static Giant giant(Player p) {
      return Giant.hers(p);
   }

   private record Strikes() implements CustomPacketPayload {
      private static final CustomPacketPayload.Type<Strikes> TYPE = Wire.type("giant_strikes");

      @Override
      public CustomPacketPayload.Type<Strikes> type() {
         return TYPE;
      }
   }
}
