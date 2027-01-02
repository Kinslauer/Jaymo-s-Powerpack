package com.wope.armorrebalance.core.skill.client;

import com.wope.armorrebalance.core.skill.Asks;
import com.wope.armorrebalance.core.skill.Skill;
import com.wope.armorrebalance.core.skill.SkillNet;
import com.wope.armorrebalance.core.skill.Skills;
import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

public final class SkillClient {
   public static SkillClient.Bodies bodies;
   static float charge;
   private static int[] left = new int[0];
   private static int[] again = new int[0];
   private static final boolean[] asked = new boolean[4];
   public static int gather = -1;
   static int since;
   static final int[] refused = new int[4];
   static final int[] ready = new int[4];

   private SkillClient() {
   }

   public static int left(int skill) {
      return skill < left.length ? left[skill] : 0;
   }

   static int again(int skill) {
      return skill < again.length ? again[skill] : 0;
   }

   static int why(Player p, Skills.Page page, int slot) {
      return Asks.why(p, page.skills().get(slot), left(page.first() + slot), again(page.first() + slot), charge);
   }

   public static void state(SkillNet.State m) {
      charge = m.charge();
      left = m.left().clone();
      again = m.again().clone();
   }

   public static void seen(SkillNet.Acts m) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null && bodies != null && mc.level.getEntity(m.player()) instanceof Player p) {
         if (m.gathers()) {
            bodies.gathers(p, m.act());
         } else {
            bodies.acts(p, m.act());
         }
      }
   }

   public static void leaves() {
      charge = 0.0F;
      left = new int[0];
      again = new int[0];
      gather = -1;
   }

   /** Before the game looks at its keys: what is pressed for a skill is pressed for nothing else. */
   public static void keys() {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer p = mc.player;
      boolean ours = p != null && !p.isSpectator() && Skills.page(p) != null;
      for (int i = 0; i < asked.length; i++) {
         KeyMapping k = SkillKeys.KEYS[i];
         boolean pressed = false;
         while (k.consumeClick()) {
            pressed = true;
         }

         if (pressed && ours && mc.gui.screen() == null) {
            asked[i] = true;
         }

         if (ours && !k.isUnbound()) {
            for (KeyMapping other : mc.options.keyMappings) {
               if (!SkillKeys.ours(other) && other.same(k) && yields(other)) {
                  while (other.consumeClick()) {
                     // this press was the skill's
                  }

                  other.setDown(false);
               }
            }
         }
      }
   }

   private static boolean yields(KeyMapping k) {
      KeyMapping.Category c = k.getCategory();
      return c != KeyMapping.Category.MOVEMENT && c != KeyMapping.Category.GAMEPLAY && c != KeyMapping.Category.INVENTORY;
   }

   public static void tick() {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer p = mc.player;
      if (p != null && !mc.isPaused()) {
         for (int i = 0; i < left.length; i++) {
            if (left[i] > 0) {
               left[i]--;
            }
         }

         for (int ix = 0; ix < again.length; ix++) {
            if (again[ix] > 0) {
               again[ix]--;
            }
         }

         Skills.Page page = Skills.page(p);

         for (int ixx = 0; ixx < 4; ixx++) {
            if (refused[ixx] > 0) {
               refused[ixx]--;
            }

            boolean can = page != null && ixx < page.skills().size() && why(p, page, ixx) == 0;
            ready[ixx] = can ? Math.min(ready[ixx] + 1, 1000) : 0;
         }

         if (page == null || mc.gui.screen() != null || !p.isAlive() || p.isSpectator() || p.isSleeping()) {
            stops(p);
            clear();
         } else if (gather >= 0) {
            Skill s = gather < page.skills().size() ? page.skills().get(gather) : null;
            if (s != null && s.use() != Skill.Use.PRESS && !mc.options.keyAttack.isDown()) {
               since++;
               if (!SkillKeys.KEYS[gather].isDown()) {
                  int slot = gather;
                  gather = -1;
                  if (bodies != null) {
                     bodies.gathers(p, -1);
                  }

                  sends(p, page, slot, s.use() == Skill.Use.HOLD ? Mth.clamp((float)since / s.full(), 0.0F, 1.0F) : 1.0F);
               }

               clear();
            } else {
               stops(p);
               clear();
            }
         } else {
            for (int ixx = 0; ixx < Math.min(asked.length, page.skills().size()); ixx++) {
               if (asked[ixx]) {
                  asked[ixx] = false;
                  begins(p, page, ixx);
                  break;
               }
            }

            clear();
         }
      }
   }

   private static void clear() {
      Arrays.fill(asked, false);
   }

   private static void stops(LocalPlayer p) {
      if (gather >= 0) {
         SkillNet.send(new SkillNet.Hold(gather, false));
         gather = -1;
         if (bodies != null) {
            bodies.gathers(p, -1);
         }
      }
   }

   private static void begins(LocalPlayer p, Skills.Page page, int slot) {
      Skill s = page.skills().get(slot);
      int why = why(p, page, slot);
      if (why != 0) {
         refused[slot] = 10;
         p.playSound(SoundEvents.DISPENSER_FAIL, 0.25F, 1.6F);
         if (why == 1) {
            p.sendOverlayMessage(
                  page.bare(p)
                     ? Component.translatable("skill.wope.chest")
                     : Component.translatable("skill.wope.pieces", new Object[]{s.pieces(), page.worn(p)}));
         }
      } else if (s.use() != Skill.Use.PRESS && again(page.first() + slot) <= 0) {
         gather = slot;
         since = 0;
         SkillNet.send(new SkillNet.Hold(slot, true));
         if (bodies != null) {
            bodies.gathers(p, page.moves() + slot);
         }
      } else {
         sends(p, page, slot, 1.0F);
      }
   }

   private static void sends(LocalPlayer p, Skills.Page page, int slot, float held) {
      Skill s = page.skills().get(slot);
      int i = page.first() + slot;
      boolean second = again(i) > 0;
      if (bodies != null) {
         bodies.acts(p, Asks.act(s, page.moves() + slot, second));
      }

      if (i < left.length) {
         if (second) {
            again[i] = 0;
         } else {
            if (s.isUltimate()) {
               charge = 0.0F;
            } else {
               left[i] = left[i] + Asks.wait(p, s);
            }

            again[i] = s.again();
         }
      }

      SkillNet.send(new SkillNet.Use(slot, held, p.getYRot(), p.getXRot()));
   }

   public interface Bodies {
      void acts(Player var1, int var2);

      void gathers(Player var1, int var2);
   }
}
