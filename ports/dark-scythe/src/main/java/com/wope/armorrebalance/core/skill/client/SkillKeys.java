package com.wope.armorrebalance.core.skill.client;

import com.mojang.blaze3d.platform.InputConstants.Type;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.VanillaAccess;
import com.wope.armorrebalance.core.skill.Kit;
import com.wope.armorrebalance.core.skill.Skills;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.world.entity.EntityType;

public final class SkillKeys {
   static final KeyMapping[] KEYS = new KeyMapping[4];
   private static final int[] AT = new int[]{82, 86, 71, 90};
   private static Map<String, KeyMapping> all;

   private SkillKeys() {
   }
   public static void keys(RegisterKeyMappingsEvent e) {
      HintPanel.toggle = shared(e, "key.wope.hint", 75);
      if (!Skills.none()) {
         for (int i = 0; i < KEYS.length; i++) {
            KEYS[i] = shared(e, "key.wope.skill_" + (i + 1), AT[i]);
         }
      }
   }

   private static KeyMapping shared(RegisterKeyMappingsEvent e, String name, int at) {
      KeyMapping k = find(name);
      if (k == null) {
         e.register(k = new KeyMapping(name, KeyConflictContext.IN_GAME, Type.KEYSYM, at, "key.categories.wope"));
      }

      return k;
   }

   static KeyMapping find(String name) {
      if (all == null) {
         all = VanillaAccess.getPrivateValue(KeyMapping.class, null, "ALL");
      }

      return all == null ? null : all.get(name);
   }

   public static KeyMapping key(int slot) {
      return KEYS[slot];
   }
   public static void overlays(RegisterGuiLayersEvent e) {
      e.registerAbove(VanillaGuiLayers.HOTBAR, Core.rl("skills"), SkillBar::draw);
      e.registerAbove(VanillaGuiLayers.HOTBAR, Core.rl("hint"), HintPanel::overlay);
   }
   public static void particles(RegisterParticleProvidersEvent e) {
      e.registerSpriteSet((ParticleType)Kit.GLINT.get(), Glint::of);
   }
   public static void renderers(RegisterRenderers e) {
      e.registerEntityRenderer((EntityType)Kit.SHOT.get(), ShotRenderer::new);
   }
}
