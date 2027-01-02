package com.wope.darkscythe;

import com.wope.armorrebalance.core.skill.Later;
import com.wope.darkscythe.core.SetArmor;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.phys.Vec3;

/** Villagers and Death: they run from the whole suit as they do from a raid, don't trade, and the bell tolls. */
public final class Fear {
   private static final int LASTS = 200;
   private static final int QUIET = 6000;
   private static final Map<Villager, Long> AFRAID = new WeakHashMap<>();
   private static final Map<GlobalPos, Long> TOLLED = new HashMap<>();

   private Fear() {
   }

   private static double sees(LivingEntity p) {
      return Deeds.tall(p) ? 30.0 : 16.0;
   }

   private static double feels(LivingEntity p) {
      return Deeds.tall(p) ? 11.0 : 5.0;
   }

   static boolean dreadful(LivingEntity e) {
      return e instanceof Player p && !p.isSpectator() && p.isAlive() && Rules.fear() && (SetArmor.full(p) || Lent.to(p, Lent.TERROR));
   }

   static InteractionResult trades(Player p, Level level, InteractionHand hand, Entity target) {
      if (!(target instanceof AbstractVillager v) || !dreadful(p)) {
         return InteractionResult.PASS;
      }

      ItemStack s = p.getItemInHand(hand);
      if (s.is(Items.NAME_TAG) || s.is(Items.LEAD) || s.getItem() instanceof SpawnEggItem) {
         return InteractionResult.PASS;
      }

      if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND) {
         refuses(v);
      }

      return InteractionResult.SUCCESS;
   }

   private static void refuses(AbstractVillager v) {
      v.setUnhappyCounter(40);
      v.playSound(SoundEvents.VILLAGER_NO, 1.0F, v.getVoicePitch() * 1.25F);
      v.level().broadcastEntityEvent(v, (byte)42);
   }

   public static void tick(ServerPlayer p) {
      if (p.tickCount % 5 == 0 && dreadful(p)) {
         ServerLevel l = p.level();
         for (Villager v : l.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(sees(p) + 2.0))) {
            fears(l, v, p);
         }

         if (p.tickCount % 40 == 0 && Rules.bell()) {
            bell(l, p);
         }
      }
   }

   private static void fears(ServerLevel l, Villager v, ServerPlayer p) {
      long now = l.getGameTime();
      long until = AFRAID.getOrDefault(v, 0L);
      boolean was = now < until && until - now <= LASTS;
      double far = p.distanceTo(v);
      if (!Shade.is(p) && far <= sees(p) && (!v.isSleeping() || far <= 3.0) && (far <= feels(p) || v.hasLineOfSight(p))) {
         AFRAID.put(v, now + LASTS);
         if (!was) {
            if (v.getTradingPlayer() != null) {
               v.setTradingPlayer(null);
            }

            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            refuses(v);
         }

         was = true;
      }

      if (was) {
         // what the game's own panic runs on; it calms down by itself once this runs out
         Brain<Villager> b = v.getBrain();
         b.setMemoryWithExpiry(MemoryModuleType.NEAREST_HOSTILE, p, 20L);
         b.setMemoryWithExpiry(MemoryModuleType.GOLEM_DETECTED_RECENTLY, true, 599L);
         b.setActiveActivityIfPossible(Activity.PANIC);
      }
   }

   private static void bell(ServerLevel l, ServerPlayer p) {
      l.getPoiManager().findClosest(t -> t.is(PoiTypes.MEETING), p.blockPosition(), 28, PoiManager.Occupancy.ANY).ifPresent(at -> {
         GlobalPos g = GlobalPos.of(l.dimension(), at.immutable());
         long now = l.getGameTime();
         Long last = TOLLED.put(g, now);
         if (last == null || now - last >= QUIET || now < last) {
            for (int i = 0; i < 3; i++) {
               Later.in(l, 1 + i * 32, () -> {
                  if (l.isLoaded(at) && l.getBlockState(at).getBlock() instanceof BellBlock b) {
                     b.attemptToRing(l, at, null);
                  }
               });
            }
         }
      });
   }

   static void stopped() {
      AFRAID.clear();
      TOLLED.clear();
   }
}
