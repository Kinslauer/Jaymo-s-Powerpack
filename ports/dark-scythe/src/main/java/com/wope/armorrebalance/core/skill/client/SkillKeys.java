package com.wope.armorrebalance.core.skill.client;

import com.wope.armorrebalance.core.Core;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** The keys of the scythe's skills: the pack's own three ability keys and the one for the great ability. */
public final class SkillKeys {
   private static final KeyMapping.Category OURS = KeyMapping.Category.register(Core.rl("skills"));
   private static final int[] AT = new int[]{82, 71, 86, 67};
   static final KeyMapping[] KEYS = new KeyMapping[4];

   private SkillKeys() {
   }

   public static void register() {
      for (int i = 0; i < KEYS.length; i++) {
         KEYS[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.wope.skill_" + (i + 1), AT[i], OURS));
      }
   }

   /** Is this one of ours, so that the same key elsewhere may have to keep still. */
   static boolean ours(KeyMapping k) {
      for (KeyMapping o : KEYS) {
         if (o == k) {
            return true;
         }
      }

      return false;
   }

   public static KeyMapping key(int slot) {
      return KEYS[slot];
   }
}
