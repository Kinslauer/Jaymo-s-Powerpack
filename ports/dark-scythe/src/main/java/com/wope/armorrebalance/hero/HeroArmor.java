package com.wope.armorrebalance.hero;

import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;

/** One piece of a suit, with a shape of its own. */
public class HeroArmor extends Item {
   private static final int LINES = 2;
   /** How many pieces the one who looks wears. The client fills it in. */
   public static ToIntFunction<Hero> looker = h -> 0;
   public final Hero hero;
   public final ArmorType type;
   public final Identifier mesh;
   private final int colour;

   public HeroArmor(Hero hero, ArmorMaterial m, ArmorType type, int colour, Item.Properties p) {
      super(p.humanoidArmor(m, type));
      this.hero = hero;
      this.type = type;
      this.mesh = hero.rl(type.getName());
      this.colour = colour;
   }

   @Override
   public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
      int n = looker.applyAsInt(this.hero);
      String key = "tooltip." + this.hero.id + ".set";
      out.accept(Component.translatable(key, n, Hero.PIECES).withStyle(Style.EMPTY.withColor(this.colour)));
      for (int i = 1; i <= LINES; i++) {
         out.accept(
            Component.literal(" ").append(Component.translatable(key + "." + i)).withStyle(n == Hero.PIECES ? ChatFormatting.GRAY : ChatFormatting.DARK_GRAY)
         );
      }
   }
}
