package com.wope.armorrebalance.core.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wope.armorrebalance.core.Moveset;
import com.wope.armorrebalance.gear.Shape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import com.wope.armorrebalance.core.client.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public abstract class Style {
   public final Vector3f shaft = new Vector3f(0.0F, 1.0F, 0.0F);
   protected boolean rebounds;
   protected boolean slams;
   protected float sinks = 0.55F;
   protected float swings = 1.0F;
   protected float tone = 1.0F;
   protected float eyeX = 3.2F;
   protected float eyeY = -8.0F;
   protected float eyeZ = -8.6F;
   protected float eyeSize = 0.8F;
   protected final Pose stand = new Pose();
   protected final Pose ready = new Pose();
   protected final Pose run = new Pose();
   protected final Pose air = new Pose();
   protected final Pose fall = new Pose();
   protected final Pose low = new Pose();
   protected final Pose view = new Pose().hand(9.6, -10.4, -14.6);
   protected final Pose viewReady = new Pose();
   protected final Pose viewRun = new Pose();
   protected final Pose viewAir = new Pose();
   public Act[] chain;
   public Act plunge;
   public Act rush;
   public Act dig;
   public Act power;
   public Act guard;
   protected final Pose block = new Pose();
   protected final Pose viewBlock = new Pose();
   public Act bash;
   public Act riposte;
   protected final Pose charge = new Pose();
   protected final Pose viewCharge = new Pose();
   public Act heavy;
   public Act wind;
   public Act parry;
   public Act broken;
   public Act takes;
   Act holds;
   public Act[] skills = new Act[0];
   protected Pose[] gathers = new Pose[0];
   protected Pose[] viewGathers = new Pose[0];
   public Act hop;
   public Act slide;
   public Act land;
   public Act roll;
   protected final List<Act> acts = new ArrayList<>();
   protected boolean sheds;

   protected final void done(Moveset m) {
      if (this.chain.length != m.chain().length) {
         throw new IllegalStateException(this.getClass() + ": " + this.chain.length + " blows are drawn, " + m.chain().length + " are counted");
      } else {
         for (int c : new int[]{0, 1, 2, 3, 4, 5, 20, 21, 22, 23, 24}) {
            Act a = (c < this.chain.length || c >= 20) && m.of(c) != null ? this.blow(c) : null;
            if (a != null) {
               a.free(Math.max(a.hit + 2.0F, (float)m.of(c).rest()));
            }
         }

         this.rest();
      }
   }

   protected final void rest() {
      if (this.wind == null) {
         this.wind = this.act(6.0, this.ready)
            .key(3.0, p -> {})
            .eye(p -> p.set(this.viewReady))
            .key(6.0, p -> p.set(this.charge))
            .eye(p -> p.set(this.viewCharge))
            .free(0.0)
            .rests(0.0, 4.0);
      }

      if (this.takes == null) {
         this.takes = this.act(6.0, this.stand).key(6.0, p -> p.set(this.ready)).eye(p -> p.set(this.viewReady)).free(0.5).rests(0.0, 5.0);
      }

      Act swallows = this.act(8.0, this.block)
         .key(0.9, p -> p.add(2, 1.6).add(8, 1.8).add(15, -0.12).add(25, -1.0).add(26, 0.1))
         .eye(p -> this.held(p).add(2, 1.8).add(8, 1.8).add(1, -0.8))
         .key(3.0, p -> p.set(this.block))
         .eye(this::held)
         .key(8.0, p -> {})
         .same()
         .free(1.5)
         .rests(0.0, 5.0);
      if (this.block.v[12] > 0.5F) {
         this.holds = swallows;
      }

      if (this.guard == null) {
         this.guard = swallows;
      }

      if (this.broken == null && this.block.v[12] > 0.5F) {
         this.broken = this.act(16.0, this.block)
            .key(
               1.6,
               p -> p.trunk(-0.24, -0.5, 0.1)
                  .hand(9.6, 16.2, -5.6)
                  .elbow(0.8, -0.3, 0.5)
                  .free(-8.6, 18.6, -4.4)
                  .elbow2(-0.7, -0.5, 0.4)
                  .slip(0.0)
                  .way(0.55, 0.16, Math.PI / 2)
                  .hips(0.24)
                  .feet(0.9, 0.0, -5.8, 0.8, 0.0, 2.6)
                  .lift(-2.4)
                  .nod(0.3)
            )
            .eye(p -> p.hand(13.6, -10.4, -14.0).free(-13.0, -13.0, -11.0).slip(0.0).way(0.7, 0.4, Math.PI / 2))
            .key(5.4, p -> p.trunk(0.4, -0.26, 0.08).hand(8.8, 12.6, -5.2).free(-7.4, 12.6, -4.6).way(0.3, -this.sinks, Math.PI / 2).lift(-4.0).nod(0.44))
            .eye(p -> p.hand(12.2, -13.2, -13.2).way(0.45, 0.12, Math.PI / 2))
            .key(10.5, p -> p.add(15, 0.05).add(1, -0.4).add(25, -0.3))
            .key(16.0, p -> p.set(this.ready))
            .eye(p -> p.set(this.viewReady))
            .free(14.0)
            .rests(0.0, 5.0);
      }

      if (this.broken == null) {
         this.broken = this.act(16.0, this.block)
            .key(
               2.0,
               p -> p.trunk(-0.2, -0.42, 0.08)
                  .add(0, 1.6)
                  .add(1, -3.0)
                  .add(2, 2.0)
                  .add(6, -3.0)
                  .add(7, -3.0)
                  .add(8, 4.0)
                  .feet(0.8, 0.0, -5.2, 0.7, 0.0, 2.2)
                  .lift(-2.4)
                  .nod(0.3)
            )
            .eye(p -> this.held(p).add(0, 4.0).add(1, -5.0).add(6, -4.0).add(7, -5.0))
            .key(9.0, p -> p.trunk(0.3, -0.3, 0.0).lift(-3.4).nod(0.4))
            .same()
            .eye(p -> p.add(1, -1.4).add(7, -1.4))
            .key(16.0, p -> p.set(this.ready))
            .eye(p -> p.set(this.viewReady))
            .free(12.0)
            .rests(0.0, 6.0);
      }

      if (this.parry == null && this.block.v[12] > 0.5F) {
         this.parry = this.act(9.0, this.block)
            .key(1.3, p -> p.add(0, -0.6).add(1, 2.4).add(2, -0.4).add(15, -0.08).add(16, -0.06))
            .eye(p -> this.held(p).add(0, -0.8).add(1, 3.4).add(2, -2.4))
            .key(3.0, p -> {})
            .same()
            .key(5.8, p -> {
               if (this.ready.v[12] < 0.5F) {
                  p.hand(5.6, 18.2, -8.6).point(-0.1, 0.55, -0.83).edge(0.1, -0.83, -0.55).free(-6.2, 16.0, -6.2);
               } else {
                  p.trunk(0.12, -0.35, 0.0).hand(2.6, 18.0, -8.2).point(0.3, 0.6, -0.74).edge(0.33, -0.8, -0.51).both(this.ready.v[13]);
               }
            })
            .eye(p -> p.hand(8.6, -9.0, -15.6).point(-0.3, 0.7, -0.64).edge(0.0, -0.67, -0.74))
            .key(9.0, p -> p.set(this.ready))
            .eye(p -> p.set(this.viewReady))
            .free(1.0)
            .rests(0.0, 6.0);
      }

      if (this.parry == null) {
         this.parry = this.act(9.0, this.block)
            .key(1.4, p -> p.add(0, 3.0).add(1, 2.5).add(6, -5.0).add(7, 2.0).trunk(0.1, 0.15, -0.05))
            .eye(p -> this.held(p).add(0, 3.0).add(1, 1.6).add(6, -5.0).add(7, 1.4))
            .key(3.0, p -> {})
            .same()
            .key(9.0, p -> p.set(this.ready))
            .eye(p -> p.set(this.viewReady))
            .free(1.0)
            .rests(0.0, 6.0);
      }
   }

   protected final void older(Moveset m, boolean shaft) {
      double down = Math.PI / 2;
      Act last = this.chain[this.chain.length - 1];
      if (this.rush == null) {
         this.rush = last;
      }

      if (this.plunge == null) {
         this.plunge = last;
      }

      if (this.riposte == null) {
         this.riposte = last;
      }

      if (this.dig == null) {
         this.dig = this.chain[0];
      }

      if (Arrays.equals(this.block.v, (new Pose()).v)) {
         if (shaft) {
            this.block
               .set(this.ready)
               .trunk(0.16, -0.12, 0.0)
               .hand(5.0, 19.8, -7.8)
               .elbow(0.9, -0.5, 0.1)
               .elbow2(-0.8, -0.6, 0.1)
               .both(-9.4)
               .slip(2.4)
               .point(0.92, 0.38, -0.06)
               .edge(0.38, -0.92, -0.35)
               .hips(0.3)
               .feet(1.2, 0.0, -3.6, 1.2, 0.0, 3.4)
               .lift(-2.8)
               .nod(0.08);
            this.viewBlock.set(this.viewReady).hand(6.8, -5.8, -15.2).both(-13.0).slip(2.4).point(0.95, 0.3, -0.05).edge(0.3, -0.9, -0.3);
         } else {
            this.block
               .set(this.ready)
               .trunk(0.18, 0.06, 0.0)
               .hand(5.4, 17.2, -8.8)
               .elbow(0.9, -0.5, 0.2)
               .elbow2(-0.9, -0.5, 0.1)
               .palm(9.2, 2.2)
               .point(-0.93, 0.36, -0.1)
               .edge(0.36, 0.93, -0.05)
               .hips(0.36)
               .feet(0.9, 0.0, -3.8, 0.9, 0.0, 3.4)
               .lift(-2.8)
               .nod(0.08);
            this.viewBlock.set(this.viewReady).hand(8.0, -9.2, -15.8).point(-0.9, 0.42, -0.12).edge(0.42, 0.9, -0.05);
         }
      }

      if (this.heavy == null && m.heavy() != null) {
         this.heavy = last;
         Act.Key k = last.winds();
         this.charge.set(k.pose()).body(0.0, 0.0, 0.0).hang(0.0).feet(1.0, 0.0, -4.4, 1.0, 0.0, 4.2).lift(-2.8);
         this.viewCharge.set(k.eye()).body(0.0, 0.0, 0.0);
      }

      if (this.roll == null) {
         this.roll = shaft
            ? this.tuck(p -> p.trunk(0.66, 0.0, 0.0).hand(6.2, 15.0, -6.4).way(1.9, 0.25, down).free(-4.4, 14.6, -7.0))
            : this.tuck(p -> p.trunk(0.66, 0.0, 0.0).hand(6.6, 14.6, -6.0).way(1.25, 0.1, down).free(-4.4, 14.4, -7.0).off(3.4, -1.1, -1.7, 0.14, 0.1, -0.01));
      }

      this.done(m);
   }

   final Act blow(int code) {
      return switch (code) {
         case 20 -> this.rush;
         case 21 -> this.plunge;
         case 22 -> this.riposte;
         case 23 -> this.heavy;
         case 24 -> this.bash;
         case 25 -> this.dig;
         default -> this.chain.length == 0 ? null : this.chain[Math.floorMod(code, this.chain.length)];
      };
   }

   protected final void all(Pose p) {
      for (Pose q : new Pose[]{this.stand, this.ready, this.run, this.air, this.fall, this.low}) {
         q.set(p);
      }
   }

   protected final Act act(double len, Pose from) {
      Act a = new Act(this, (float)len, from);
      this.acts.add(a);
      return a;
   }

   private Pose held(Pose eye) {
      return Arrays.equals(this.viewBlock.v, (new Pose()).v) ? eye : eye.set(this.viewBlock);
   }

   protected final Act tumble(Consumer<Pose> tuck, Consumer<Pose> open) {
      return this.act(12.0, this.air)
         .key(2.6, p -> tuck.accept(p.feet(0.4, 6.8, 4.2, 0.4, 7.2, 4.8).hang(1.0).hips(0.0).nod(0.45)))
         .key(7.5, tuck.andThen(p -> p.nod(0.45)))
         .key(12.0, p -> open.accept(p.feet(0.8, 1.8, 2.6, 0.8, 2.4, -1.8).nod(0.0)))
         .wild()
         .rests(1.0, 6.0);
   }

   protected final Act tuck(Consumer<Pose> tuck) {
      return this.tuck(null, tuck);
   }

   protected final Act tuck(Consumer<Pose> first, Consumer<Pose> tuck) {
      Act a = this.act(11.0, this.low);
      if (first != null) {
         a.key(1.3, first);
      }

      return a.key(first == null ? 1.8 : 2.6, p -> tuck.accept(p.feet(0.4, 5.2, 2.4, 0.4, 5.8, 3.4).lift(-6.0).hang(1.0).hips(0.0).nod(0.5)))
         .key(6.6, p -> p.feet(0.4, 6.2, 3.6, 0.4, 6.8, 4.4).lift(-7.6))
         .key(9.4, p -> p.feet(0.9, 0.4, -3.6, 0.8, 0.0, 3.4).lift(-6.2).hang(0.0).nod(0.1))
         .key(11.0, p -> p.lift(-4.4))
         .wild()
         .rests(0.0, 6.0);
   }

   protected final Act skid(Consumer<Pose> arms) {
      return this.act(14.0, this.low)
         .key(3.0, p -> arms.accept(p.feet(0.7, 0.6, -3.4, 0.2, 0.4, 8.6).lift(-7.2).hang(0.0).nod(0.16)))
         .key(13.0, p -> p.add(15, 0.06))
         .key(14.0, p -> {})
         .wild()
         .rests(1.0, 6.0);
   }

   protected final Act down(double deep, Consumer<Pose> arms) {
      return this.act(9.0, this.low)
         .key(2.2, p -> arms.accept(p.feet(0.9, 0.7, -5.4, 0.8, 0.0, 3.8).lift(-deep).hang(0.0)))
         .key(4.6, p -> p.add(25, 0.35))
         .key(9.0, p -> p.set(this.ready))
         .rests(0.0, 5.0);
   }

   protected void breathe(Pose p, float time, float calm) {
      float b = Mth.sin(time * 0.075F);
      p.v[1] = p.v[1] + 0.18F * b;
      p.v[7] = p.v[7] + 0.18F * b * (1.0F - p.v[12]);
      p.v[15] = p.v[15] + 0.012F * b;
      p.v[16] = p.v[16] + 0.02F * Mth.sin(time * 0.041F) * calm;
   }

   protected void walk(Pose p, float a, float w) {
      float c = Mth.cos(a);
      float s = Mth.sin(a);
      p.v[2] = p.v[2] + 1.3F * c * w;
      p.v[1] = p.v[1] + 0.35F * Mth.cos(2.0F * a) * w;
      p.v[8] = p.v[8] - 3.0F * c * w * (1.0F - p.v[12]);
      p.v[7] = p.v[7] + 0.6F * Math.abs(c) * w * (1.0F - p.v[12]);
      p.v[16] = p.v[16] - 0.1F * c * w;
      p.v[15] = p.v[15] + 0.05F * w;
      p.v[17] = p.v[17] + 0.025F * s * w;
   }

   protected Pose runs(float a) {
      Pose p = new Pose(this.run);
      float c = Mth.cos(a);
      float s = Mth.sin(a);
      float one = (1.0F - p.v[12]) * this.swings;
      p.v[2] = p.v[2] + 1.8F * c;
      p.v[1] = p.v[1] + 0.7F * Mth.cos(2.0F * a);
      p.v[6] = p.v[6] + 1.4F * Math.max(0.0F, -c) * one;
      p.v[7] = p.v[7] + (1.8F - 1.6F * c) * one;
      p.v[8] = p.v[8] - 5.2F * c * one;
      p.v[16] = p.v[16] - 0.2F * c;
      p.v[17] = p.v[17] + 0.04F * s;
      return p;
   }

   protected Vector3f second(Pose p, Shape s) {
      Vector3f q = new Vector3f(this.shaft).mul(p.v[13]);
      if (p.v[32] > 0.0F) {
         q.z = q.z + (p.w.transform(new Vector3f(0.0F, 0.0F, 1.0F)).z > 0.0F ? p.v[32] : -p.v[32]);
      }

      return q;
   }

   protected void more(
      Fighter f, float pt, Vector3f fist, Vector3f other, Quaternionf weapon, float size, boolean left, PoseStack pose, MultiBufferSource buffers, int light
   ) {
   }

   protected Pose tune(Pose p, Fighter f, float pt) {
      return p;
   }

   protected final Pose stands(Pose p, Fighter f) {
      float up = p.w.transform(new Vector3f(this.shaft)).y;
      if (up > 0.3F) {
         p.v[14] = p.v[14] - Math.max(0.0F, f.shape.butt + p.v[14] - (p.v[1] + p.v[25] - 0.6F) / up);
      }

      return p;
   }

   protected Pose tuneEye(Pose p, Fighter f, float pt) {
      return p;
   }

   protected boolean busy(Fighter.In in) {
      return false;
   }

   protected float aims(Fighter f, float pt) {
      return 0.0F;
   }

   protected void sheds(Player p, Fighter f, Function<Float, Vec3> blade) {
   }

   protected Pose looks(float ready, float g, float r, float air, float a, float time) {
      Pose p = Pose.mix(this.view, this.viewReady, ready);
      if (r > 0.0F) {
         p = Pose.mix(p, this.viewRun, r * (1.0F - 0.6F * ready));
      }

      if (air > 0.0F) {
         p = Pose.mix(p, this.viewAir, air);
      }

      return sways(p, g, r, a, time);
   }

   private static Pose sways(Pose p, float g, float r, float a, float time) {
      float c = Mth.cos(a);
      float up = Math.abs(Mth.sin(a));
      p.v[0] = p.v[0] + 0.35F * c * g;
      p.v[1] = p.v[1] + (0.12F * Mth.sin(time * 0.075F) - (0.55F + 0.35F * r) * up * g);
      p.v[2] = p.v[2] - (0.8F + 0.8F * r) * c * g;
      p.v[6] = p.v[6] + 0.35F * c * g;
      p.v[7] = p.v[7] + (0.1F * Mth.sin(time * 0.075F + 0.6F) - (0.55F + 0.35F * r) * up * g);
      p.v[8] = p.v[8] + (0.6F + 0.6F * r) * c * g;
      return p;
   }

   final Pose guards(Pose p, float how, float g, float a, float time) {
      return Pose.mix(p, sways(new Pose(this.viewBlock), g, 0.0F, a, time), how).regrips(p, this.viewBlock, how);
   }

   final Pose eyes(Pose p) {
      Pose q = new Pose(p);
      Vector3f h = new Vector3f(p.v[0], p.v[1], p.v[2]);
      Vector3f o = new Vector3f(p.v[6], p.v[7], p.v[8]);
      this.eye(h, false);
      this.eye(o, true);
      q.v[0] = h.x;
      q.v[1] = h.y;
      q.v[2] = h.z;
      q.v[6] = o.x;
      q.v[7] = o.y;
      q.v[8] = o.z;
      q.v[29] = 0.0F;
      return q;
   }

   protected void eye(Vector3f h, boolean other) {
      h.set(h.x * 0.92F + (other ? -this.eyeX * 0.4F : this.eyeX), (h.y - 20.5F) * 0.55F + this.eyeY + 1.6F, h.z * 0.86F + this.eyeZ);
   }
}
