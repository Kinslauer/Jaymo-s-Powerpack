package com.wope.armorrebalance.combat;

import com.wope.armorrebalance.core.skill.Later;
import com.wope.armorrebalance.core.skill.Skills;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/** Where the game calls us. What it has no call for is in {@code core.mixin}. */
public final class CombatEvents {
   private CombatEvents() {
   }

   /** One has lost this much health, all told. */
   public static void lost(LivingEntity target, DamageSource source, float amount) {
      Fights.done(target, source, amount);
      Skills.hurts(target, source, amount);
   }

   public static void register() {
      ServerTickEvents.END_SERVER_TICK.register(server -> {
         for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Fights.tick(p);
            Skills.tick(p);
         }
      });
      ServerTickEvents.END_LEVEL_TICK.register(Later::tick);
      ServerLifecycleEvents.SERVER_STOPPED.register(server -> Later.stopped());
      ServerLivingEntityEvents.AFTER_DEATH.register(Skills::dies);
      ServerPlayerEvents.JOIN.register(Skills::dirty);
      ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> {
         Fights.again(old);
         Skills.keeps(old, now);
         Skills.dirty(now);
      });
      ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p, from, to) -> Skills.dirty(p));
   }
}
