package vn.taczdof;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

final class BreathAudioRev39 {
   private static SoundInstance current;
   private static boolean warned;

   static void stop(Minecraft var0) {
      SoundInstance var1 = current;
      current = null;
      if (var1 != null && var0 != null) {
         try {
            var0.getSoundManager().stop(var1);
         } catch (RuntimeException | LinkageError var3) {
            warn(var3);
         }
      }
   }

   private static void play(Minecraft var0, String var1) {
      stop(var0);

      try {
         SoundEvent var2 = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("taczoverhaul", var1));
         SimpleSoundInstance var3 = SimpleSoundInstance.forUI(var2, 1.0F, 1.0F);
         var0.getSoundManager().play(var3);
         current = var3;
      } catch (RuntimeException | LinkageError var4) {
         warn(var4);
      }
   }

   static void update(Minecraft var0, boolean var1, boolean var2, boolean var3, int var4) {
      if (!var1) {
         stop(var0);
      } else if (!var2 && var3) {
         play(var0, "breath_inhale");
      } else {
         if (var2 && !var3) {
            if (var4 >= 140) {
               play(var0, "breath_exhale");
            } else {
               stop(var0);
            }
         }
      }
   }

   private static void warn(Throwable var0) {
      if (!warned) {
         warned = true;
         System.err.println("[TaCZ Overhaul][BREATH_AUDIO] " + var0);
      }
   }
}
