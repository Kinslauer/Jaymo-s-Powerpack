// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import com.jaymoskingdoms.Stacked;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

public final class NethermawSpawner {
   private static final int INTERVAL_TICKS = 160;
   private static final double MAX_HEIGHT_ABOVE_SURFACE = 40.0;
   private static final double MAX_DEPTH_BELOW_SURFACE = 12.0;
   private static final long ARRIVAL_DELAY = 100L;
   private static final Map<UUID, Long> NEXT_ALLOWED = new HashMap<>();

   private NethermawSpawner() {
   }

   public static void reset() {
      NEXT_ALLOWED.clear();
   }

   public static void tick(ServerLevel world) {
      if (world.dimensionType().hasCeiling() || Stacked.joined(world.getServer(), Level.NETHER)) {
         if ((world.getGameTime() + (world.dimension().identifier().hashCode() & 0xFF)) % 160L == 0L) {
            if (world.getGameRules().get(GameRules.SPAWN_MOBS)) {
               if (!world.players().isEmpty()) {
                  NethermawConfig cfg = NethermawConfig.get();
                  List<NethermawEntity> existing = new ArrayList<>();

                  for (Entity e : world.getAllEntities()) {
                     if (e instanceof NethermawEntity m && !m.isRemoved()) {
                        existing.add(m);
                     }
                  }

                  if (existing.size() < cfg.maxPerWorld) {
                     long now = world.getGameTime();
                     if (now % 6000L == 0L && NEXT_ALLOWED.size() > 64) {
                        NEXT_ALLOWED.values().removeIf(t -> t < now);
                     }

                     RandomSource random = world.getRandom();

                     for (ServerPlayer player : world.players()) {
                        if (!player.isSpectator() && Stacked.in(player, Level.NETHER)) {
                           Long allowed = NEXT_ALLOWED.get(player.getUUID());
                           if (allowed == null) {
                              NEXT_ALLOWED.put(player.getUUID(), now + 100L);
                           } else if (now >= allowed && !hasMawNear(existing, player, cfg.spawnExclusionRadius)) {
                              NethermawEntity spawned = trySpawnNear(world, player, random, cfg, existing);
                              if (spawned != null) {
                                 existing.add(spawned);
                                 NEXT_ALLOWED.put(player.getUUID(), now + NethermawConfig.ticks(cfg.spawnCooldownSeconds));
                                 if (existing.size() >= cfg.maxPerWorld) {
                                    return;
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

   /** One brought up for an Emberborn's call where none swims near (same rules as surfacing on its own); null if no spot. */
   @Nullable
   static NethermawEntity summonFor(ServerLevel world, ServerPlayer player) {
      List<NethermawEntity> existing = new ArrayList<>();
      for (Entity e : world.getAllEntities()) {
         if (e instanceof NethermawEntity m && !m.isRemoved()) {
            existing.add(m);
         }
      }

      return existing.size() >= NethermawConfig.get().maxPerWorld ? null : trySpawnNear(world, player, world.getRandom(), NethermawConfig.get(), existing);
   }

   private static boolean hasMawNear(List<NethermawEntity> maws, ServerPlayer player, double exclusion) {
      double limit = exclusion * exclusion;

      for (NethermawEntity m : maws) {
         double dx = m.getX() - player.getX();
         double dz = m.getZ() - player.getZ();
         if (dx * dx + dz * dz <= limit) {
            return true;
         }
      }

      return false;
   }

   private static NethermawEntity trySpawnNear(ServerLevel world, ServerPlayer player, RandomSource random, NethermawConfig cfg, List<NethermawEntity> existing) {
      double maxDist = Math.min(cfg.spawnMaxDistance, NethermawEntity.despawnDistance(world) - 8.0);
      double minDist = Math.min(cfg.spawnMinDistance, maxDist * 0.5);
      MutableBlockPos probe = new MutableBlockPos();

      for (int attempt = 0; attempt < 8; attempt++) {
         double angle = random.nextDouble() * Math.PI * 2.0;
         double dist = minDist + random.nextDouble() * (maxDist - minDist);
         int x = Mth.floor(player.getX() + Math.cos(angle) * dist);
         int z = Mth.floor(player.getZ() + Math.sin(angle) * dist);
         if (loadedChunk(world, x, z) != null && !anyMawWithin(existing, x + 0.5, z + 0.5, cfg.spawnExclusionRadius)) {
            probe.set(x, player.getBlockY(), z);
            if (world.isPositionEntityTicking(probe)) {
               int top = Math.min(world.getMaxY() + 1 - 2, player.getBlockY() + 48);
               int surface = findLavaSurfaceBlock(world, x, z, top);
               if (surface >= 0
                  && !(player.getY() - surface > 40.0)
                  && !(surface - player.getY() > 12.0)
                  && LavaNav.openPoint(world, x + 0.5, surface, z + 0.5, cfg.spawnOpenRadius, cfg.spawnMinDepth, NethermawEntity.headroomBlocks())) {
                  NethermawEntity maw = Nethermaws.NETHERMAW.create(world, EntitySpawnReason.EVENT);
                  if (maw == null) {
                     return null;
                  }

                  maw.snapTo(x + 0.5, surface + 0.8888888888888888, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
                  maw.finalizeSpawn(world, world.getCurrentDifficultyAt(maw.blockPosition()), EntitySpawnReason.EVENT, null);
                  if (world.addFreshEntity(maw)) {
                     Nethermaws.LOGGER.debug("Nethermaw surfaced at {}, {}, {}", new Object[]{x, surface, z});
                     return maw;
                  }
               }
            }
         }
      }

      return null;
   }

   private static boolean anyMawWithin(List<NethermawEntity> maws, double x, double z, double radius) {
      double limit = radius * radius;

      for (NethermawEntity m : maws) {
         double dx = m.getX() - x;
         double dz = m.getZ() - z;
         if (dx * dx + dz * dz <= limit) {
            return true;
         }
      }

      return false;
   }

   static LevelChunk loadedChunk(ServerLevel world, int bx, int bz) {
      return world.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
   }

   static int findLavaSurfaceBlock(ServerLevel world, int x, int z, int fromY) {
      LevelChunk chunk = loadedChunk(world, x, z);
      if (chunk == null) {
         return -1;
      } else {
         MutableBlockPos m = new MutableBlockPos();
         boolean airAbove = false;

         for (int y = fromY; y > world.getMinY() + 2; y--) {
            m.set(x, y, z);
            BlockState state = chunk.getBlockState(m);
            if (state.getFluidState().is(FluidTags.LAVA)) {
               if (airAbove) {
                  return y;
               }

               return -1;
            }

            airAbove = state.isAir();
         }

         return -1;
      }
   }
}
