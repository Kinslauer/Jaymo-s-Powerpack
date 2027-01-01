package com.wope.armorrebalance.core.client;

import com.wope.armorrebalance.combat.Net;
import com.wope.armorrebalance.core.Arms;
import com.wope.armorrebalance.core.Core;
import com.wope.armorrebalance.core.Settings;
import com.wope.armorrebalance.core.compat.Anim;
import com.wope.armorrebalance.core.compat.Decks;
import com.wope.armorrebalance.core.compat.Emf;
import com.wope.armorrebalance.core.skill.client.SkillClient;
import com.wope.armorrebalance.gear.Shape;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class Fighters {
   static final Supplier<Boolean> TRAIL = Settings.TRAIL::get;
   private static final Map<Integer, Fighters.Seen> SEEN = new HashMap<>();
   private static ClientLevel level;

   private Fighters() {
   }

   public static void wakes() {
   }

   private static Fighters.Seen lone(Player p, int act, boolean held) {
      Arms.Arm a = Settings.MOVES.get() && !p.isSpectator() ? Arms.of(p.getMainHandItem()) : null;
      if (a == null) {
         return null;
      } else {
         Style style = Styles.of(a, Core.guarded(p));
         Object[] known = (Object[])(held ? style.gathers : style.skills);
         return act >= 0 && act < known.length && known[act] != null
            ? SEEN.computeIfAbsent(p.getId(), i -> new Fighters.Seen(new Fighter(style, Things.of(p.getMainHandItem()), Things.of(p.getOffhandItem()))))
            : null;
      }
   }

   static Fighter free(LivingEntity p) {
      return Settings.yields() ? null : of(p);
   }

   public static Fighter of(LivingEntity p) {
      Fighters.Seen s = SEEN.get(p.getId());
      return s == null ? null : s.fighter;
   }

   static void foreign(LivingEntity p, boolean is) {
      Fighters.Seen s = SEEN.get(p.getId());
      if (s != null) {
         s.foreign = is;
      }
   }

   static void theirs(LivingEntity p, int k) {
      Fighters.Seen s = SEEN.get(p.getId());
      if (s != null) {
         s.theirs[k] = 4;
      }
   }

   static boolean bare(LivingEntity p) {
      Fighters.Seen s = SEEN.get(p.getId());
      return s != null && s.fighter.style instanceof BareStyle;
   }

   public static boolean strikes(double x, double y, double z) {
      if (level != null && TRAIL.get()) {
         for (Entry<Integer, Fighters.Seen> e : SEEN.entrySet()) {
            if (e.getValue().fighter.blow.on() && level.getEntity(e.getKey()) instanceof Player p && p.distanceToSqr(x, y - 0.9, z) < 4.5) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean left(Player p) {
      return Poser.left(p);
   }

   static void does(Player p, int kind, double x, double z) {
      seen(p.getId(), kind, x, z);
      Net.does(kind, x, z);
   }

   public static void seen(int id, int kind, double x, double z) {
      if (level != null && level.getEntity(id) instanceof LivingEntity e) {
         if (kind == 31) {
            Marks.reel(e, x, z);
         } else if (kind == 30) {
            Marks.stagger(e, (int)x);
         } else {
            Fighters.Seen s = SEEN.get(id);
            if (s != null && e instanceof Player p) {
               Fighter f = s.fighter;
               Vec3 d = new Vec3(x, 0.0, z);
               float yaw = V.yaw(d);
               float way = V.wrap((float)Math.toRadians(Mth.wrapDegrees(yaw - p.yBodyRot)));
               if (left(p)) {
                  yaw = -yaw;
                  way = -way;
               }

               if (kind != 7 && kind != 3) {
                  s.gathers = false;
               }

               switch (kind) {
                  case 0:
                     f.hop(way, d.lengthSqr() < 1.0E-4);
                     play(p, SoundEvents.PLAYER_ATTACK_SWEEP, 0.3F, 0.72F);
                     dust(p, 7, 0.12);
                     break;
                  case 1:
                     f.slide(yaw);
                     play(p, SoundEvents.GRAVEL_HIT, 0.5F, 0.8F);
                     dust(p, 8, 0.1);
                     break;
                  case 2:
                     f.power(0);
                     break;
                  case 3:
                     f.power(1);
                     break;
                  case 4:
                  default:
                     if (kind >= 100) {
                        f.strike(kind - 100);
                     }
                     break;
                  case 5:
                     f.roll(way);
                     play(p, SoundEvents.PLAYER_ATTACK_SWEEP, 0.34F, 0.6F);
                     play(p, (SoundEvent)SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.5F, 0.9F);
                     dust(p, 10, 0.12);
                     break;
                  case 6:
                     f.parry();
                     Marks.flash(p);
                     break;
                  case 7:
                     s.gathers = true;
                  case 8:
                     break;
                  case 9:
                     f.broken();
                     break;
                  case 10:
                     f.owed();
                     Marks.dodged(p);
               }
            }
         }
      }
   }

   public static void tick() {
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isPaused()) {
         if (mc.level != level) {
            SEEN.clear();
            Marks.clear();
            level = mc.level;
         }

         if (level != null) {
            Emf.leave(Poser::alone);
            int now = mc.gui.getGuiTicks();
            boolean aside = Settings.yields();

            for (Player p : level.players()) {
               Fighters.Seen s = SEEN.get(p.getId());
               boolean ours = !p.isSpectator() && (Boolean)Settings.MOVES.get() && (!aside || s != null && s.acts());
               boolean bears = ours && !aside && Core.bears(p);
               boolean bare = ours && !bears && Core.bare(p) && Settings.empty();
               Arms.Arm a = ours ? Arms.of(p.getMainHandItem()) : null;
               if (a != null || bears || bare || s != null) {
                  if (a != null || bears || bare) {
                     Style style = bare ? Styles.bare() : (bears ? Styles.bears() : Styles.of(a, Core.guarded(p)));
                     Shape weapon = Things.of(p.getMainHandItem());
                     Shape shield = Things.of(p.getOffhandItem());
                     if (s == null) {
                        SEEN.put(p.getId(), s = new Fighters.Seen(new Fighter(style, weapon, shield)));
                     } else {
                        s.fighter.takes(style, weapon, shield);
                     }

                     s.seen = now;
                  }

                  tick(p, s, a != null, bears, bare, aside, mc);
               }
            }

            SEEN.values().removeIf(sx -> now - sx.seen > 40);
            Marks.tick(level);
            if (mc.player != null) {
               Hands.tick(mc.player);
               Breath.tick(mc.player);
            }
         }
      }
   }

   private static void tick(Player p, Fighters.Seen s, boolean armed, boolean bears, boolean bare, boolean aside, Minecraft mc) {
      Fighter f = s.fighter;
      if (aside) {
         boolean moves = Anim.moves(p);
         if (s.act < 0 && s.hold < 0) {
            if (moves && !s.moved) {
               s.given = true;
            } else if (!moves) {
               s.given = false;
            }
         } else {
            if (moves) {
               Anim.stop(p);
            }

            s.given = false;
         }

         s.moved = moves;
      } else {
         s.given = false;
      }

      Style style = f.style;
      Fighter.In in = new Fighter.In();
      ItemStack weapon = p.getMainHandItem();
      int k = left(p) ? -1 : 1;
      Vec3 v = new Vec3(p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo);
      boolean deck = Decks.on(p);
      boolean works = deck && Decks.works(p);
      Vec3 at = deck ? Decks.at(p) : null;
      float under = at == null ? 0.0F : Decks.yaw(p);
      if (at == null != (s.deck == null)) {
         s.yaw = Float.NaN;
      }

      if (deck) {
         v = at != null && s.deck != null ? at.subtract(s.deck) : Vec3.ZERO;
      }

      s.deck = at;
      if (v.lengthSqr() > 9.0) {
         v = Vec3.ZERO;
      }

      in.armed = (armed || bears || bare) && !s.foreign;
      in.theirs = s.given || works;
      in.bears = bears;
      in.carries = bare && !weapon.isEmpty();
      in.free = !p.getAbilities().flying;
      in.ground = p.onGround() || deck || p.getAbilities().flying;
      in.sitting = p.isPassenger() && !deck;
      in.water = p.isInWater() || p.onClimbable() || p.isInLava();
      in.sneaking = p.isCrouching();
      in.sprinting = p.isSprinting();
      in.lies = p.getPose() == net.minecraft.world.entity.Pose.SLEEPING
         || p.getPose() == net.minecraft.world.entity.Pose.SWIMMING
         || p.isFallFlying()
         || p.isAutoSpinAttack()
         || p.getPose() == net.minecraft.world.entity.Pose.DYING
         || !p.isAlive();
      in.rate = Arms.rate(p);
      in.gathers = s.gathers && armed && !in.lies;
      boolean crossbow = weapon.getItem() instanceof CrossbowItem;
      boolean bow = weapon.getItem() instanceof BowItem;
      if (p.isUsingItem()) {
         boolean main = p.getUsedItemHand() == InteractionHand.MAIN_HAND;
         if (main && crossbow) {
            in.draw = Mth.clamp((float)p.getTicksUsingItem() / CrossbowItem.getChargeDuration(weapon, p), 0.01F, 1.0F);
         } else if (main && bow) {
            in.draw = Mth.clamp(p.getTicksUsingItem() / 20.0F, 0.01F, 1.0F);
         } else if ((armed || bears) && Core.guards(p)) {
            in.guards = true;
         } else {
            UseAnim how = p.getUseItem().getUseAnimation();
            if (bare && (how == UseAnim.EAT || how == UseAnim.DRINK)) {
               in.eats = main ? 1 : 2;
            } else {
               in.uses = main;
               in.usesOther = !main;
            }
         }
      }

      if (aside) {
         in.draw = 0.0F;
         in.guards = false;
         in.uses = p.isUsingItem() && p.getUsedItemHand() == InteractionHand.MAIN_HAND;
      }

      in.loaded = armed && crossbow && CrossbowItem.isCharged(weapon);
      in.pitch = p.getXRot();
      in.time = p.tickCount;
      in.mining = p == mc.player ? mc.gameMode != null && mc.gameMode.isDestroying() : s.quick > 2;
      if (!bears && !in.carries || (!p.swinging || p.swingingArm == InteractionHand.OFF_HAND) && !in.mining && !Controls.hasHandPose(p, weapon)) {
         if (s.works > 0) {
            s.works--;
         }
      } else {
         s.works = 3;
      }

      in.works = s.works > 0 || s.theirs[0] > 0;
      if (bare && s.theirs[0] > 0 && weapon.isEmpty()) {
         in.uses = true;
      }

      if (bare && (s.theirs[1] > 0 || p.swinging && p.swingingArm == InteractionHand.OFF_HAND)) {
         in.usesOther = true;
      }

      for (int i = 0; i < 2; i++) {
         if (s.theirs[i] > 0) {
            s.theirs[i]--;
         }
      }

      f.busyOther = !p.getOffhandItem().isEmpty() && !bow;
      f.carries = Core.guarded(p);
      if (Float.isNaN(s.yaw)) {
         s.yaw = p.yBodyRot - under;
      }

      if ((armed || bears || bare && !in.carries && f.blow.code != 25)
         && !works
         && !in.lies
         && !in.sitting
         && (f.blow.on() || f.calm < 60 || in.gathers || style.busy(in))) {
         p.yBodyRot = p.yBodyRotO + Mth.clamp(Mth.wrapDegrees(p.getYRot() - p.yBodyRotO), -40.0F, 40.0F);
      }

      in.headYaw = k * Mth.clamp(Mth.wrapDegrees(p.getYHeadRot() - p.yBodyRot), -80.0F, 80.0F);
      in.turned = k * Mth.wrapDegrees(p.yBodyRot - under - s.yaw);
      in.body = k * (p.yBodyRot - under);
      s.yaw = p.yBodyRot - under;
      v = V.back(V.upright(p.yBodyRot - under), v);
      in.moved = new Vec3(k * v.x, v.y, v.z);
      boolean shot = armed && !aside && (crossbow && s.charged && !in.loaded || bow && s.drew > 3 && !p.isUsingItem());
      s.charged = in.loaded;
      s.drew = bow && in.draw > 0.0F ? s.drew + 1 : 0;
      int swing = p.swinging ? p.swingTime : -1;
      boolean struck = p.swinging && (s.swing < 0 || swing < s.swing);
      if (struck) {
         s.quick = s.swing >= 0 && s.swing <= 3 ? s.quick + 1 : 0;
      }

      s.swing = swing;
      if (shot) {
         f.shoots();
      } else if (in.draw == 0.0F) {
         f.eases();
      }

      if (!shot && struck && !aside && (armed || bare && !in.carries && p.swingingArm != InteractionHand.OFF_HAND)) {
         f.dig();
      }

      f.tick(in);
      if (s.act >= 0) {
         f.skill(s.act);
         s.act = -1;
      }

      if (s.hold >= 0) {
         f.holds(s.hold);
         s.hold = -1;
      }

      if ((f.news & 1) != 0) {
         play(p, SoundEvents.PLAYER_ATTACK_SWEEP, f.blow.code == 23 ? 0.5F : 0.26F, style.tone * (f.blow.code == 23 ? 0.72F : 1.0F));
      }

      if ((f.news & 4) != 0) {
         dust(p, 9, 0.14);
      }

      if ((f.news & 16) != 0) {
         play(p, SoundEvents.TRIDENT_RETURN, 0.5F, 1.5F);
         Marks.gathered(p);
      }

      if ((f.news & 8) != 0 && p == mc.player) {
         Strikes.meets(mc.player, f);
      }

      if (f.slid < 18 && in.ground) {
         dust(p, 3, 0.05);
      }

      if (style.sheds && armed && !in.lies && !p.isInvisible()) {
         Body b = f.body(1.0F);
         style.sheds(p, f, along -> world(p, f, b, along, k));
      }
   }

   private static Vec3 world(Player p, Fighter f, Body b, float along, int k) {
      float mid = 15.36F;
      Vector3f v = b.whole.transform(b.on(f.style, along, f.shape.near).sub(0.0F, mid, 0.0F)).add(0.0F, mid + b.rise, 0.0F).mul(0.05859375F);
      v.x *= k;
      V.upright(p.yBodyRot).transform(v);
      return new Vec3(p.getX() + v.x, p.getY() + v.y, p.getZ() + v.z);
   }

   static Vec3 tip(Player p) {
      Fighter f = of(p);
      return f == null ? p.getEyePosition() : world(p, f, f.body(1.0F), f.shape.tip, left(p) ? -1 : 1);
   }

   static void play(LivingEntity p, SoundEvent e, float volume, float pitch) {
      p.level().playLocalSound(p.getX(), p.getY(), p.getZ(), e, SoundSource.PLAYERS, volume, pitch * (0.95F + p.getRandom().nextFloat() * 0.1F), false);
   }

   static void dust(LivingEntity p, int n, double fast) {
      BlockPos at = BlockPos.containing(p.getX(), p.getY() - 0.3, p.getZ());
      BlockState b = p.level().getBlockState(at);
      if (b.getRenderShape() != RenderShape.INVISIBLE) {
         for (int i = 0; i < n; i++) {
            double a = p.getRandom().nextDouble() * Math.PI * 2.0;
            double r = 0.25 + p.getRandom().nextDouble() * 0.25;
            p.level()
               .addParticle(
                  new BlockParticleOption(ParticleTypes.BLOCK, b),
                  p.getX() + Math.cos(a) * r,
                  p.getY() + 0.13,
                  p.getZ() + Math.sin(a) * r,
                  Math.cos(a) * fast * 10.0,
                  0.6,
                  Math.sin(a) * fast * 10.0
               );
         }
      }
   }

   static boolean first(LivingEntity p) {
      Minecraft mc = Minecraft.getInstance();
      return p == mc.player && mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson();
   }

   static {
      SkillClient.bodies = new SkillClient.Bodies() {
         @Override
         public void acts(Player p, int act) {
            if (Settings.yields()) {
               Fighters.Seen s = Fighters.lone(p, act, false);
               if (s != null) {
                  s.act = act;
               }
            } else {
               Fighter f = Fighters.of(p);
               if (f != null) {
                  f.skill(act);
               }
            }
         }

         @Override
         public void gathers(Player p, int act) {
            if (Settings.yields() && act >= 0) {
               Fighters.Seen s = Fighters.lone(p, act, true);
               if (s != null) {
                  s.hold = act;
               }
            } else {
               Fighters.Seen s = Fighters.SEEN.get(p.getId());
               if (s != null) {
                  s.hold = -1;
                  s.fighter.holds(act);
               }
            }
         }
      };
   }

   private static final class Seen {
      final Fighter fighter;
      int seen;
      int swing = -1;
      int quick;
      int drew;
      int works;
      final int[] theirs = new int[2];
      float yaw = Float.NaN;
      Vec3 deck;
      boolean charged;
      boolean foreign;
      boolean gathers;
      int act = -1;
      int hold = -1;
      boolean moved;
      boolean given;

      Seen(Fighter f) {
         this.fighter = f;
      }

      boolean acts() {
         return this.act >= 0 || this.hold >= 0 || this.fighter.casts();
      }
   }
}
