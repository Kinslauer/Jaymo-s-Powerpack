package com.wope.darkscythe;

import com.wope.armorrebalance.core.Foes;
import com.wope.armorrebalance.core.skill.Fx;
import com.wope.darkscythe.core.Core;
import com.wope.darkscythe.core.Tricks;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;


public final class DarkScythe extends Item {
   static final int WAIT = 140;
   static final double FAR = 5.0;
   static final double STEP = 0.1;
   private static final ToolMaterial DARK = new ToolMaterial(
      BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 1725, 9.0F, 0.0F, 15, ItemTags.NETHERITE_TOOL_MATERIALS
   );

   DarkScythe(Item.Properties p) {
      super(p);
   }

   static Item.Properties properties() {
      return new Item.Properties()
         .sword(DARK, 14.0F, -3.1F)
         .attributes(
            ItemAttributeModifiers.builder()
               .add(
                  Attributes.ATTACK_DAMAGE,
                  new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 14.0, AttributeModifier.Operation.ADD_VALUE),
                  EquipmentSlotGroup.MAINHAND
               )
               .add(
                  Attributes.ATTACK_SPEED,
                  new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -3.1, AttributeModifier.Operation.ADD_VALUE),
                  EquipmentSlotGroup.MAINHAND
               )
               .add(
                  Attributes.ENTITY_INTERACTION_RANGE,
                  new AttributeModifier(Core.rl("long"), 0.5, AttributeModifier.Operation.ADD_VALUE),
                  EquipmentSlotGroup.MAINHAND
               )
               .build()
         )
         .rarity(Rarity.RARE)
         .fireResistant();
   }

   static boolean held(LivingEntity e) {
      return e.getMainHandItem().getItem() instanceof DarkScythe;
   }

   public InteractionResult use(Level level, Player p, InteractionHand hand) {
      ItemStack s = p.getItemInHand(hand);
      Vec3 look = p.getLookAngle().multiply(1.0, 0.0, 1.0);
      if (hand == InteractionHand.MAIN_HAND && !p.isPassenger() && !p.getCooldowns().isOnCooldown(s) && !(look.lengthSqr() < 1.0E-6)) {
         if (!level.isClientSide() && dash(level, p, look.normalize())) {
            p.getCooldowns().addCooldown(s, WAIT);
         }

         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.FAIL;
      }
   }

   /** How far one can dash {@code way} before something stops them: five blocks at most. */
   static Vec3 way(Level l, Player p, Vec3 way) {
      AABB box = p.getBoundingBox();
      Vec3 by = Vec3.ZERO;

      for (int i = 1; i <= Math.round(FAR / STEP) && l.noCollision(p, box.move(way.scale(i * STEP))); i++) {
         by = way.scale(i * STEP);
      }

      return by;
   }

   static void goes(ServerPlayer p, Vec3 from, Vec3 by) {
      Fx.smoke(p.level(), Souls.SMOKE, from.add(0.0, 1.0, 0.0), 0.7, 9, 16);
      Fx.line(p.level(), Souls.BLOOD, from.add(0.0, 1.0, 0.0), from.add(by).add(0.0, 1.0, 0.0));
      p.teleportTo(from.x + by.x, from.y + by.y, from.z + by.z);
      p.resetFallDistance();
   }

   private static boolean dash(Level l, Player p, Vec3 way) {
      AABB box = p.getBoundingBox();
      Vec3 from = p.position();
      Vec3 by = way(l, p, way);

      if (by.lengthSqr() < 1.0E-6) {
         return false;
      } else {
         List<LivingEntity> met = l.getEntitiesOfClass(LivingEntity.class, box.expandTowards(by).inflate(0.45), e -> e != p && e.isAlive() && !e.isSpectator());
         if (p instanceof ServerPlayer s) {
            Throw.home(s);
            goes(s, from, by);
            Reaping.struck(s);
         }

         Tricks.power(p, 2);
         if (p instanceof ServerPlayer s) {
            LivingEntity first = met.stream()
               .min(Comparator.<LivingEntity>comparingInt(e -> Foes.is(p, e) ? 0 : 1).thenComparingDouble(e -> e.distanceToSqr(from)))
               .orElse(null);
            Reaping.blow(s, first, met.stream().filter(e -> e != first && Foes.is(p, e)).toList());
         }

         return true;
      }
   }

   @Override
   public void appendHoverText(ItemStack s, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
      for (String k : List.of("sweep", "skull", "effects", "lifesteal", "dash")) {
         out.accept(Component.translatable("tooltip.darkscythe." + k).withStyle(ChatFormatting.GRAY));
      }
   }

}
