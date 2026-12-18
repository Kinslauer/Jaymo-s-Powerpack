// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.nethermaw;

import java.util.ArrayDeque;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class LavaNav {
   private static final double DISC_OPEN_FRACTION = 0.97;
   public static final LavaNav.Obstacles NONE = (bx, bz) -> false;
   public static final int MASS_MAX_EXTENT = 10;
   private static final double ROUTE_SKIP = 3.0;
   private static final double MAX_ROCK_RUN = 12.0;

   private LavaNav() {
   }

   @Nullable
   static LevelChunk loadedChunk(Level world, int bx, int bz) {
      return world.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
   }

   private static boolean blocks(LevelChunk c, BlockPos p) {
      BlockState state = c.getBlockState(p);
      return !state.isAir() && state.getFluidState().isEmpty() ? !state.getCollisionShape(c, p).isEmpty() : false;
   }

   public static int lavaColumn(Level world, int bx, int ys, int bz) {
      LevelChunk c = loadedChunk(world, bx, bz);
      if (c == null) {
         return -1;
      } else if (!c.getFluidState(bx, ys, bz).is(FluidTags.LAVA)) {
         return 0;
      } else {
         return blocks(c, new BlockPos(bx, ys + 1, bz)) ? 0 : 1;
      }
   }

   public static int massSize(Level world, int bx, int ys, int bz, int cap, Set<Long> seen) {
      if (lavaColumn(world, bx, ys, bz) == 1) {
         return 0;
      } else {
         ArrayDeque<Long> queue = new ArrayDeque<>();
         long start = key(bx, bz);
         queue.add(start);
         seen.add(start);
         int count = 0;
         int minX = bx;
         int maxX = bx;
         int minZ = bz;
         int maxZ = bz;

         while (!queue.isEmpty()) {
            long k = queue.poll();
            int x = keyX(k);
            int z = keyZ(k);
            if (++count > cap) {
               return cap + 1;
            }

            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
            if (maxX - minX + 1 > 10 || maxZ - minZ + 1 > 10) {
               return cap + 1;
            }

            grow(world, ys, x + 1, z, seen, queue);
            grow(world, ys, x - 1, z, seen, queue);
            grow(world, ys, x, z + 1, seen, queue);
            grow(world, ys, x, z - 1, seen, queue);
         }

         return count;
      }
   }

   private static void grow(Level world, int ys, int x, int z, Set<Long> seen, ArrayDeque<Long> queue) {
      long k = key(x, z);
      if (!seen.contains(k)) {
         if (lavaColumn(world, x, ys, z) != 1) {
            seen.add(k);
            queue.add(k);
         }
      }
   }

   static long key(int bx, int bz) {
      return (long)bx << 32 ^ bz & 4294967295L;
   }

   static int keyX(long k) {
      return (int)(k >> 32);
   }

   static int keyZ(long k) {
      return (int)k;
   }

   static boolean solidAt(Level world, int bx, int by, int bz) {
      LevelChunk c = loadedChunk(world, bx, bz);
      return c == null ? false : blocks(c, new BlockPos(bx, by, bz));
   }

   static boolean deepEnough(Level world, int bx, int ys, int bz, int depth) {
      LevelChunk c = loadedChunk(world, bx, bz);
      if (c == null) {
         return false;
      } else {
         MutableBlockPos m = new MutableBlockPos();

         for (int y = ys; y > ys - depth; y--) {
            if (y < world.getMinY()) {
               return false;
            }

            m.set(bx, y, bz);
            if (!c.getFluidState(m).is(FluidTags.LAVA)) {
               return false;
            }
         }

         return true;
      }
   }

   static boolean headroom(Level world, int bx, int ys, int bz, int blocks) {
      LevelChunk c = loadedChunk(world, bx, bz);
      if (c == null) {
         return false;
      } else {
         MutableBlockPos m = new MutableBlockPos();
         int top = Math.min(world.getMaxY() + 1 - 1, ys + blocks);

         for (int y = ys + 1; y <= top; y++) {
            m.set(bx, y, bz);
            if (blocks(c, m)) {
               return false;
            }
         }

         return true;
      }
   }

   static boolean openPoint(Level world, double x, int ys, double z, int radius, int depth, int headroomBlocks) {
      int cx = Mth.floor(x);
      int cz = Mth.floor(z);
      int r2 = radius * radius;
      int total = 0;

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            if (dx * dx + dz * dz <= r2) {
               total++;
            }
         }
      }

      if (total == 0) {
         return false;
      } else {
         double allowedMisses = total * 0.030000000000000027;
         int misses = 0;

         for (int dx = -radius; dx <= radius; dx++) {
            for (int dzx = -radius; dzx <= radius; dzx++) {
               if (dx * dx + dzx * dzx <= r2) {
                  int col = lavaColumn(world, cx + dx, ys, cz + dzx);
                  if (col < 0) {
                     return false;
                  }

                  if (col != 1) {
                     if (++misses > allowedMisses) {
                        return false;
                     }
                  }
               }
            }
         }

         int h = Math.max(1, radius / 2);
         int[][] pts = new int[][]{{0, 0}, {h, 0}, {-h, 0}, {0, h}, {0, -h}};

         for (int[] p : pts) {
            if (!deepEnough(world, cx + p[0], ys, cz + p[1], depth)) {
               return false;
            }

            if (!headroom(world, cx + p[0], ys, cz + p[1], headroomBlocks)) {
               return false;
            }
         }

         return true;
      }
   }

   static boolean headroomDisc(Level world, double x, int ys, double z, int radius, int headroomBlocks) {
      int cx = Mth.floor(x);
      int cz = Mth.floor(z);
      int r2 = radius * radius;

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            if (dx * dx + dz * dz <= r2 && !headroom(world, cx + dx, ys, cz + dz, headroomBlocks)) {
               return false;
            }
         }
      }

      return true;
   }

   static boolean freeOfRocks(Level world, double x0, double z0, double x1, double z1, int ys, int halfWidth, LavaNav.Obstacles obstacles) {
      double dx = x1 - x0;
      double dz = z1 - z0;
      double len = Math.sqrt(dx * dx + dz * dz);
      if (len < 1.0E-6) {
         return true;
      } else {
         double fx = dx / len;
         double fz = dz / len;
         double px = -fz;
         double pz = fx;

         for (double t = 0.0; t <= len + 0.5; t++) {
            double tt = Math.min(t, len);

            for (int o = -halfWidth; o <= halfWidth; o++) {
               int bx = Mth.floor(x0 + fx * tt + px * o);
               int bz = Mth.floor(z0 + fz * tt + pz * o);
               if (lavaColumn(world, bx, ys, bz) == 0 && obstacles.small(bx, bz)) {
                  return false;
               }
            }
         }

         return true;
      }
   }

   static boolean rockFreeDisc(Level world, double x, int ys, double z, int radius, LavaNav.Obstacles obstacles) {
      int cx = Mth.floor(x);
      int cz = Mth.floor(z);
      int r2 = radius * radius;

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            if (dx * dx + dz * dz <= r2) {
               int bx = cx + dx;
               int bz = cz + dz;
               if (lavaColumn(world, bx, ys, bz) == 0 && obstacles.small(bx, bz)) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   public static boolean routeClear(Level world, double x0, double z0, double x1, double z1, int ys, int halfWidth, int depth, int headroomBlocks) {
      return explainRoute(world, x0, z0, x1, z1, ys, halfWidth, depth, headroomBlocks, NONE) == null;
   }

   public static boolean routeClear(
      Level world, double x0, double z0, double x1, double z1, int ys, int halfWidth, int depth, int headroomBlocks, LavaNav.Obstacles obstacles
   ) {
      return explainRoute(world, x0, z0, x1, z1, ys, halfWidth, depth, headroomBlocks, obstacles) == null;
   }

   @Nullable
   public static String explainRoute(Level world, double x0, double z0, double x1, double z1, int ys, int halfWidth, int depth, int headroomBlocks) {
      return explainRoute(world, x0, z0, x1, z1, ys, halfWidth, depth, headroomBlocks, NONE);
   }

   @Nullable
   public static String explainRoute(
      Level world, double x0, double z0, double x1, double z1, int ys, int halfWidth, int depth, int headroomBlocks, LavaNav.Obstacles obstacles
   ) {
      double dx = x1 - x0;
      double dz = z1 - z0;
      double len = Math.sqrt(dx * dx + dz * dz);
      if (len < 1.0E-6) {
         return openColumnStrip(world, x0, z0, 1.0, 0.0, ys, halfWidth, depth, headroomBlocks, obstacles);
      } else {
         double fx = dx / len;
         double fz = dz / len;
         double px = -fz;
         double pz = fx;
         double start = Math.min(3.0, len);

         for (double t = start; t <= len + 0.5; t++) {
            double tt = Math.min(t, len);
            double sx = x0 + fx * tt;
            double sz = z0 + fz * tt;
            String problem = openColumnStrip(world, sx, sz, px, pz, ys, halfWidth, depth, headroomBlocks, obstacles);
            if (problem != null) {
               return String.format("%.0f blocks along: %s", tt, problem);
            }
         }

         return null;
      }
   }

   @Nullable
   private static String openColumnStrip(
      Level world, double sx, double sz, double px, double pz, int ys, int halfWidth, int depth, int headroomBlocks, LavaNav.Obstacles obstacles
   ) {
      int columns = Math.max(3, (int)Math.ceil(halfWidth / 2.5) * 2 + 1);
      int stray = 0;
      boolean centreStray = false;

      for (int i = 0; i < columns; i++) {
         double o = -halfWidth + 2.0 * halfWidth * i / (columns - 1);
         int bx = Mth.floor(sx + px * o);
         int bz = Mth.floor(sz + pz * o);
         int col = lavaColumn(world, bx, ys, bz);
         if (col != 1) {
            if (col != 0 || !obstacles.small(bx, bz)) {
               return (col < 0 ? "unloaded" : "not open lava") + " at " + bx + "," + bz + " (lane offset " + o + ")";
            }

            if (++stray > 4) {
               return "too many rocks at " + bx + "," + bz;
            }

            if (Math.abs(o) < 4.0) {
               centreStray = true;
            }
         }
      }

      double[] spine = new double[]{-3.0, 0.0, 3.0};

      for (double o : spine) {
         int bx = Mth.floor(sx + px * o);
         int bz = Mth.floor(sz + pz * o);
         if (!headroom(world, bx, ys, bz, headroomBlocks) && (lavaColumn(world, bx, ys, bz) != 0 || !obstacles.small(bx, bz))) {
            return "no headroom over " + bx + "," + bz;
         }
      }

      int cx = Mth.floor(sx);
      int cz = Mth.floor(sz);
      return !centreStray && !deepEnough(world, cx, ys, cz, depth) ? "too shallow at " + cx + "," + cz : null;
   }

   @Nullable
   static Vec3 findNearestOpen(Level world, double x, int ys, double z, int radius, int depth, int headroomBlocks, double maxRange, RandomSource random) {
      for (int r = radius; r >= 4; r = r * 2 / 3) {
         Vec3 found = findNearestOpen(world, x, ys, z, r, depth, headroomBlocks, maxRange, random, 24);
         if (found != null) {
            return found;
         }

         if (r < 6) {
            break;
         }
      }

      return null;
   }

   @Nullable
   private static Vec3 findNearestOpen(
      Level world, double x, int ys, double z, int radius, int depth, int headroomBlocks, double maxRange, RandomSource random, int rays
   ) {
      double phase = random.nextDouble();
      Vec3 best = null;
      double bestDist = Double.MAX_VALUE;

      for (int i = 0; i < rays; i++) {
         double a = (i + phase) * ((Math.PI * 2) / rays);
         double dxr = Math.cos(a);
         double dzr = Math.sin(a);
         double rockRun = 0.0;

         for (double t = 4.0; t <= maxRange && t < bestDist; t += 2.0) {
            double px = x + dxr * t;
            double pz = z + dzr * t;
            if (lavaColumn(world, Mth.floor(px), ys, Mth.floor(pz)) != 1) {
               rockRun += 2.0;
               if (rockRun > 12.0) {
                  break;
               }
            } else {
               rockRun = 0.0;
               if (t >= 8.0 && openPoint(world, px, ys, pz, radius, depth, headroomBlocks)) {
                  best = new Vec3(px, ys, pz);
                  bestDist = t;
                  break;
               }
            }
         }
      }

      return best;
   }

   public interface Obstacles {
      boolean small(int var1, int var2);
   }
}
