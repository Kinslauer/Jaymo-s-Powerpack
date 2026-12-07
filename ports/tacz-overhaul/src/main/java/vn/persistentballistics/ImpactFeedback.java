package vn.persistentballistics;

import com.tacz.guns.api.event.server.AmmoHitBlockEvent;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import taczoverhaul.PersistentToggle;

public final class ImpactFeedback {
   private static final Map<ServerLevel, ImpactFeedback.Budget> budgets = new WeakHashMap<>();
   private static boolean failed;

   public static void onHit(AmmoHitBlockEvent var0) {
      if (!failed) {
         try {
            if (!PersistentToggle.enabled()
               || !ImpactSettings.SOUND && !ImpactSettings.PARTICLES
               || !(var0.getLevel() instanceof ServerLevel var1 && var0.getAmmo() != null && !ExplosiveAmmoBypass.shouldBypass(var0.getAmmo()))) {
               return;
            }

            BlockPos var12 = var0.getHitResult().getBlockPos();
            BlockState var3 = var0.getState();
            if (var3 == null || var3.isAir() || var3.getDestroySpeed(var1, var12) < 0.0F) {
               return;
            }

            ImpactFeedback.Budget var4 = budgets.computeIfAbsent(var1, var0x -> new ImpactFeedback.Budget());
            long var5 = var1.getGameTime();
            if (var4.tick != var5) {
               var4.tick = var5;
               var4.count = 0;
               var4.cells.clear();
            }

            if (var4.count >= 16 || !var4.cells.add(var12.asLong())) {
               return;
            }

            var4.count++;
            BlockMaterial var7 = MaterialPass.classify(var3);
            Vec3 var8 = var0.getHitResult().getLocation();
            float var9 = 0.9F + (float)Math.random() * 0.2F;
            if (ImpactSettings.SOUND) {
               SoundType var10 = var3.getSoundType();
               playImpact154(
                  var1,
                  null,
                  var12,
                  SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("taczoverhaul", GameVisual154.sound(var7.name()))),
                  SoundSource.BLOCKS,
                  Math.min(0.75F, var10.getVolume() * 0.5F),
                  var10.getPitch() * var9
               );
            }

            if (ImpactSettings.PARTICLES) {
               var1.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, var3), var8.x, var8.y, var8.z, 4, 0.025, 0.025, 0.025, 0.12);

               float[] var13 = switch (var7) {
                  case METAL, METAL_THIN -> new float[]{1.0F, 0.73F, 0.3F};
                  case WOOD_THIN, WOOD_SOLID -> new float[]{0.52F, 0.34F, 0.19F};
                  case SOIL, SOFT -> new float[]{0.48F, 0.4F, 0.3F};
                  case FOLIAGE -> new float[]{0.42F, 0.52F, 0.23F};
                  case FRAGILE -> new float[]{0.72F, 0.83F, 0.88F};
                  default -> new float[]{0.57F, 0.55F, 0.51F};
               };
               var1.sendParticles(
                  new DustParticleOptions((int)(var13[0] * 255.0F) << 16 | (int)(var13[1] * 255.0F) << 8 | (int)(var13[2] * 255.0F), 0.65F),
                  var8.x,
                  var8.y,
                  var8.z,
                  3,
                  0.045,
                  0.045,
                  0.045,
                  0.02
               );
            }
         } catch (RuntimeException | LinkageError var11) {
            failed = true;
            System.err.println("[PersistentBallistics] Impact FX disabled after compatibility error: " + var11);
         }
      }
   }

   private static void playImpact154(ServerLevel var0, Player var1, BlockPos var2, SoundEvent var3, SoundSource var4, float var5, float var6) {
      var0.playSeededSound(
         var1,
         var2.getX() + 0.5,
         var2.getY() + 0.5,
         var2.getZ() + 0.5,
         Holder.direct(var3),
         var4,
         var5,
         var6,
         ThreadLocalRandom.current().nextLong()
      );
   }

   private static final class Budget {
      long tick = Long.MIN_VALUE;
      int count;
      Set<Long> cells = new HashSet<>();
   }
}
