package com.wope.darkscythe;

import com.wope.armorrebalance.combat.CombatEvents;
import com.wope.armorrebalance.combat.Fights;
import com.wope.armorrebalance.combat.Net;
import com.wope.armorrebalance.core.Kept;
import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.Wire;
import com.wope.armorrebalance.core.skill.Kit;
import com.wope.armorrebalance.core.skill.SkillNet;
import com.wope.armorrebalance.core.skill.SkillSettings;
import com.wope.armorrebalance.hero.Count;
import com.wope.armorrebalance.hero.HeroArmor;
import com.wope.darkscythe.core.Core;
import com.wope.darkscythe.world.DeathWorld;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;

public final class SuitOfDeath implements ModInitializer {
   static final Count SOULS = Registry.register(BuiltInRegistries.MOB_EFFECT, Core.rl("souls"), new Count(9427184, 5));
   public static DarkScythe scythe;

   @Override
   public void onInitialize() {
      SkillSettings.ready();
      Rules.ready();
      Settings.load();
      Kept.register();
      Kit.register();
      scythe = Core.HERO.weapon(Core.HERO.item("dark_scythe", DarkScythe::new, DarkScythe.properties()), Core.arm());
      ArmorMaterial m = new ArmorMaterial(
         37,
         Map.of(ArmorType.HELMET, 3, ArmorType.CHESTPLATE, 8, ArmorType.LEGGINGS, 6, ArmorType.BOOTS, 3, ArmorType.BODY, 11),
         15,
         SoundEvents.ARMOR_EQUIP_NETHERITE,
         3.0F,
         0.1F,
         ItemTags.REPAIRS_NETHERITE_ARMOR,
         ResourceKey.create(EquipmentAssets.ROOT_ID, Core.rl("death"))
      );
      for (ArmorType t : new ArmorType[]{ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
         Core.HERO.armor.put(
            t, Core.HERO.item("death_" + t.getName(), p -> new HeroArmor(Core.HERO, m, t, 15222842, p), new Item.Properties().rarity(Rarity.RARE).fireResistant())
         );
      }
      Deeds.register();
      DeathWorld.start();
      Wire wire = new Wire();
      Net.register(wire);
      SkillNet.register(wire);
      DeathWorld.talks(wire);
      CombatEvents.register();
      Fights.SWINGS.add(Reaping::swings);
      DeathEvents.register();
      Lent.shares();
      CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("combat")))
         .register(out -> Core.HERO.things().forEach(out::accept));
   }
}
