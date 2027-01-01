package com.wope.armorrebalance.core.skill.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.InputConstants.Type;
import net.minecraft.client.KeyMapping;

public final class SkillInput {
   private SkillInput() {
   }

   static boolean plain(KeyMapping key) {
      return key.getKeyModifier() == KeyModifier.NONE;
   }
   public static void logout(LoggingOut e) {
      SkillClient.leaves();
   }
   public static void tick(Pre e) {
      SkillClient.tick();
   }
   public static void key(Key e) {
      if (e.getAction() == 1) {
         press(InputConstants.getKey(e.getKey(), e.getScanCode()));
      }
   }
   public static void button(Post e) {
      if (e.getAction() == 1) {
         press(Type.MOUSE.getOrCreate(e.getButton()));
      }
   }

   private static void press(com.mojang.blaze3d.platform.InputConstants.Key key) {
      SkillClient.asks(key);
      HintPanel.turns(key);
   }
}
