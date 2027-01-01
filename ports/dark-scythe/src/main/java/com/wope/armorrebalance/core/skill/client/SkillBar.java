package com.wope.armorrebalance.core.skill.client;

import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.skill.Asks;
import com.wope.armorrebalance.core.skill.Skill;
import com.wope.armorrebalance.core.skill.SkillSettings;
import com.wope.armorrebalance.core.skill.Skills;
import java.util.Locale;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

public final class SkillBar {
   private static final Identifier SHEET = Core.rl("textures/gui/skills.png");
   private static final int SMALL = 22;
   private static final int LARGE = 26;
   private static final int GAP = 2;

   private SkillBar() {
   }

   public static void draw(GuiGraphicsExtractor g, DeltaTracker timer) {
      int w = g.guiWidth();
      int h = g.guiHeight();
      float pt = timer.getGameTimeDeltaPartialTick(true);
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer p = mc.player;
      if (p != null && !mc.gui.hud.isHidden() && !p.isSpectator() && SkillSettings.bar() && mc.getCameraEntity() == p) {
         Skills.Page page = Skills.page(p);
         if (page != null) {
            int n = page.skills().size();
            int wide = 0;

            for (Skill s : page.skills()) {
               wide += (s.isUltimate() ? 26 : 22) + 2;
            }

            int x = w / 2
               + 91
               + 6
               + (p.getMainArm() == HumanoidArm.LEFT && !p.getOffhandItem().isEmpty() ? 29 : 0)
               + (mc.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR && p.getMainArm() == HumanoidArm.RIGHT ? 22 : 0);
            int y = h - 1;
            if (x + wide > w) {
               x = w - wide - 1;
               y = h - 42;
            }

            x += SkillSettings.x();
            y += SkillSettings.y();

            for (int i = 0; i < n; i++) {
               Skill s = page.skills().get(i);
               int size = s.isUltimate() ? 26 : 22;
               one(mc, g, p, page, i, s, x, y - size, size, pt);
               x += size + 2;
            }

            if (SkillClient.gather >= 0 && SkillClient.gather < n && page.skills().get(SkillClient.gather).use() == Skill.Use.HOLD) {
               gathers(g, page.skills().get(SkillClient.gather), w, h, pt);
            }
         }
      }
   }

