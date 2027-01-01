package com.wope.armorrebalance.hero;

import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.skill.Hints;
import com.wope.armorrebalance.core.skill.Skill;
import com.wope.armorrebalance.core.skill.Skills;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.gamerules.GameRules;

/** A weapon and a suit that belong together, and the abilities they give. */
public final class Hero {
   public static final int PIECES = 4;
   private static final EquipmentSlot[] SLOTS = new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
   private static final List<Hero> ALL = new CopyOnWriteArrayList<>();
   public final String id;
   public final Map<ArmorType, HeroArmor> armor = new EnumMap<>(ArmorType.class);
   private final List<Item> weapons = new ArrayList<>();
   private final Map<Item, Arms.Arm> arms = new IdentityHashMap<>();
   private Skills.Page page;
   private ToIntFunction<Player> purse;
   private ObjIntConsumer<ServerPlayer> pays;
   public Consumer<ServerPlayer> bash = p -> {};

   public Hero(String id) {
      this.id = id;
      ALL.add(this);
   }

   public Identifier rl(String path) {
      return Identifier.fromNamespaceAndPath(this.id, path);
   }

   public int own(int n) {
      return (this.id.hashCode() & 16383) * 64 + n;
   }

   /** Puts an item into the game under our id, made with the properties it has to have for that. */
   public <T extends Item> T item(String name, Function<Item.Properties, T> make, Item.Properties p) {
      ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, this.rl(name));
      return Registry.register(BuiltInRegistries.ITEM, key, make.apply(p.setId(key)));
   }

   public <T extends Item> T weapon(T item, Arms.Arm arm) {
      this.weapons.add(item);
      Arms.Arm a = arm.pace() > 0.0 ? arm : new Arms.Arm(arm.kind(), pace(item), arm.alone(), arm.guarded());
      this.arms.put(item, a);
      Arms.put(item, a);
      return item;
   }

   private static double pace(Item i) {
      double[] n = new double[]{4.0};
      net.minecraft.world.item.component.ItemAttributeModifiers m = i.components().get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
      if (m != null) {
         m.forEach(EquipmentSlotGroup.MAINHAND, (a, by) -> {
            if (a.equals(Attributes.ATTACK_SPEED)) {
               n[0] += by.amount();
            }
         });
      }
      return Math.max(0.4, n[0]);
   }

   public void skills(int colour, Skill... skills) {
      this.page = Skills.page(this::weapon, skills).colour(colour).pieces(this::worn);
      if (this.purse != null) {
         this.page.power(this.purse, this.pays);
      }
   }

   public void chest() {
      this.page.chest(this::chested);
   }

   public void power(ToIntFunction<Player> has, ObjIntConsumer<ServerPlayer> takes) {
      this.purse = has;
      this.pays = takes;
      if (this.page != null) {
         this.page.power(has, takes);
      }
   }

   public void hint(String words, String... keys) {
      this.hint(words, this::armed, keys);
   }

   public void hint(String words, Predicate<Player> when, String... keys) {
      Hints.add(words.indexOf('.') < 0 ? "hint." + this.id + "." + words : words, when, keys);
   }

   public static boolean grief(ServerLevel l) {
      return l.getGameRules().get(GameRules.MOB_GRIEFING);
   }

   public static boolean real(ServerPlayer player) {
      return player.connection != null;
   }

   public static List<Hero> all() {
      return ALL;
   }

   public static Hero of(ItemStack s) {
      if (!s.isEmpty()) {
         for (Hero h : ALL) {
            if (h.weapon(s)) {
               return h;
            }
         }
      }
      return null;
   }

   /** Has a piece of any of the suits on. */
   public static boolean wears(LivingEntity e) {
      for (EquipmentSlot s : SLOTS) {
         if (e.getItemBySlot(s).getItem() instanceof HeroArmor) {
            return true;
         }
      }
      return false;
   }

   public List<Item> weapons() {
      return this.weapons;
   }

   public Arms.Arm arm(Item w) {
      return this.arms.get(w);
   }

   public boolean weapon(ItemStack s) {
      return !s.isEmpty() && this.weapons.contains(s.getItem());
   }

   public boolean armed(LivingEntity e) {
      return this.weapon(e.getMainHandItem());
   }

   public int worn(LivingEntity e) {
      int n = 0;
      for (EquipmentSlot s : SLOTS) {
         if (e.getItemBySlot(s).getItem() instanceof HeroArmor a && a.hero == this) {
            n++;
         }
      }
      return n;
   }

   public boolean full(LivingEntity e) {
      return this.worn(e) == PIECES;
   }

   public boolean chested(LivingEntity e) {
      return e.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof HeroArmor a && a.hero == this;
   }

   public double might(LivingEntity e) {
      return this.page == null ? 1.0 : this.page.might(e);
   }

   public int first() {
      return this.page == null ? 0 : this.page.first();
   }

   public List<Item> things() {
      LinkedHashSet<Item> l = new LinkedHashSet<>(this.weapons);
      l.addAll(this.armor.values());
      return List.copyOf(l);
   }
}
