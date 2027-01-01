package com.wope.armorrebalance.core.skill;

import com.wope.armorrebalance.core.Kept;
import com.wope.armorrebalance.core.Foes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class Skills {
   public static final int KEYS = 4;
   public static final int OK = 0;
   public static final int PIECES = 1;
   public static final int WAIT = 2;
   public static final int CHARGE = 3;
   public static final int POWER = 4;
   public static final int AIR = 5;
   static volatile List<Skills.Page> PAGES = List.of();
   static volatile List<Skill> ALL = List.of();
   public static int colour = 16777215;
   public static ToIntFunction<LivingEntity> pieces = e -> 4;
   private static ToIntFunction<Player> purse = p -> Integer.MAX_VALUE;
   private static ObjIntConsumer<ServerPlayer> pays = (p, n) -> {};
   private static final String FULL = "charge";
   private static final String NAME = "skills";
   private static final Set<Player> DIRTY = Collections.newSetFromMap(new WeakHashMap<>());
   private static final Map<Player, Long> SOFT = new WeakHashMap<>();
   private static final Map<Player, Long> HOLDS = new WeakHashMap<>();
   private static final Map<Player, Long> RESTS = new WeakHashMap<>();
   private static int quiet;
   private static int unpaid;
   public static final List<BiConsumer<ServerPlayer, Skill>> USED = new CopyOnWriteArrayList<>();

   private Skills() {
   }

   public static Skills.Page page(Predicate<ItemStack> weapon, Skill... skills) {
      if (skills.length > 4) {
         throw new IllegalArgumentException("more abilities than keys");
      } else {
         Skills.Page p = new Skills.Page(weapon, List.of(skills));

         for (Skill s : skills) {
            if (s.id.equals("charge")) {
               throw new IllegalArgumentException("no ability may be called charge: the ultimate is counted under this name");
            }

            s.page = p;
         }

         joins(p);
         return p;
      }
   }

   private static synchronized void joins(Skills.Page p) {
      List<Skills.Page> pages = new ArrayList<>(PAGES);
      pages.add(p);
      pages.sort(Comparator.comparing(xx -> xx.mod));
      List<Skill> all = new ArrayList<>();
      String mod = null;
      int moves = 0;

      for (Skills.Page x : pages) {
         if (!x.mod.equals(mod)) {
            mod = x.mod;
            moves = 0;
         }

         x.first = all.size();
         x.moves = moves;
         moves += x.skills.size();
         all.addAll(x.skills);
      }

      PAGES = List.copyOf(pages);
      ALL = List.copyOf(all);
   }

   public static void power(ToIntFunction<Player> has, ObjIntConsumer<ServerPlayer> takes) {
      purse = has;
      pays = takes;
   }

   public static boolean none() {
      return PAGES.isEmpty();
   }

   public static Skills.Page page(Player p) {
      return p == null ? null : page(p.getMainHandItem());
   }

   public static Skills.Page page(ItemStack s) {
      if (!s.isEmpty()) {
         for (Skills.Page p : PAGES) {
            if (p.weapon.test(s)) {
               return p;
            }
         }
      }

      return null;
   }

   private static CompoundTag tag(Player p) {
      CompoundTag all = Kept.of(p);
      if (!all.contains(NAME)) {
         all.put(NAME, new CompoundTag());
      }

      return all.getCompoundOrEmpty(NAME);
   }

   /** One who dies keeps the waits and the charge. */
   public static void keeps(Player old, Player now) {
      Kept.of(now).put(NAME, tag(old).copy());
   }

   private static long now(Player p) {
      return p.level().getGameTime();
   }

   static int wait(Player p, Skill s) {
      int w = (int)Math.round(s.wait * SkillSettings.waits());
      return p.getAbilities().instabuild ? Math.min(20, w) : w;
   }

   public static int left(ServerPlayer p, Skill s) {
      long l = tag(p).getLongOr(s.id, 0L) - now(p);
      return l > 0L && l <= (long)wait(p, s) * s.charges() ? (int)l : 0;
   }

   static int again(ServerPlayer p, Skill s) {
      long l = tag(p).getLongOr(s.id + "+", 0L) - now(p);
      return l > 0L && l <= s.again() ? (int)l : 0;
   }

   static int charges(Player p, Skill s, int left) {
      int w = wait(p, s);
      return w > 0 && left > 0 ? Math.max(0, s.charges() - (left + w - 1) / w) : s.charges();
   }

   public static float charge(ServerPlayer p) {
      return p.getAbilities().instabuild ? 1.0F : tag(p).getFloatOr("charge", 0.0F);
   }

   static int why(Player p, Skill s, int left, int again, float charge) {
      if (s.page.bare(p) || s.page.worn(p) < s.pieces()) {
         return 1;
      } else if (again > 0) {
         return 0;
      } else {
         if (s.isUltimate()) {
            if (charge < 1.0F) {
               return 3;
            }
         } else if (charges(p, s, left) <= 0) {
            return 2;
         }

         if (s.cost() > 0 && !p.getAbilities().instabuild && s.page.has(p) < s.cost()) {
            return 4;
         } else {
            return s.isGrounded() && !p.onGround() ? 5 : 0;
         }
      }
   }

   public static boolean use(ServerPlayer p, int slot, float held, float yaw, float pitch) {
      Skills.Page page = page(p);
      if (page != null
         && slot >= 0
         && slot < page.skills.size()
         && p.isAlive()
         && !p.isSpectator()
         && !p.isSleeping()
         && Float.isFinite(held)
         && Float.isFinite(yaw)
         && Float.isFinite(pitch)) {
         Skill s = page.skills.get(slot);
         Long since = HOLDS.remove(p);
         boolean second = again(p, s) > 0;
         if (why(p, s, left(p, s), again(p, s), charge(p)) != 0) {
            DIRTY.add(p);
            return false;
         } else {
            float most = s.use() != Skill.Use.HOLD
               ? 1.0F
               : (p.connection == null ? 1.0F : (since == null ? 0.0F : Mth.clamp((float)(now(p) - since + 4L) / s.full(), 0.0F, 1.0F)));
            float h = Mth.clamp(held, 0.0F, most);
            float look = Mth.clamp(pitch, -90.0F, 90.0F);
            int act = second && s.second() >= 0 ? s.second() : page.moves + slot;
            if (s.delay() <= 0) {
               if (!casts(s, new Cast(p, s, h, yaw, look, second))) {
                  DIRTY.add(p);
                  return false;
               }

               pay(p, s, second);
            } else {
               CompoundTag was = tag(p).copy();
               pay(p, s, second);
               Cast aimed = s.use() == Skill.Use.PLACE ? new Cast(p, s, h, yaw, look, second) : null;
               Later.in(p.level(), s.delay(), () -> {
                  if (p.isAlive() && !p.isRemoved() && (aimed == null || p.level() == aimed.level)) {
                     if (page(p) != page || !casts(s, aimed != null ? aimed : new Cast(p, s, h, p.getYRot(), p.getXRot(), second))) {
                        back(p, s, was);
                     }
                  }
               });
            }

            SkillNet.acts(p, act, false);
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean casts(Skill s, Cast c) {
      if (s.isUltimate() ? unpaid(() -> s.does.cast(c)) : s.does.cast(c)) {
         for (BiConsumer<ServerPlayer, Skill> u : USED) {
            u.accept(c.player, s);
         }

         return true;
      } else {
         return false;
      }
   }

   private static void pay(ServerPlayer p, Skill s, boolean second) {
      CompoundTag t = tag(p);
      DIRTY.add(p);
      if (second) {
         t.remove(s.id + "+");
      } else {
         if (s.isUltimate()) {
            t.putFloat("charge", 0.0F);
         } else {
            t.putLong(s.id, now(p) + left(p, s) + wait(p, s));
         }

         if (s.cost() > 0 && !p.getAbilities().instabuild) {
            s.page.takes(p, s.cost());
         }

         if (s.again() > 0) {
            t.putLong(s.id + "+", now(p) + s.again());
         }
      }
   }

   private static void back(ServerPlayer p, Skill s, CompoundTag was) {
      CompoundTag t = tag(p);
      if (s.isUltimate()) {
         t.putFloat("charge", Math.max(t.getFloatOr("charge", 0.0F), was.getFloatOr("charge", 0.0F)));
      } else {
         t.putLong(s.id, was.getLongOr(s.id, 0L));
      }

      t.remove(s.id + "+");
      DIRTY.add(p);
   }

   static void holds(ServerPlayer p, int slot, boolean on) {
      Skills.Page page = page(p);
      if (page != null && slot >= 0 && slot < page.skills.size()) {
         if (on) {
            HOLDS.put(p, now(p));
         } else {
            HOLDS.remove(p);
         }

         SkillNet.gathers(p, on ? page.moves + slot : -1);
      } else {
         HOLDS.remove(p);
      }
   }

   public static boolean gathers(Player p) {
      return HOLDS.containsKey(p);
   }

   public static void rests(ServerPlayer p, int ticks) {
      RESTS.put(p, now(p) + ticks);
   }

   public static void charge(ServerPlayer p, double by) {
      Skills.Page page = page(p);
      if (unpaid <= 0 && RESTS.getOrDefault(p, 0L) <= now(p) && page != null && !(by <= 0.0) && !page.skills.stream().noneMatch(Skill::isUltimate)) {
         CompoundTag t = tag(p);
         float was = t.getFloatOr("charge", 0.0F);
         float is = (float)Math.min(1.0, was + by * SkillSettings.fills());
         if (is != was) {
            t.putFloat("charge", is);
            DIRTY.add(p);
            if (is >= 1.0F) {
               p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 0.6F);
            }
         }
      }
   }

   public static void sooner(ServerPlayer p, String skill, int ticks) {
      for (Skill s : ALL) {
         if (s.id.equals(skill)) {
            int l = left(p, s);
            if (l > 0) {
               tag(p).putLong(s.id, now(p) + Math.max(0, l - ticks));
               DIRTY.add(p);
            }
         }
      }
   }

   public static void closes(ServerPlayer p, String skill) {
      tag(p).remove(skill + "+");
      DIRTY.add(p);
   }

   public static void fresh(ServerPlayer p) {
      CompoundTag t = tag(p);

      for (Skill s : ALL) {
         t.remove(s.id);
         t.remove(s.id + "+");
      }

      t.putFloat("charge", 1.0F);
      DIRTY.add(p);
   }

   public static void act(ServerPlayer p, int n) {
      SkillNet.acts(p, n, true);
   }

   public static void shown(ServerPlayer p, int n) {
      SkillNet.acts(p, n, false);
   }

   public static void soft(ServerPlayer p) {
      SOFT.put(p, now(p));
      p.resetFallDistance();
   }

   public static boolean quiet() {
      return quiet > 0;
   }

   public static boolean quietly(BooleanSupplier what) {
      quiet++;

      boolean var1;
      try {
         var1 = what.getAsBoolean();
      } finally {
         quiet--;
      }

      return var1;
   }

   public static boolean unpaid(BooleanSupplier what) {
      unpaid++;

      boolean var1;
      try {
         var1 = what.getAsBoolean();
      } finally {
         unpaid--;
      }

      return var1;
   }

   static boolean unpaid() {
      return unpaid > 0;
   }

   public static void hurts(LivingEntity target, DamageSource source, float amount) {
      double n = Math.min(amount, target.getHealth());
      if (!(n <= 0.0)) {
         if (source.getEntity() instanceof ServerPlayer p && p != target && page(p) != null && Foes.is(p, target)) {
            charge(p, n * (quiet() ? 0.004 : 0.008));
         }

         if (target instanceof ServerPlayer p && source.getEntity() != null && source.getEntity() != p) {
            charge(p, n * 0.012);
         }
      }
   }

   public static void dies(LivingEntity target, DamageSource source) {
      if (source.getEntity() instanceof ServerPlayer p && p != target && (target instanceof Enemy || target instanceof Player)) {
         charge(p, 0.04);
      }
   }

   public static boolean falls(LivingEntity target) {
      return target instanceof ServerPlayer p && SOFT.remove(p) != null;
   }

   public static void tick(ServerPlayer p) {
      Long soft = SOFT.get(p);
      if (soft != null && (p.onGround() && now(p) - soft > 5L || p.isInWater() || now(p) - soft > 400L)) {
         SOFT.remove(p);
      }

      if (DIRTY.remove(p) || p.tickCount % 200 == 0 && page(p) != null) {
         SkillNet.state(p);
      }
   }

   public static void dirty(Player p) {
      DIRTY.add(p);
   }

   public static final class Page {
      private final Predicate<ItemStack> weapon;
      private final List<Skill> skills;
      private final String mod;
      private int first;
      private int moves;
      private Integer own;
      private ToIntFunction<LivingEntity> worn;
      private Predicate<LivingEntity> chest;
      private ToIntFunction<Player> has;
      private ObjIntConsumer<ServerPlayer> takes;

      Page(Predicate<ItemStack> weapon, List<Skill> skills) {
         this.weapon = weapon;
         this.skills = skills;
         String id = skills.isEmpty() ? "" : skills.get(0).id;
         this.mod = id.substring(0, Math.max(0, id.indexOf(58)));
      }

      public Predicate<ItemStack> weapon() {
         return this.weapon;
      }

      public List<Skill> skills() {
         return this.skills;
      }

      public int first() {
         return this.first;
      }

      public int moves() {
         return this.moves;
      }

      public Skills.Page colour(int c) {
         this.own = c;
         return this;
      }

      public Skills.Page pieces(ToIntFunction<LivingEntity> of) {
         this.worn = of;
         return this;
      }

      public Skills.Page chest(Predicate<LivingEntity> of) {
         this.chest = of;
         return this;
      }

      public boolean bare(LivingEntity e) {
         return this.chest != null && !this.chest.test(e);
      }

      public double might(LivingEntity e) {
         return this.chest == null ? 1.0 : (this.bare(e) ? 0.0 : 0.6 + 0.1 * this.worn(e));
      }

      public Skills.Page power(ToIntFunction<Player> has, ObjIntConsumer<ServerPlayer> takes) {
         this.has = has;
         this.takes = takes;
         return this;
      }

      public int colour() {
         return this.own != null ? this.own : Skills.colour;
      }

      public int worn(LivingEntity e) {
         return (this.worn != null ? this.worn : Skills.pieces).applyAsInt(e);
      }

      int has(Player p) {
         return (this.has != null ? this.has : Skills.purse).applyAsInt(p);
      }

      void takes(ServerPlayer p, int n) {
         (this.takes != null ? this.takes : Skills.pays).accept(p, n);
      }
   }
}
