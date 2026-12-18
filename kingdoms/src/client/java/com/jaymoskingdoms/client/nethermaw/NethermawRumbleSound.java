// Ported from The Nethermaw by Silas Morrow (MIT; see licenses/nethermaw-MIT.txt).
package com.jaymoskingdoms.client.nethermaw;

import com.jaymoskingdoms.nethermaw.NethermawEntity;
import com.jaymoskingdoms.nethermaw.Nethermaws;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** The low rumble of a Nethermaw within {@link #FAR} blocks: louder near, loudest while it warns, muffled under the lava. */
public final class NethermawRumbleSound extends AbstractTickableSoundInstance {
   public static final double FAR = 36.0;
   public static final double NEAR = 9.0;
   private static final float BASE_VOLUME = 0.85F;
   private static final Map<Integer, NethermawRumbleSound> ACTIVE = new HashMap<>();
   private final NethermawEntity maw;
   private float level;
   private int silentTicks;

   private NethermawRumbleSound(NethermawEntity maw) {
      super(Nethermaws.RUMBLE, SoundSource.HOSTILE, maw.getRandom());
      this.maw = maw;
      this.looping = true;
      this.delay = 0;
      this.volume = 0.0F;
      this.pitch = 0.94F + maw.getRandom().nextFloat() * 0.12F;
      this.x = maw.getX();
      this.y = maw.getY();
      this.z = maw.getZ();
   }

   public static void tick(Minecraft client) {
      if (client.level != null && client.player != null) {
         ACTIVE.values().removeIf(AbstractTickableSoundInstance::isStopped);
         if (client.level.getGameTime() % 10L == 0L) {
            NethermawEntity.lowEnd = com.jaymoskingdoms.client.disasters.CloudDecks.lowEnd();
            Player player = client.player;

            for (Entity e : client.level.entitiesForRendering()) {
               if (e instanceof NethermawEntity m && !m.isRemoved() && !ACTIVE.containsKey(m.getId()) && !(m.distanceToSqr(player) > 1296.0)) {
                  NethermawRumbleSound s = new NethermawRumbleSound(m);
                  ACTIVE.put(m.getId(), s);
                  client.getSoundManager().play(s);
               }
            }
         }
      } else {
         ACTIVE.clear();
      }
   }

   public void tick() {
      Minecraft client = Minecraft.getInstance();
      if (!this.maw.isRemoved() && client.player != null && client.level == this.maw.level()) {
         this.x = this.maw.getX();
         this.y = this.maw.getY();
         this.z = this.maw.getZ();
         double dist = Math.sqrt(this.maw.distanceToSqr(client.player));
         float target = (float)Mth.clamp(1.0 - (dist - 9.0) / 27.0, 0.0, 1.0);
         byte state = this.maw.getBehaviorState();
         if (state == 3) {
            target *= 1.35F;
         } else if (this.maw.isSubmergedState()) {
            target *= 0.25F;
         }

         this.level = this.level + (target - this.level) * 0.06F;
         this.volume = Math.min(1.2F, this.level * 0.85F);
         if (target <= 0.001F) {
            if (++this.silentTicks > 100) {
               this.stop();
            }
         } else {
            this.silentTicks = 0;
         }
      } else {
         this.stop();
      }
   }
}
