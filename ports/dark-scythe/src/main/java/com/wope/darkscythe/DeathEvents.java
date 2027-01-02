package com.wope.darkscythe;

import com.wope.darkscythe.world.Giant;
import com.wope.darkscythe.world.Servants;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/** Where the game calls the scythe and the suit. What it has no call for is in {@code mixin}. */
public final class DeathEvents {
   private DeathEvents() {
   }

   /** What a hit is about to do, before armour. */
   public static float before(LivingEntity target, DamageSource source, float amount) {
      amount = Souls.strike(target, source, amount);
      Peace.struck(target, source);
      return amount;
   }

   /** What a hit does in the end, after armour. */
   public static float last(LivingEntity target, DamageSource source, float amount) {
      if (amount > 0.0F) {
         amount = Reaping.touch(target, source, amount);
         Souls.damage(target, source, amount);
      }
      return amount;
   }

   static void register() {
      ServerLivingEntityEvents.ALLOW_DAMAGE
         .register((target, source, amount) -> Shade.hurts(target, source) && Servants.struck(target, source, amount) && Peace.touches(target, source));
      ServerLivingEntityEvents.ALLOW_DEATH.register((target, source, amount) -> Souls.dies(target, source));
      ServerLivingEntityEvents.AFTER_DEATH.register(Souls::killed);
      AttackEntityCallback.EVENT
         .register((p, level, hand, target, hit) -> p instanceof ServerPlayer s && !Reaping.strikes(s, target) ? InteractionResult.FAIL : InteractionResult.PASS);
      UseEntityCallback.EVENT.register((p, level, hand, target, hit) -> {
         if (p.isSpectator()) {
            return InteractionResult.PASS;
         }
         if (hand == InteractionHand.MAIN_HAND && target instanceof Giant g) {
            return g.takes(p);
         }
         return Fear.trades(p, level, hand, target);
      });
      ServerTickEvents.END_SERVER_TICK.register(server -> {
         for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Souls.tick(p);
            Shade.tick(p);
            Peace.tick(p);
            Fear.tick(p);
         }
      });
      ServerPlayerEvents.LEAVE.register(p -> {
         Shade.leaves(p);
         Servants.leaves(p);
      });
      ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p, from, to) -> Shade.goes(p));
      ServerLifecycleEvents.SERVER_STOPPED.register(server -> Fear.stopped());
   }
}