   private static void one(Minecraft mc, GuiGraphicsExtractor g, LocalPlayer p, Skills.Page page, int i, Skill s, int x, int y, int size, float pt) {
      boolean great = s.isUltimate();
      int skill = page.first() + i;
      int left = SkillClient.left(skill);
      int again = SkillClient.again(skill);
      int why = SkillClient.why(p, page, i);
      int wait = Math.max(1, Asks.wait(p, s));
      int colour = page.colour();
      int art = great ? 20 : 16;
      int have = great ? 1 : Asks.charges(p, s, left);
      boolean locked = why == 1;
      boolean can = why == 0;
      sheet(g, x, y, great ? 44.0F : 0.0F, size, size, -1);
      int dim = locked ? 0xFF52525C : (can ? -1 : 0xFF9E9EA8);
      g.blit(RenderPipelines.GUI_TEXTURED, s.icon(), x + 3, y + 3, 0.0F, 0.0F, art, art, art, art, dim);
      float part = locked ? 0.0F : (great ? 1.0F - SkillClient.charge : (have > 0 ? 0.0F : Mth.clamp(((left - 1) % wait + 1 - pt) / wait, 0.0F, 1.0F)));
      if (part > 0.0F) {
         g.fill(x + 3, y + 3, x + 3 + art, y + 3 + Mth.ceil(art * part), -1610085872);
      }

      if (great) {
         ring(g, x, y, size, SkillClient.charge, colour);
      }

      if (can) {
         int since = SkillClient.ready[i];
         float shine = great ? 0.72F + 0.28F * Mth.sin((p.tickCount + pt) * 0.22F) : 0.55F;
         sheet(g, x, y, great ? 70.0F : 22.0F, size, size, tint(colour, shine));
         float flash = 1.0F - (since + pt) / 8.0F;
         if (flash > 0.0F && since > 0) {
            g.fill(x + 3, y + 3, x + 3 + art, y + 3 + art, (int)(flash * 190.0F) << 24 | 16777215);
         }
      }

      if (SkillClient.refused[i] > 0) {
         sheet(g, x, y, great ? 70.0F : 22.0F, size, size, tint(16728112, 1.0F));
      }

      if (SkillClient.gather == i) {
         g.fill(
            x + 3,
            y + 3 + art - Mth.ceil(art * Math.min(1.0F, (SkillClient.since + pt) / Math.max(1, s.full()))),
            x + 3 + art,
            y + 3 + art,
            1610612736 | colour
         );
      }

      if (again > 0) {
         g.fill(x + 3, y + 2 + art, x + 3 + Mth.ceil((float)(art * again) / Math.max(1, s.again())), y + 3 + art, 0xFF000000 | colour);
      }

      if (locked) {
         sheet(g, x + size / 2 - 4, y + size / 2 - 5, 96.0F, 8, 10, -1);
      }

      for (int c = 0; c < s.charges() && s.charges() > 1; c++) {
         sheet(g, x + size - 6 - 4 * (s.charges() - 1 - c), y + size - 6, c < have ? 104.0F : 108.0F, 4, 4, -1);
      }

      Font f = mc.font;
      if (!locked && !great && have == 0 && left > 0) {
         String t = left >= 20 ? Integer.toString((left % wait == 0 ? wait : left % wait) / 20 + 1) : String.format(Locale.ROOT, ".%d", Math.max(1, left / 2));
         g.text(f, t, x + (size - f.width(t)) / 2 + 1, y + size / 2 - 4, -1, true);
      }

      if (great && !locked && SkillClient.charge < 1.0F && SkillClient.charge > 0.0F) {
         String t = Integer.toString((int)(SkillClient.charge * 100.0F));
         g.text(f, t, x + (size - f.width(t)) / 2 + 1, y + size / 2 - 4, -1, true);
      }

      String key = SkillKeys.KEYS[i] == null ? "" : KeyName.of(SkillKeys.KEYS[i]);
      if (f.width(key) > size) {
         key = f.plainSubstrByWidth(key, size);
      }

      g.text(f, key, x + (size - f.width(key)) / 2 + 1, y - 9, can ? -1 : 0xFF9098A4, true);
   }

   private static int tint(int rgb, float a) {
      return Mth.clamp((int)(a * 255.0F), 0, 255) << 24 | rgb & 16777215;
   }

   private static void sheet(GuiGraphicsExtractor g, int x, int y, float u, int w, int h, int colour) {
      g.blit(RenderPipelines.GUI_TEXTURED, SHEET, x, y, u, 0.0F, w, h, 128, 64, colour);
   }

   private static void ring(GuiGraphicsExtractor g, int x, int y, int size, float part, int rgb) {
      int c = 0xFF000000 | rgb;
      int half = size / 2;
      int go = Math.round(part * 4.0F * size);
      int[][] sides = new int[][]{
         {x + half, y, 1, 0, half},
         {x + size - 1, y, 0, 1, size},
         {x + size - 1, y + size - 1, -1, 0, size},
         {x, y + size - 1, 0, -1, size},
         {x, y, 1, 0, half}
      };

      for (int[] s : sides) {
         int n = Math.min(go, s[4]);
         if (n <= 0) {
            return;
         }

         int ex = s[0] + s[2] * (n - 1);
         int ey = s[1] + s[3] * (n - 1);
         g.fill(Math.min(s[0], ex), Math.min(s[1], ey), Math.max(s[0], ex) + 1, Math.max(s[1], ey) + 1, c);
         go -= n;
      }
   }

   private static void gathers(GuiGraphicsExtractor g, Skill s, int w, int h, float pt) {
      float k = Math.min(1.0F, (SkillClient.since + pt) / Math.max(1, s.full()));
      int x = w / 2 - 20;
      int y = h / 2 + 14;
      g.fill(x - 1, y - 1, x + 41, y + 4, -1341650416);
      g.fill(x, y, x + Math.round(40.0F * k), y + 3, 0xFF000000 | (k >= 1.0F ? 16777215 : s.page().colour()));
   }
}
