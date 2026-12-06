package vn.persistentballistics;

import com.tacz.guns.api.event.server.AmmoHitBlockEvent;
import com.tacz.guns.entity.EntityKineticBullet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.level.ChunkPos;
import net.fabricmc.loader.api.FabricLoader;
import taczoverhaul.PersistentToggle;

public final class PersistentBallisticsMod {
   public static final String MODID = "persistent_ballistics";
   private static final Map<ServerLevel, Map<Long, PersistentBallisticsMod.PendingBreak>> PENDING = new WeakHashMap<>();

   private static PersistentBallisticsMod instance;

   public PersistentBallisticsMod() {
      instance = this;
      BallisticConfig.INSTANCE.load(FabricLoader.getInstance().getConfigDir());
      BlockDamageTiers.load(FabricLoader.getInstance().getConfigDir());
      AmmoHitBlockEvent.CALLBACK.register(this::onBulletBlock);
      ServerTickEvents.END_LEVEL_TICK.register(this::onLevelTick);
      PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
         if (level instanceof ServerLevel var2) {
            this.clear(var2, pos);
         }
      });
      ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> this.onPlayerJoin(handler.player));
      System.out.println("[PersistentBallistics] Loaded: standalone TaCZ Overhaul block HP and impact effects");
      MaterialPass.init();
   }

   public void onBulletBlock(AmmoHitBlockEvent var1) {
      ImpactFeedback.onHit(var1);
      if (PersistentToggle.enabled()) {
         if (!ShotgunBreaching.onPelletHit(var1)) {
            if (!ExplosiveAmmoBypass.shouldBypass(var1.getAmmo())) {
               if (var1.getLevel() instanceof ServerLevel var2) {
                  BlockPos var18 = var1.getHitResult().getBlockPos();
                  BlockState var4 = var2.getBlockState(var18);
                  if (!var4.isAir()) {
                     EntityKineticBullet var5 = var1.getAmmo();
                     if (var5 != null) {
                        float var6 = var4.getDestroySpeed(var2, var18);
                        if (!BallisticConfig.INSTANCE.protectUnbreakable || !(var6 < 0.0F)) {
                           Map var7 = PENDING.get(var2);
                           if (var7 == null || !var7.containsKey(var18.asLong())) {
                              int var8 = this.blockHP(var2, var18, var4, var6);
                              if (var8 > 0) {
                                 String var9 = String.valueOf(var5.getAmmoId());
                                 String var10 = String.valueOf(var5.getGunId());
                                 Vec3 var11 = var1.getHitResult().getLocation();
                                 float var12 = var5.getDamage(var11);
                                 if (Float.isFinite(var12) && !(var12 <= 0.0F)) {
                                    AmmoClassifier.Group var13 = AmmoClassifier.resolve(var9, var10, var12);
                                    BlockMaterial var14 = BlockMaterial.classify(
                                       BuiltInRegistries.BLOCK.getKey(var4.getBlock()).toString(),
                                       var4.is(BlockTags.PLANKS)
                                          | var4.is(BlockTags.WOODEN_DOORS)
                                          | var4.is(BlockTags.WOODEN_TRAPDOORS)
                                          | var4.is(BlockTags.WOODEN_STAIRS)
                                          | var4.is(BlockTags.WOODEN_SLABS)
                                          | var4.is(BlockTags.WOODEN_FENCES)
                                          | var4.is(BlockTags.WOODEN_BUTTONS)
                                          | var4.is(BlockTags.WOODEN_PRESSURE_PLATES),
                                       var4.is(BlockTags.LOGS)
                                    );
                                    int var15 = BlockDamageTiers.hitDamage(var12, BallisticConfig.INSTANCE.damageScale, var13, var14, var8, var5.getGunId());
                                    if (var15 > 0) {
                                       BlockHpData var16 = BlockHpData.get(var2);
                                       BlockHpData.Wound var17 = var16.damage(var18, FenceDamageRev186.key(var4), var8, var15);
                                       MaterialPass.recordHit(var5, var18, var17, var13, var14);
                                       if (var17.hp <= 0) {
                                          CrackVisuals.update(var2, marker(var18), var18, -1);
                                          PENDING.computeIfAbsent(var2, var0 -> new LinkedHashMap<>())
                                             .put(
                                                var18.asLong(),
                                                new PersistentBallisticsMod.PendingBreak(var18, FenceDamageRev186.key(var4), var5.getOwner())
                                             );
                                       } else if (BallisticConfig.INSTANCE.showCracks) {
                                          CrackVisuals.update(var2, marker(var18), var18, crackStage(var17));
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private int blockHP(ServerLevel var1, BlockPos var2, BlockState var3, float var4) {
      BallisticConfig var5 = BallisticConfig.INSTANCE;
      String var6 = BuiltInRegistries.BLOCK.getKey(var3.getBlock()).toString();
      String var7 = var6.substring(var6.indexOf(58) + 1);
      if (var5.blockHPOverrides.containsKey(var6)) {
         return var5.blockHPOverrides.get(var6);
      } else if (!var7.contains("bedrock")
         && !var7.contains("end_portal")
         && !var7.contains("end_gateway")
         && !var7.contains("barrier")
         && !var7.contains("command_block")
         && !var7.contains("structure_block")) {
         BlockMaterial var8 = BlockMaterial.classify(
            var6,
            var3.is(BlockTags.PLANKS)
               | var3.is(BlockTags.WOODEN_DOORS)
               | var3.is(BlockTags.WOODEN_TRAPDOORS)
               | var3.is(BlockTags.WOODEN_STAIRS)
               | var3.is(BlockTags.WOODEN_SLABS)
               | var3.is(BlockTags.WOODEN_FENCES)
               | var3.is(BlockTags.WOODEN_BUTTONS)
               | var3.is(BlockTags.WOODEN_PRESSURE_PLATES),
            var3.is(BlockTags.LOGS)
         );
         return GameVisual154.hp(var5.hp(var8, var4), var6, var3.is(BlockTags.WOODEN_DOORS) | var3.is(BlockTags.WOODEN_TRAPDOORS));
      } else {
         return 0;
      }
   }

   private static int marker(BlockPos var0) {
      long var1 = var0.asLong();
      int var3 = (int)(var1 ^ var1 >>> 32);
      return var3 == Integer.MIN_VALUE ? -2147483647 : -1 - Math.abs(var3);
   }

   private static int crackStage(BlockHpData.Wound var0) {
      return Math.min(9, Math.max(0, (int)Math.floor(10.0 * (1.0 - (double)var0.hp / var0.maxHp))));
   }

   public void onLevelTick(ServerLevel var2) {
      {
         Map<Long, PersistentBallisticsMod.PendingBreak> var7 = PENDING.remove(var2);
         if (var7 != null && !var7.isEmpty()) {
            for (PersistentBallisticsMod.PendingBreak var5 : var7.values()) {
               BlockPos var6 = var5.pos();
               if (FenceDamageRev186.key(var2.getBlockState(var6)).equals(var5.state())) {
                  var2.destroyBlock(var6, BallisticConfig.INSTANCE.blockDrops, var5.owner());
               }
            }
         }
      }
   }

   private void clear(ServerLevel var1, BlockPos var2) {
      Map var3 = PENDING.get(var1);
      if (var3 != null) {
         var3.remove(var2.asLong());
      }

      if (BlockHpData.get(var1).clear(var2)) {
         CrackVisuals.update(var1, marker(var2), var2, -1);
      }
   }

   /** A block was placed at {@code pos} (BlockPlacedMixin): its bullet damage is forgotten. */
   public static void placed(ServerLevel level, BlockPos pos) {
      if (instance != null) {
         instance.clear(level, pos);
      }
   }

   /** A chunk's data just went to a player (ChunkSentMixin): replay the cracks in it. */
   public static void chunkSent(ServerPlayer player, ServerLevel level, ChunkPos pos) {
      if (instance != null) {
         instance.resendNear(level, player, pos.x(), pos.z(), 0);
      }
   }

   public void onPlayerJoin(ServerPlayer var2) {
      if (var2.level() instanceof ServerLevel var3) {
         this.resendNear(var3, var2, var2.blockPosition().getX() >> 4, var2.blockPosition().getZ() >> 4, 8);
      }
   }

   private void resendNear(ServerLevel var1, ServerPlayer var2, int var3, int var4, int var5) {
      if (BallisticConfig.INSTANCE.showCracks) {
         BlockHpData var6 = BlockHpData.get(var1);
         int var7 = 0;

         for (int var8 = var3 - var5; var8 <= var3 + var5; var8++) {
            for (int var9 = var4 - var5; var9 <= var4 + var5; var9++) {
               for (Entry var11 : var6.inChunk(var8, var9)) {
                  BlockPos var12 = BlockPos.of((Long)var11.getKey());
                  BlockHpData.Wound var13 = (BlockHpData.Wound)var11.getValue();
                  if (FenceDamageRev186.key(var1.getBlockState(var12)).equals(var13.state)) {
                     CrackVisuals.replay(var1, marker(var12), var12, crackStage(var13));
                     if (++var7 >= 512) {
                        return;
                     }
                  }
               }
            }
         }
      }
   }

   private record PendingBreak(BlockPos pos, String state, Entity owner) {
   }
}
