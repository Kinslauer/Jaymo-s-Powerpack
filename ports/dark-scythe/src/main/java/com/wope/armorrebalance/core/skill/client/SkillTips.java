package com.wope.armorrebalance.core.skill.client;

import net.minecraft.world.item.ItemStack;
import com.wope.armorrebalance.core.skill.Skill;
import com.wope.armorrebalance.core.skill.Skills;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Player;

public final class SkillTips {
   private SkillTips() {
   }
   public static void tip(ItemStack stack, List<Component> lines) {
      Skills.Page page = Skills.page(stack);
      if (page != null) {
         Player p = Minecraft.getInstance().player;
         boolean all = Minecraft.getInstance().hasShiftDown();
         int worn = p == null ? 0 : page.worn(p);
         List<Component> out = new ArrayList<>();

         for (int i = 0; i < page.skills().size(); i++) {
            Skill s = page.skills().get(i);
            boolean bare = p != null && page.bare(p);
            boolean may = !bare && worn >= s.pieces();
            String key = KeyName.of(SkillKeys.KEYS[i]);
            MutableComponent line = Component.literal(key + " ")
               .withStyle(Style.EMPTY.withColor(may ? page.colour() : 7368816))
               .append(s.title().withStyle(may ? ChatFormatting.WHITE : ChatFormatting.GRAY));
            if (bare) {
               line.append(Component.literal(" ").append(Component.translatable("skill.wope.needs_chest")).withStyle(ChatFormatting.DARK_GRAY));
            } else if (s.pieces() > 0 && !may) {
               line.append(
                  Component.literal(" ").append(Component.translatable("skill.wope.needs", new Object[]{worn, s.pieces()})).withStyle(ChatFormatting.DARK_GRAY)
               );
            } else if (s.isUltimate()) {
               line.append(Component.literal(" ").append(Component.translatable("skill.wope.ultimate")).withStyle(ChatFormatting.DARK_GRAY));
            } else {
               line.append(
                  Component.literal(" ")
                     .append(
                        Component.translatable(
                           "skill.wope.wait",
                           new Object[]{s.wait % 20 == 0 ? Integer.toString(s.wait / 20) : String.format(Locale.ROOT, "%.1f", s.wait / 20.0F)}
                        )
                     )
                     .withStyle(ChatFormatting.DARK_GRAY)
               );
            }

            out.add(line);
            if (all) {
               for (FormattedText t : Minecraft.getInstance().font.getSplitter().splitLines(s.about(), 210, Style.EMPTY)) {
                  out.add(Component.literal("  " + t.getString()).withStyle(ChatFormatting.GRAY));
               }
            }
         }

         if (!all) {
            out.add(Component.translatable("skill.wope.shift").withStyle(ChatFormatting.DARK_GRAY));
         }

         lines.addAll(Math.min(1, lines.size()), out);
      }
   }
}
