package com.wope.armorrebalance.core.skill;

import com.wope.armorrebalance.core.Core;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class Kit {
   public static final SimpleParticleType GLINT = Registry.register(BuiltInRegistries.PARTICLE_TYPE, Core.rl("glint"), FabricParticleTypes.simple());
   private static final ResourceKey<EntityType<?>> SHOT_KEY = ResourceKey.create(Registries.ENTITY_TYPE, Core.rl("shot"));
   public static final EntityType<Shot> SHOT = Registry.register(
      BuiltInRegistries.ENTITY_TYPE,
      SHOT_KEY,
      EntityType.Builder.<Shot>of(Shot::new, MobCategory.MISC)
         .sized(0.4F, 0.4F)
         .clientTrackingRange(8)
         .updateInterval(20)
         .noSave()
         .noSummon()
         .fireImmune()
         .build(SHOT_KEY)
   );

   private Kit() {
   }

   public static void register() {
   }
}
